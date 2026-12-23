#import "FG.h"
#import <AuthenticationServices/AuthenticationServices.h>
#import <AVFoundation/AVFoundation.h>
#import <CommonCrypto/CommonDigest.h>
#import <CoreImage/CoreImage.h>

#pragma mark - Google and Facebook in iOS's own sign-in window (iOS 12)
// The flows of the official app: Safari's window opens the provider's page and
// comes back through the app's address. No page script of ours is involved,
// which is what broke in the built-in web view of old iOS versions.

static NSString *const FGGoogleClient = @"1036042917246-aiep8hjgls1skgem6k3plu6q8gbmbts6";
static NSString *const FGFacebookApp = @"1273378622718674";

@interface FGSystemSignIn () <ASWebAuthenticationPresentationContextProviding>
@property (nonatomic, strong) ASWebAuthenticationSession *session;
@end

@implementation FGSystemSignIn

+ (instancetype)shared {
	static FGSystemSignIn *one;
	static dispatch_once_t once;
	dispatch_once(&once, ^{ one = [FGSystemSignIn new]; });
	return one;
}

- (ASPresentationAnchor)presentationAnchorForWebAuthenticationSession:(ASWebAuthenticationSession *)session API_AVAILABLE(ios(13.0)) {
	return ((FGAppDelegate *)[UIApplication sharedApplication].delegate).window;
}

static NSString *FGURLSafe(NSData *data) {
	NSString *s = [data base64EncodedStringWithOptions:0];
	s = [[s stringByReplacingOccurrencesOfString:@"+" withString:@"-"] stringByReplacingOccurrencesOfString:@"/" withString:@"_"];
	return [s stringByReplacingOccurrencesOfString:@"=" withString:@""];
}

static NSString *FGRandom(void) {
	NSMutableData *d = [NSMutableData dataWithLength:32];
	arc4random_buf(d.mutableBytes, d.length);
	return FGURLSafe(d);
}

static NSString *FGForm(NSDictionary<NSString *, NSString *> *pairs) {
	NSMutableCharacterSet *ok = [[NSCharacterSet alphanumericCharacterSet] mutableCopy];
	[ok addCharactersInString:@"-._~"];
	NSMutableArray *parts = [NSMutableArray array];
	[pairs enumerateKeysAndObjectsUsingBlock:^(NSString *k, NSString *v, BOOL *stop) {
		[parts addObject:[NSString stringWithFormat:@"%@=%@", k, [v stringByAddingPercentEncodingWithAllowedCharacters:ok]]];
	}];
	return [parts componentsJoinedByString:@"&"];
}

// The answer can be in the query or after the "#".
static NSDictionary *FGAnswer(NSURL *url) {
	NSMutableDictionary *d = [NSMutableDictionary dictionary];
	NSURLComponents *c = [NSURLComponents componentsWithURL:url resolvingAgainstBaseURL:NO];
	for (NSString *part in @[c.percentEncodedQuery ?: @"", c.percentEncodedFragment ?: @""]) {
		NSURLComponents *q = [NSURLComponents new];
		q.percentEncodedQuery = part;
		for (NSURLQueryItem *i in q.queryItems) if (i.value) d[i.name] = i.value;
	}
	return d;
}

- (void)open:(NSString *)address scheme:(NSString *)scheme done:(void (^)(NSDictionary *_Nullable answer, NSString *_Nullable error))done {
	self.session = [[ASWebAuthenticationSession alloc] initWithURL:[NSURL URLWithString:address] callbackURLScheme:scheme
		completionHandler:^(NSURL *url, NSError *error) {
		dispatch_async(dispatch_get_main_queue(), ^{
			self.session = nil;
			if (url) { done(FGAnswer(url), nil); return; }
			BOOL cancelled = [error.domain isEqualToString:ASWebAuthenticationSessionErrorDomain] && error.code == ASWebAuthenticationSessionErrorCodeCanceledLogin;
			done(nil, cancelled ? @"" : error.localizedDescription ?: @"");
		});
	}];
	if (@available(iOS 13.0, *)) self.session.presentationContextProvider = self;
	if (![self.session start]) { self.session = nil; done(nil, L(@"The sign-in window could not open.")); }
}

