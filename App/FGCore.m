#import "FG.h"
#import "fgcore.h"

NSString *const FGWSEventNotification = @"FGWSEventNotification";
NSString *const FGSignedOutNotification = @"FGSignedOutNotification";
NSString *const FGInboxChangedNotification = @"FGInboxChangedNotification";
NSString *const FGUnreadMayHaveChangedNotification = @"FGUnreadMayHaveChangedNotification";
NSString *const FGUnreadChangedNotification = @"FGUnreadChangedNotification";
NSString *const FGFavoriteChangedNotification = @"FGFavoriteChangedNotification";
NSString *const FGAlbumsChangedNotification = @"FGAlbumsChangedNotification";
NSString *const FGSentTapsChangedNotification = @"FGSentTapsChangedNotification";

static NSString *FGTake(char *raw) {
	if (!raw) return @"";
	NSString *s = [NSString stringWithUTF8String:raw] ?: @"";
	fg_free(raw);
	return s;
}

static void FGEventTrampoline(const char *type, const char *json, void *ctx) {
	NSString *t = type ? [NSString stringWithUTF8String:type] : @"";
	NSString *j = json ? [NSString stringWithUTF8String:json] : @"{}";
	id payload = [FGUtil parseJSON:j] ?: @{};
	dispatch_async(dispatch_get_main_queue(), ^{
		FGCore *core = (__bridge FGCore *)ctx;
		[core performSelector:@selector(handleEvent:payload:) withObject:t withObject:payload];
	});
}

@interface FGCore ()
@property (nonatomic, readwrite) BOOL hasSession;
@property (nonatomic, readwrite) BOOL wsConnected;
@property (nonatomic, strong) dispatch_queue_t queue;
@property (nonatomic) BOOL started;
@end

@implementation FGCore

+ (instancetype)shared {
	static FGCore *core;
	static dispatch_once_t once;
	dispatch_once(&once, ^{ core = [FGCore new]; });
	return core;
}

- (instancetype)init {
	if ((self = [super init])) {
		_queue = dispatch_queue_create("fg.core", DISPATCH_QUEUE_CONCURRENT);
		NSString *dir = [NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, YES).firstObject
			stringByAppendingPathComponent:@"FreeGrindRetro"];
		[[NSFileManager defaultManager] createDirectoryAtPath:dir withIntermediateDirectories:YES attributes:nil error:nil];
		// Keep account files out of iCloud/iTunes backups.
		NSURL *url = [NSURL fileURLWithPath:dir];
		[url setResourceValue:@YES forKey:NSURLIsExcludedFromBackupKey error:nil];
		_hasSession = fg_init(dir.UTF8String) == 1;
	}
	return self;
}

- (NSString *)profileId {
	return FGTake(fg_profile_id());
}

- (void)start {
	if (self.started) return;
	self.started = YES;
	fg_ws_start(FGEventTrampoline, (__bridge void *)self);
}

- (void)handleEvent:(NSString *)type payload:(id)payload {
	[FGJournal record:type payload:payload];
	if ([type isEqualToString:@"fg.ws_state"]) {
		self.wsConnected = FGFlag(payload[@"connected"]);
	} else if ([type isEqualToString:@"fg.signed_out"] || [type isEqualToString:@"fg.banned"]) {
		self.hasSession = NO;
		[[NSNotificationCenter defaultCenter] postNotificationName:FGSignedOutNotification object:nil userInfo:@{@"type": type}];
		return;
	}
	[[NSNotificationCenter defaultCenter] postNotificationName:FGWSEventNotification object:nil
		userInfo:@{@"type": type ?: @"", @"payload": payload ?: @{}}];
}

- (void)signInResult:(NSString *)text completion:(void (^)(NSDictionary *))completion {
	NSDictionary *result = [FGUtil parseJSON:text] ?: @{@"ok": @NO, @"error": @"invalid response"};
	dispatch_async(dispatch_get_main_queue(), ^{
		if (FGFlag(result[@"ok"])) self.hasSession = YES;
		completion(result);
	});
}

- (void)signInEmail:(NSString *)email password:(NSString *)password completion:(void (^)(NSDictionary *))completion {
	NSString *geohash = [FGLocation shared].geohash;
	dispatch_async(self.queue, ^{
		NSString *text = FGTake(fg_sign_in_email(email.UTF8String, password.UTF8String, geohash.UTF8String));
		[self signInResult:text completion:^(NSDictionary *r) {
			if (FGFlag(r[@"ok"])) [FGCore rememberAccount:@"email" email:email];
			completion(r);
		}];
	});
}

- (void)signInProvider:(NSString *)provider token:(NSString *)token completion:(void (^)(NSDictionary *))completion {
	NSString *geohash = [FGLocation shared].geohash;
	dispatch_async(self.queue, ^{
		NSString *text = FGTake(fg_sign_in_third_party(provider.UTF8String, token.UTF8String, geohash.UTF8String));
		[self signInResult:text completion:^(NSDictionary *r) {
			if (FGFlag(r[@"ok"])) [FGCore rememberAccount:provider email:nil];
			completion(r);
		}];
	});
}

// How this account signs in (email, google, apple, facebook) and its e-mail when known,
// kept on the phone for Me › Account (Grindr does not give them back).
+ (void)rememberAccount:(NSString *)method email:(nullable NSString *)email {
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	[d setObject:method forKey:@"fg.account.method"];
	if (email.length) [d setObject:email forKey:@"fg.account.email"]; else [d removeObjectForKey:@"fg.account.email"];
}

- (void)refreshAtGeohash:(NSString *)geohash completion:(void (^)(NSDictionary *))completion {
	if (!self.hasSession) { if (completion) dispatch_async(dispatch_get_main_queue(), ^{ completion(@{@"ok": @NO, @"error": @"no session"}); }); return; }
	const char *g = geohash.length ? geohash.UTF8String : NULL;
	dispatch_async(self.queue, ^{
		NSString *text = FGTake(fg_refresh_at_geohash(g));
		NSDictionary *result = [FGUtil parseJSON:text] ?: @{@"ok": @NO, @"error": @"invalid response"};
		if (completion) dispatch_async(dispatch_get_main_queue(), ^{ completion(result); });
	});
}

- (void)signOut {
	self.hasSession = NO;
	for (NSString *k in @[@"fg.account.method", @"fg.account.email"]) [[NSUserDefaults standardUserDefaults] removeObjectForKey:k];
	dispatch_async(self.queue, ^{ fg_sign_out(); });
	[[NSFileManager defaultManager] removeItemAtPath:[NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, YES).firstObject
		stringByAppendingPathComponent:@"fg-profiles.json"] error:nil];
	[[FGImageLoader shared] clearMemory];
	dispatch_async(dispatch_get_main_queue(), ^{ [[FGNotifier shared] clearAll]; [FGPeople forget]; [FGSentTaps forget]; });
}

- (NSDictionary *)exportSession {
	NSDictionary *d = [FGUtil parseJSON:FGTake(fg_export_session())];
	return [d[@"session"] isKindOfClass:[NSDictionary class]] ? d[@"session"] : nil;
}

- (void)importSession:(NSDictionary *)session completion:(void (^)(NSDictionary *))completion {
	NSString *json = [FGUtil jsonString:session];
	dispatch_async(self.queue, ^{
		NSString *text = FGTake(fg_import_session(json.UTF8String));
		dispatch_async(dispatch_get_main_queue(), ^{ self.started = NO; });   // a new connection to listen to
		[self signInResult:text completion:completion];
	});
}