// tokens: to try in this order. error "" = cancelled.
- (void)signIn:(NSString *)provider completion:(void (^)(NSArray<NSString *> *tokens, NSString *error))completion {
	if ([provider isEqualToString:@"google"]) [self google:completion]; else [self facebook:completion];
}

- (void)google:(void (^)(NSArray<NSString *> *, NSString *))completion {
	NSString *scheme = [@"com.googleusercontent.apps." stringByAppendingString:FGGoogleClient];
	NSString *client = [FGGoogleClient stringByAppendingString:@".apps.googleusercontent.com"], *back = [scheme stringByAppendingString:@":/oauth2callback"];
	NSString *state = FGRandom(), *verifier = FGRandom();
	NSData *v = [verifier dataUsingEncoding:NSASCIIStringEncoding];
	NSMutableData *hash = [NSMutableData dataWithLength:CC_SHA256_DIGEST_LENGTH];
	CC_SHA256(v.bytes, (CC_LONG)v.length, hash.mutableBytes);
	NSString *address = [@"https://accounts.google.com/o/oauth2/v2/auth?" stringByAppendingString:FGForm(@{
		@"client_id": client, @"redirect_uri": back, @"response_type": @"code", @"scope": @"openid email profile",
		@"state": state, @"code_challenge": FGURLSafe(hash), @"code_challenge_method": @"S256",
		@"include_granted_scopes": @"true", @"prompt": @"select_account"})];
	[self open:address scheme:scheme done:^(NSDictionary *a, NSString *error) {
		if (!a) { completion(nil, error); return; }
		if (![a[@"state"] isEqualToString:state] || !a[@"code"]) {
			completion(nil, [a[@"error"] isEqualToString:@"access_denied"] ? @"" : a[@"error"] ?: L(@"Sign-in could not be verified."));
			return;
		}
		NSMutableURLRequest *r = [NSMutableURLRequest requestWithURL:[NSURL URLWithString:@"https://oauth2.googleapis.com/token"]];
		r.HTTPMethod = @"POST";
		[r setValue:@"application/x-www-form-urlencoded" forHTTPHeaderField:@"Content-Type"];
		r.HTTPBody = [FGForm(@{@"client_id": client, @"code": a[@"code"], @"code_verifier": verifier, @"grant_type": @"authorization_code", @"redirect_uri": back})
			dataUsingEncoding:NSUTF8StringEncoding];
		[[[NSURLSession sharedSession] dataTaskWithRequest:r completionHandler:^(NSData *data, NSURLResponse *response, NSError *e) {
			NSDictionary *json = data ? [NSJSONSerialization JSONObjectWithData:data options:0 error:nil] : nil;
			if (![json isKindOfClass:[NSDictionary class]]) json = @{};
			NSMutableArray *tokens = [NSMutableArray array];
			for (NSString *k in @[@"access_token", @"id_token"]) if ([json[k] isKindOfClass:[NSString class]]) [tokens addObject:json[k]];
			dispatch_async(dispatch_get_main_queue(), ^{
				NSString *why = [FGUtil str:json[@"error_description"]];
				if (!why.length) why = [FGUtil str:json[@"error"]];
				completion(tokens.count ? tokens : nil, tokens.count ? nil : why.length ? why : e.localizedDescription ?: L(@"Sign-in could not be verified."));
			});
		}] resume];
	}];
}

- (void)facebook:(void (^)(NSArray<NSString *> *, NSString *))completion {
	NSString *scheme = [NSString stringWithFormat:@"fb%@grindr", FGFacebookApp], *state = FGRandom();
	NSString *address = [@"https://m.facebook.com/v17.0/dialog/oauth?" stringByAppendingString:FGForm(@{
		@"client_id": FGFacebookApp, @"local_client_id": @"grindr", @"redirect_uri": [scheme stringByAppendingString:@"://authorize"],
		@"response_type": @"token", @"scope": @"public_profile,email", @"display": @"touch", @"sdk": @"ios", @"sdk_version": @"18.0.0",
		@"return_scopes": @"true", @"fbapp_pres": @"0", @"state": state,
		@"cbt": [NSString stringWithFormat:@"%.0f", [[NSDate date] timeIntervalSince1970] * 1000]})];
	[self open:address scheme:scheme done:^(NSDictionary *a, NSString *error) {
		if (!a) { completion(nil, error); return; }
		if (a[@"access_token"] && [a[@"state"] isEqualToString:state]) { completion(@[a[@"access_token"]], nil); return; }
		BOOL cancelled = [a[@"error"] isEqualToString:@"access_denied"] || [a[@"error_reason"] isEqualToString:@"user_denied"];
		completion(nil, cancelled ? @"" : a[@"error_description"] ?: a[@"error_message"] ?: L(@"Sign-in could not be verified."));
	}];
}

@end

#pragma mark - Opening the account on another iPhone (QR code)
// For iPhones whose web pages no longer work: an iPhone already signed in
// shows its session as a QR code, the other one reads it.

static NSString *const FGTransferMark = @"FGR1:";

@interface FGTransferViewController ()
@property (nonatomic, strong) UIImageView *code;
@property (nonatomic, strong) UILabel *note;
@property (nonatomic, strong) NSTimer *timer;
@end

@implementation FGTransferViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = L(@"Open on another device");
	self.view.backgroundColor = [FGTheme background];
	UILabel *how = [FGTheme label:15 weight:UIFontWeightRegular color:[FGTheme text]];
	how.numberOfLines = 0;
	how.text = L(@"On the other device, open Free Grind Retro and tap “From another Free Grind Retro app” on the sign-in screen, then point its camera at this code.");
	self.code = [UIImageView new];
	self.code.contentMode = UIViewContentModeScaleAspectFit;
	self.code.layer.magnificationFilter = kCAFilterNearest;
	self.code.backgroundColor = [UIColor whiteColor];
	[self.code.heightAnchor constraintEqualToAnchor:self.code.widthAnchor].active = YES;
	self.note = [FGTheme label:13 weight:UIFontWeightRegular color:[FGTheme muted]];
	self.note.numberOfLines = 0;
	self.note.text = L(@"This code opens your account without a password: show it to nobody else and don't take a screenshot.");
	UIStackView *stack = [[UIStackView alloc] initWithArrangedSubviews:@[how, self.code, self.note]];
	stack.axis = UILayoutConstraintAxisVertical;
	stack.spacing = 18;
	stack.translatesAutoresizingMaskIntoConstraints = NO;
	[self.view addSubview:stack];
	UILayoutGuide *safe = self.view.safeAreaLayoutGuide;
	[NSLayoutConstraint activateConstraints:@[
		[stack.topAnchor constraintEqualToAnchor:safe.topAnchor constant:16],
		[stack.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor constant:24],
		[stack.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor constant:-24],
	]];
}

- (void)viewWillAppear:(BOOL)animated {
	[super viewWillAppear:animated];
	[self draw];
	self.timer = [NSTimer scheduledTimerWithTimeInterval:110 target:self selector:@selector(draw) userInfo:nil repeats:YES];
}

- (void)viewWillDisappear:(BOOL)animated {
	[super viewWillDisappear:animated];
	[self.timer invalidate];
	self.code.image = nil;
}