- (void)finish:(NSString *)text completion:(FGJSONBlock)completion {
	NSDictionary *wrap = [FGUtil parseJSON:text];
	id json = nil;
	NSInteger status = 0;
	NSError *error = nil;
	if (!FGFlag(wrap[@"ok"])) {
		error = [NSError errorWithDomain:@"FG" code:-1 userInfo:@{NSLocalizedDescriptionKey: [FGUtil str:wrap[@"error"]] ?: @"Network error"}];
	} else {
		status = FGInt(wrap[@"status"]);
		NSString *body = wrap[@"body"];
		if ([body isKindOfClass:[NSString class]] && body.length) json = [FGUtil parseJSON:body];
		if (status < 200 || status >= 300) {
			NSString *message = [FGUtil str:[FGUtil value:json path:@"message"]];
			if (!message.length) message = [NSString stringWithFormat:@"HTTP %ld", (long)status];
			error = [NSError errorWithDomain:@"FG" code:status userInfo:@{NSLocalizedDescriptionKey: message}];
		}
	}
	dispatch_async(dispatch_get_main_queue(), ^{ completion(json, status, error); });
}

// Refused requests go in the journal: address without its parameters nor IDs.
+ (FGJSONBlock)noting:(NSString *)method path:(NSString *)path then:(FGJSONBlock)completion {
	return ^(id json, NSInteger status, NSError *error) {
		if (status >= 400 && status != 404 && ![FGJournal expects:status path:path]) {
			NSString *p = [path componentsSeparatedByString:@"?"].firstObject;
			p = [p stringByReplacingOccurrencesOfString:@"[0-9]{4,}" withString:@"#" options:NSRegularExpressionSearch range:NSMakeRange(0, p.length)];
			[FGJournal record:@"http" payload:@{@"status": @(status), @"request": [NSString stringWithFormat:@"%@ %@", method, p], @"answer": error.localizedDescription ?: @""}];
		}
		completion(json, status, error);
	};
}

- (void)request:(NSString *)method path:(NSString *)path body:(id)body completion:(FGJSONBlock)completion {
	NSString *bodyText = body ? [FGUtil jsonString:body] : nil;
	completion = [FGCore noting:method path:path then:completion];
	dispatch_async(self.queue, ^{
		NSString *text = FGTake(fg_request(method.UTF8String, path.UTF8String, bodyText.UTF8String));
		[self finish:text completion:completion];
	});
}

- (void)publicRequest:(NSString *)method path:(NSString *)path body:(id)body completion:(FGJSONBlock)completion {
	NSString *bodyText = body ? [FGUtil jsonString:body] : nil;
	dispatch_async(self.queue, ^{
		NSString *text = FGTake(fg_request_public(method.UTF8String, path.UTF8String, bodyText.UTF8String));
		[self finish:text completion:completion];
	});
}

- (void)upload:(NSString *)path method:(NSString *)method contentType:(NSString *)type data:(NSData *)data signed:(BOOL)sign completion:(FGJSONBlock)completion {
	completion = [FGCore noting:method path:path then:completion];
	dispatch_async(self.queue, ^{
		NSString *text = FGTake(fg_upload(method.UTF8String, path.UTF8String, type.UTF8String,
			(const uint8_t *)data.bytes, data.length, sign ? 1 : 0));
		[self finish:text completion:completion];
	});
}

- (void)fetchMedia:(NSString *)url video:(BOOL)video completion:(void (^)(NSData *))completion {
	dispatch_async(self.queue, ^{
		size_t len = 0;
		uint8_t *bytes = fg_fetch_media(url.UTF8String, video ? 1 : 0, &len);
		NSData *data = nil;
		if (bytes) {
			data = [NSData dataWithBytes:bytes length:len];
			fg_free_bytes(bytes, len);
		}
		completion(data);
	});
}

- (BOOL)sendCommand:(NSString *)type ref:(NSString *)ref payload:(id)payload {
	return fg_ws_send(type.UTF8String, ref.UTF8String, [FGUtil jsonString:payload].UTF8String) == 1;
}

- (void)setActive:(BOOL)active {
	fg_set_active(active ? 1 : 0);
}

- (NSDictionary *)versions {
	return [FGUtil parseJSON:FGTake(fg_version())] ?: @{};
}

@end