- (void)draw {
	NSDictionary *session = [[FGCore shared] exportSession];
	if (!session) { self.note.text = L(@"Not signed in."); return; }
	[FGPhrases sync];   // my phrases on the account, for the device that scans
	// The theme goes with the account: the device that scans takes it (same keys on Android).
	NSMutableDictionary *theme = [NSMutableDictionary dictionary];
	for (NSString *k in @[@"fg.theme", @"fg.theme.dark.background", @"fg.theme.dark.accent", @"fg.theme.dark.received", @"fg.theme.light.background", @"fg.theme.light.accent", @"fg.theme.light.received"]) { NSString *v = [[NSUserDefaults standardUserDefaults] stringForKey:k]; if (v) theme[k] = v; }
	NSString *text = [FGTransferMark stringByAppendingString:[FGUtil jsonString:@{@"s": session, @"t": @((long long)[[NSDate date] timeIntervalSince1970]), @"th": theme, @"p": [FGPhrases all],
		@"a": @{@"m": [[NSUserDefaults standardUserDefaults] stringForKey:@"fg.account.method"] ?: @"", @"e": [[NSUserDefaults standardUserDefaults] stringForKey:@"fg.account.email"] ?: @""}}]];
	CIFilter *f = [CIFilter filterWithName:@"CIQRCodeGenerator"];
	[f setValue:[text dataUsingEncoding:NSUTF8StringEncoding] forKey:@"inputMessage"];
	[f setValue:@"L" forKey:@"inputCorrectionLevel"];
	CIImage *image = [f.outputImage imageByApplyingTransform:CGAffineTransformMakeScale(6, 6)];
	CGImageRef cg = image ? [[CIContext context] createCGImage:image fromRect:image.extent] : NULL;
	self.code.image = cg ? [UIImage imageWithCGImage:cg] : nil;
	if (cg) CGImageRelease(cg);
}

@end

@interface FGScanViewController () <AVCaptureMetadataOutputObjectsDelegate>
@property (nonatomic, strong) AVCaptureSession *capture;
@property (nonatomic, strong) AVCaptureVideoPreviewLayer *layer;
@property (nonatomic, strong) UILabel *note;
@property (nonatomic) BOOL found;
@end

@implementation FGScanViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = L(@"Scan the code");
	self.view.backgroundColor = [UIColor blackColor];
	self.navigationItem.leftBarButtonItem = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemCancel target:self action:@selector(cancel)];
	self.note = [FGTheme label:15 weight:UIFontWeightRegular color:[UIColor whiteColor]];
	self.note.numberOfLines = 0;
	self.note.textAlignment = NSTextAlignmentCenter;
	self.note.backgroundColor = [UIColor colorWithWhite:0 alpha:0.6];
	self.note.text = L(@"In the Free Grind Retro app already signed in: Me → Open on another device. Point the camera at the code.");
	[self.view addSubview:self.note];
	[NSLayoutConstraint activateConstraints:@[
		[self.note.bottomAnchor constraintEqualToAnchor:self.view.safeAreaLayoutGuide.bottomAnchor constant:-20],
		[self.note.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor constant:16],
		[self.note.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor constant:-16],
	]];
	[AVCaptureDevice requestAccessForMediaType:AVMediaTypeVideo completionHandler:^(BOOL granted) {
		dispatch_async(dispatch_get_main_queue(), ^{
			if (granted) [self startCamera]; else self.note.text = L(@"Allow the camera in Settings → Privacy → Camera.");
		});
	}];
}

- (void)startCamera {
	AVCaptureDevice *device = [AVCaptureDevice defaultDeviceWithMediaType:AVMediaTypeVideo];
	AVCaptureDeviceInput *input = device ? [AVCaptureDeviceInput deviceInputWithDevice:device error:nil] : nil;
	self.capture = [AVCaptureSession new];
	AVCaptureMetadataOutput *output = [AVCaptureMetadataOutput new];
	if (!input || ![self.capture canAddInput:input] || ![self.capture canAddOutput:output]) { self.note.text = L(@"The camera is not available."); return; }
	[self.capture addInput:input];
	[self.capture addOutput:output];
	[output setMetadataObjectsDelegate:self queue:dispatch_get_main_queue()];
	output.metadataObjectTypes = @[AVMetadataObjectTypeQRCode];
	self.layer = [AVCaptureVideoPreviewLayer layerWithSession:self.capture];
	self.layer.videoGravity = AVLayerVideoGravityResizeAspectFill;
	self.layer.frame = self.view.bounds;
	[self.view.layer insertSublayer:self.layer atIndex:0];
	AVCaptureSession *c = self.capture;
	dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{ [c startRunning]; });
}

- (void)viewDidLayoutSubviews { [super viewDidLayoutSubviews]; self.layer.frame = self.view.bounds; }

- (void)viewWillDisappear:(BOOL)animated {
	[super viewWillDisappear:animated];
	AVCaptureSession *c = self.capture;
	dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{ [c stopRunning]; });
}

- (void)cancel { [self dismissViewControllerAnimated:YES completion:nil]; }

- (void)captureOutput:(AVCaptureOutput *)output didOutputMetadataObjects:(NSArray<__kindof AVMetadataObject *> *)objects fromConnection:(AVCaptureConnection *)connection {
	if (self.found) return;
	for (AVMetadataObject *o in objects) {
		NSString *text = [o isKindOfClass:[AVMetadataMachineReadableCodeObject class]] ? ((AVMetadataMachineReadableCodeObject *)o).stringValue : nil;
		if (![text hasPrefix:FGTransferMark]) continue;
		NSDictionary *d = [FGUtil parseJSON:[text substringFromIndex:FGTransferMark.length]];
		NSDictionary *session = [d isKindOfClass:[NSDictionary class]] ? d[@"s"] : nil;
		if (![session isKindOfClass:[NSDictionary class]]) continue;
		if (fabs([[NSDate date] timeIntervalSince1970] - FGDbl(d[@"t"])) > 180) { self.note.text = L(@"This code is too old. Close it and open it again on the other device."); continue; }
		self.found = YES;
		self.note.text = L(@"Opening your account…");
		NSDictionary *theme = [d[@"th"] isKindOfClass:[NSDictionary class]] ? d[@"th"] : nil;
		[[FGCore shared] importSession:session completion:^(NSDictionary *result) {
			// The other device's phrases, joined with mine (in the code: Grindr keeps the
			// account's phrases for its subscribers).
			NSMutableArray *mine = [[FGPhrases all] mutableCopy];
			for (id p in [d[@"p"] isKindOfClass:[NSArray class]] ? d[@"p"] : @[]) if ([p isKindOfClass:[NSString class]] && [p length] && ![mine containsObject:p]) [mine addObject:p];
			[[NSUserDefaults standardUserDefaults] setObject:mine forKey:@"fg.phrases"];
			[FGPhrases sync];
			NSDictionary *acct = [d[@"a"] isKindOfClass:[NSDictionary class]] ? d[@"a"] : nil;
			if (FGFlag(result[@"ok"]) && [FGUtil str:acct[@"m"]].length) [FGCore rememberAccount:[FGUtil str:acct[@"m"]] email:[FGUtil str:acct[@"e"]]];
			if (theme.count && FGFlag(result[@"ok"])) {
				// The other device's theme: mode and its colours (those it did not change are reset).
				NSUserDefaults *u = [NSUserDefaults standardUserDefaults];
				for (NSString *k in @[@"fg.theme", @"fg.theme.dark.background", @"fg.theme.dark.accent", @"fg.theme.dark.received", @"fg.theme.light.background", @"fg.theme.light.accent", @"fg.theme.light.received"]) {
					if ([theme[k] isKindOfClass:[NSString class]]) [u setObject:theme[k] forKey:k]; else [u removeObjectForKey:k];
				}
				[FGTheme refresh];
			}
			[self dismissViewControllerAnimated:YES completion:^{ if (self.onResult) self.onResult(result); }];
		}];
		return;
	}
}

@end
