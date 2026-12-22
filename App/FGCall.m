#import "FG.h"
#import <AVFoundation/AVFoundation.h>
#import <AudioToolbox/AudioToolbox.h>
#import <UserNotifications/UserNotifications.h>
#include <dlfcn.h>
#include <zlib.h>

// Video calls. Grindr sets the call up (/v1/video-call) and hands out a token;
// picture and sound go through Agora, as in the official app. Agora's
// framework is loaded only when a call starts: nothing at launch.

#pragma mark - The parts of AgoraRtcKit 4.5.2 used here

@protocol FGAgoraConfig <NSObject>
@property (nonatomic, copy) NSString *appId;
@end

@protocol FGAgoraCanvas <NSObject>
@property (nonatomic) NSUInteger uid;
@property (nonatomic, strong) UIView *view;
@property (nonatomic) NSUInteger renderMode;   // 1: fills the view
@end

@protocol FGAgoraOptions <NSObject>
@property (nonatomic) NSInteger channelProfile;    // 0: communication
@property (nonatomic) NSInteger clientRoleType;    // 1: broadcaster
@property (nonatomic) BOOL publishCameraTrack;
@property (nonatomic) BOOL publishMicrophoneTrack;
@property (nonatomic) BOOL autoSubscribeAudio;
@property (nonatomic) BOOL autoSubscribeVideo;
@end

@protocol FGAgoraEngine <NSObject>
+ (id<FGAgoraEngine>)sharedEngineWithConfig:(id)config delegate:(id)delegate;
+ (void)destroy;
- (int)enableVideo;
- (int)startPreview;
- (int)stopPreview;
- (int)setVideoEncoderConfiguration:(id)configuration;
- (int)setDefaultAudioRouteToSpeakerphone:(BOOL)speaker;
- (int)setupLocalVideo:(id)canvas;
- (int)setupRemoteVideo:(id)canvas;
- (int)joinChannelByToken:(NSString *)token channelId:(NSString *)channel uid:(NSUInteger)uid mediaOptions:(id)options joinSuccess:(id)block;
- (int)leaveChannel:(id)block;
- (int)muteLocalAudioStream:(BOOL)mute;
- (int)muteLocalVideoStream:(BOOL)mute;
- (int)enableLocalVideo:(BOOL)enabled;
- (int)switchCamera;
- (int)renewToken:(NSString *)token;
@end

@protocol FGAgoraEncoder <NSObject>
- (instancetype)initWithSize:(CGSize)size frameRate:(NSInteger)rate bitrate:(NSInteger)bitrate orientationMode:(NSInteger)orientation mirrorMode:(NSUInteger)mirror;
@end

static Class FGAgora(NSString *name) {
	static dispatch_once_t once;
	dispatch_once(&once, ^{
		NSString *path = [[NSBundle mainBundle].privateFrameworksPath stringByAppendingPathComponent:@"AgoraRtcKit.framework/AgoraRtcKit"];
		if (!dlopen(path.fileSystemRepresentation, RTLD_NOW)) [FGJournal record:@"call.framework" payload:@{@"error": @(dlerror() ?: "?")}];
	});
	return NSClassFromString(name);
}

#pragma mark - Token
// The token names the Agora application, the channel and the user number it
// was made for. Version 007: "007" + base64(zlib(signature, app, …, services)).

static NSData *FGInflate(NSData *data) {
	NSMutableData *out = [NSMutableData dataWithLength:8192];
	uLongf length = out.length;
	if (uncompress(out.mutableBytes, &length, data.bytes, data.length) != Z_OK) return nil;
	out.length = length;
	return out;
}

static BOOL FGShort(NSData *d, NSUInteger *at, uint16_t *value) {
	if (*at + 2 > d.length) return NO;
	const uint8_t *b = d.bytes;
	*value = (uint16_t)(b[*at] | b[*at + 1] << 8);
	*at += 2;
	return YES;
}

static NSString *FGText(NSData *d, NSUInteger *at) {
	uint16_t n;
	if (!FGShort(d, at, &n) || *at + n > d.length) return nil;
	NSString *s = [[NSString alloc] initWithData:[d subdataWithRange:NSMakeRange(*at, n)] encoding:NSUTF8StringEncoding];
	*at += n;
	return s ?: @"";   // the signature is not text
}

// {app, uid}; uid is missing when the token does not say.
static NSDictionary *FGReadToken(NSString *token) {
	if ([token hasPrefix:@"006"] && token.length > 35) return @{@"app": [token substringWithRange:NSMakeRange(3, 32)]};
	if (![token hasPrefix:@"007"]) return nil;
	NSData *packed = [[NSData alloc] initWithBase64EncodedString:[token substringFromIndex:3] options:NSDataBase64DecodingIgnoreUnknownCharacters];
	NSData *d = packed ? FGInflate(packed) : nil;
	NSUInteger at = 0;
	if (!d || !FGText(d, &at)) return nil;          // signature
	NSString *app = FGText(d, &at);
	if (app.length != 32) return nil;
	NSMutableDictionary *result = [@{@"app": app} mutableCopy];
	at += 12;                                       // issued at, lifetime, salt
	uint16_t services, type, rights;
	if (!FGShort(d, &at, &services) || !services || !FGShort(d, &at, &type) || type != 1 || !FGShort(d, &at, &rights)) return result;
	at += rights * 6;                               // each right: 2 bytes, then its end on 4
	NSString *channel = FGText(d, &at), *uid = channel ? FGText(d, &at) : nil;
	if (uid) result[@"uid"] = uid;
	return result;
}

#pragma mark - Call screen

typedef NS_ENUM(NSInteger, FGCallState) { FGCallRinging, FGCallCalling, FGCallConnecting, FGCallTalking, FGCallOver };

@interface FGCallViewController ()
@property (nonatomic, copy) NSString *profileId;
@property (nonatomic, copy) NSString *name;
@property (nonatomic, copy) NSString *channel;
@property (nonatomic, copy) NSString *token;
@property (nonatomic) BOOL incoming;
@property (nonatomic) FGCallState state;
@property (nonatomic, strong) id<FGAgoraEngine> engine;
@property (nonatomic, strong) NSMutableArray<NSNumber *> *uids;      // user numbers left to try
@property (nonatomic) NSUInteger remoteUid;
@property (nonatomic) NSInteger limit;                               // seconds allowed, 0 = unknown
@property (nonatomic) CFAbsoluteTime since;
@property (nonatomic, strong) NSTimer *clock;
@property (nonatomic) NSInteger ticks;
@property (nonatomic, strong) UIView *remoteView;
@property (nonatomic, strong) UIView *localView;
@property (nonatomic, strong) UIImageView *picture;
@property (nonatomic, strong) UILabel *title1;
@property (nonatomic, strong) UILabel *status;
@property (nonatomic, strong) UIStackView *buttons;
@property (nonatomic, strong) UIButton *mic;
@property (nonatomic, strong) UIButton *camera;
@property (nonatomic, strong) AVAudioPlayer *ring;
@end

static __weak FGCallViewController *FGCurrentCall;

@implementation FGCallViewController

- (instancetype)initWithProfile:(NSString *)profileId name:(NSString *)name channel:(NSString *)channel {
	if ((self = [super init])) {
		_profileId = [profileId copy];
		_name = [name copy];
		_channel = [channel copy];
		_incoming = channel.length > 0;
		_state = _incoming ? FGCallRinging : FGCallCalling;
		self.modalPresentationStyle = UIModalPresentationFullScreen;
	}
	return self;
}

- (UIStatusBarStyle)preferredStatusBarStyle { return UIStatusBarStyleLightContent; }

- (UIButton *)round:(NSString *)icon color:(UIColor *)color label:(NSString *)label action:(SEL)action {
	UIButton *b = [UIButton buttonWithType:UIButtonTypeCustom];
	[b setImage:[FGIcons named:icon] forState:UIControlStateNormal];
	b.tintColor = [UIColor whiteColor];
	b.backgroundColor = color;
	b.layer.cornerRadius = 30;
	b.accessibilityLabel = label;
	[b.widthAnchor constraintEqualToConstant:60].active = YES;
	[b.heightAnchor constraintEqualToConstant:60].active = YES;
	[b addTarget:self action:action forControlEvents:UIControlEventTouchUpInside];
	return b;
}

- (void)viewDidLoad {
	[super viewDidLoad];
	FGCurrentCall = self;
	self.view.backgroundColor = [UIColor blackColor];
	CGRect b = self.view.bounds;
	self.remoteView = [[UIView alloc] initWithFrame:b];
	self.remoteView.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
	[self.view addSubview:self.remoteView];
	self.localView = [[UIView alloc] initWithFrame:CGRectMake(b.size.width - 108, 74, 96, 136)];
	self.localView.autoresizingMask = UIViewAutoresizingFlexibleLeftMargin;
	self.localView.layer.cornerRadius = 10;
	self.localView.clipsToBounds = YES;
	self.localView.backgroundColor = [UIColor colorWithWhite:0.15 alpha:1];
	self.localView.hidden = YES;
	[self.view addSubview:self.localView];

	self.picture = [UIImageView new];
	self.picture.translatesAutoresizingMaskIntoConstraints = NO;
	self.picture.contentMode = UIViewContentModeScaleAspectFill;
	self.picture.clipsToBounds = YES;
	self.picture.layer.cornerRadius = 60;
	self.picture.backgroundColor = [FGTheme surface2];
	[self.view addSubview:self.picture];
	self.title1 = [FGTheme label:24 weight:UIFontWeightSemibold color:[UIColor whiteColor]];
	self.title1.textAlignment = NSTextAlignmentCenter;
	self.title1.text = self.name.length ? self.name : L(@"Someone");
	[self.view addSubview:self.title1];
	self.status = [FGTheme label:16 weight:UIFontWeightRegular color:[UIColor colorWithWhite:1 alpha:0.8]];
	self.status.textAlignment = NSTextAlignmentCenter;
	self.status.numberOfLines = 0;
	[self.view addSubview:self.status];
	self.buttons = [UIStackView new];
	self.buttons.translatesAutoresizingMaskIntoConstraints = NO;
	self.buttons.spacing = [UIScreen mainScreen].bounds.size.width <= 320 ? 12 : 22;
	[self.view addSubview:self.buttons];
	UILayoutGuide *safe = self.view.safeAreaLayoutGuide;
	[NSLayoutConstraint activateConstraints:@[
		[self.title1.topAnchor constraintEqualToAnchor:safe.topAnchor constant:18],
		[self.title1.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor constant:20],
		[self.title1.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor constant:-20],
		[self.status.topAnchor constraintEqualToAnchor:self.title1.bottomAnchor constant:4],
		[self.status.leadingAnchor constraintEqualToAnchor:self.title1.leadingAnchor],
		[self.status.trailingAnchor constraintEqualToAnchor:self.title1.trailingAnchor],
		[self.picture.centerXAnchor constraintEqualToAnchor:self.view.centerXAnchor],
		[self.picture.centerYAnchor constraintEqualToAnchor:self.view.centerYAnchor constant:-30],
		[self.picture.widthAnchor constraintEqualToConstant:120],
		[self.picture.heightAnchor constraintEqualToConstant:120],
		[self.buttons.centerXAnchor constraintEqualToAnchor:self.view.centerXAnchor],
		[self.buttons.bottomAnchor constraintEqualToAnchor:safe.bottomAnchor constant:-30],
	]];
	[FGAPI profiles:@[self.profileId] completion:^(id json, NSInteger s, NSError *e) {
		NSDictionary *p = FGDicts([FGUtil value:json path:@"profiles"]).firstObject;
		NSString *hash = [FGUtil str:p[@"profileImageMediaHash"]], *name = [FGUtil str:p[@"displayName"]];
		if (hash.length) [self.picture fg_setURL:[FGUtil thumbURL:hash] placeholder:nil];
		if (!self.name.length && name.length) { self.name = name; self.title1.text = name; }
	}];
	[self refresh];
	self.clock = [NSTimer scheduledTimerWithTimeInterval:1 target:self selector:@selector(tick) userInfo:nil repeats:YES];
	[UIApplication sharedApplication].idleTimerDisabled = YES;
	if (self.incoming) [self startRinging];
	else [self withPermissions:^{ [self place]; }];
}

- (void)refresh {
	for (UIView *v in self.buttons.arrangedSubviews) [v removeFromSuperview];
	UIColor *plain = [UIColor colorWithWhite:0.3 alpha:0.75], *red = [FGTheme danger], *green = [UIColor colorWithRed:0.18 green:0.7 blue:0.33 alpha:1];
	if (self.state == FGCallRinging) {
		self.status.text = L(@"Incoming video call");
		self.buttons.spacing = 80;
		[self.buttons addArrangedSubview:[self round:@"phone-off" color:red label:L(@"Decline") action:@selector(hangUp)]];
		[self.buttons addArrangedSubview:[self round:@"video" color:green label:L(@"Answer") action:@selector(answer)]];
		return;
	}
	self.buttons.spacing = [UIScreen mainScreen].bounds.size.width <= 320 ? 12 : 22;
	self.mic = [self round:self.mic.selected ? @"mic-off" : @"mic" color:plain label:L(@"Microphone") action:@selector(toggleMic)];
	self.camera = [self round:self.camera.selected ? @"video-off" : @"video" color:plain label:L(@"Camera") action:@selector(toggleCamera)];
	for (UIButton *b in @[self.mic, self.camera, [self round:@"camera-turn" color:plain label:L(@"Switch camera") action:@selector(turnCamera)],
		[self round:@"phone-off" color:red label:L(@"Hang up") action:@selector(hangUp)]]) [self.buttons addArrangedSubview:b];
	if (self.state == FGCallCalling) self.status.text = L(@"Calling…");
	else if (self.state == FGCallConnecting) self.status.text = L(@"Connecting…");
}

- (void)tick {
	self.ticks++;
	if (self.state == FGCallTalking) {
		NSInteger s = (NSInteger)(CFAbsoluteTimeGetCurrent() - self.since);
		NSString *text = [NSString stringWithFormat:@"%ld:%02ld", (long)s / 60, (long)s % 60];
		if (self.limit > 0) {
			NSInteger left = self.limit - s;
			if (left <= 0) { [self endWith:L(@"Your call time for today is used up.")]; return; }
			if (left <= 60) text = [text stringByAppendingFormat:@"  ·  %@", [NSString stringWithFormat:L(@"%ld s left"), (long)left]];
		}
		self.status.text = text;
	} else if (self.ticks > 45 && self.state != FGCallOver) {
		[self endWith:self.incoming ? nil : L(@"No answer")];
	}
}

#pragma mark Ringing

- (void)startRinging {
	NSString *key = [[NSUserDefaults standardUserDefaults] stringForKey:@"fg.sound.ring"] ?: @"freegrind";
	NSURL *file = [FGSounds urlFor:key];
	self.ring = file ? [[AVAudioPlayer alloc] initWithContentsOfURL:file error:nil] : nil;
	// A ringtone plays on until answered; a short sound comes back every 2.6 s.
	if (self.ring.duration > 2.6) self.ring.numberOfLoops = -1;
	[self ringOnce];
}

- (void)ringOnce {
	if (self.state != FGCallRinging) return;
	[self.ring play];
	AudioServicesPlaySystemSound(kSystemSoundID_Vibrate);
	[self performSelector:@selector(ringOnce) withObject:nil afterDelay:2.6];
}

- (void)stopRinging {
	[NSObject cancelPreviousPerformRequestsWithTarget:self selector:@selector(ringOnce) object:nil];
	[self.ring stop];
}

#pragma mark Setting the call up

- (void)withPermissions:(void (^)(void))then {
	[AVCaptureDevice requestAccessForMediaType:AVMediaTypeVideo completionHandler:^(BOOL camera) {
		[[AVAudioSession sharedInstance] requestRecordPermission:^(BOOL microphone) {
			dispatch_async(dispatch_get_main_queue(), ^{
				if (self.state == FGCallOver) return;
				if (!camera || !microphone) { [self endWith:L(@"Allow the camera and the microphone in Settings → Privacy.")]; return; }
				then();
			});
		}];
	}];
}

- (void)place {
	[[FGCore shared] request:@"POST" path:@"/v1/video-call" body:@{@"targetProfileId": @(self.profileId.longLongValue)} completion:^(id json, NSInteger status, NSError *e) {
		// Grindr answers 400 when the person can't be called: offline.
		if (status == 400 && self.state != FGCallOver) {
			[FGJournal record:@"call.refused" payload:@{@"status": @400, @"message": [FGUtil str:[FGUtil value:json path:@"message"]]}];
			[self endWith:L(@"This person is offline. Try again when they are online.")];
			return;
		}
		[self received:json error:e];
	}];
}

- (void)answer {
	[self stopRinging];
	self.state = FGCallConnecting;
	self.ticks = 0;
	[self refresh];
	[self withPermissions:^{
		[[FGCore shared] request:@"PATCH" path:@"/v1/video-call/join" body:@{@"channelId": self.channel} completion:^(id json, NSInteger status, NSError *e) {
			[self received:json error:e];
		}];
	}];
}

- (void)received:(id)json error:(NSError *)e {
	if (self.state == FGCallOver) {   // hung up while Grindr was answering
		NSString *late = [FGUtil str:[FGUtil value:json path:@"channelId"]];
		if (late.length) [self tellLeft:late];
		return;
	}
	NSString *channel = [FGUtil str:[FGUtil value:json path:@"channelId"]], *token = [FGUtil str:[FGUtil value:json path:@"token"]];
	if (e || !token.length || (!channel.length && !self.channel.length)) {
		NSString *why = [FGUtil str:[FGUtil value:json path:@"message"]];
		if (!why.length) why = e.localizedDescription ?: [FGUtil str:[FGUtil value:json path:@"result"]];
		[FGJournal record:@"call.refused" payload:@{@"result": [FGUtil str:[FGUtil value:json path:@"result"]], @"message": why ?: @""}];
		[self endWith:why.length ? [NSString stringWithFormat:@"%@\n%@", L(@"The call could not start"), why] : L(@"The call could not start")];
		return;
	}
	if (channel.length) self.channel = channel;
	self.token = token;
	self.limit = (NSInteger)FGInt([FGUtil value:json path:@"maxSeconds"]);
	[self joinChannel];
}

- (void)joinChannel {
	NSDictionary *about = FGReadToken(self.token);
	Class Engine = FGAgora(@"AgoraRtcEngineKit"), Config = NSClassFromString(@"AgoraRtcEngineConfig");
	if (!about || !Engine || !Config) {
		[FGJournal record:@"call.setup" payload:@{@"token": [self.token substringToIndex:MIN((NSUInteger)3, self.token.length)], @"readable": @(about != nil), @"engine": @(Engine != nil)}];
		[self endWith:L(@"The call could not start")];
		return;
	}
	id<FGAgoraConfig> config = [Config new];
	config.appId = about[@"app"];
	self.engine = [(id)Engine sharedEngineWithConfig:config delegate:self];
	[self.engine enableVideo];
	[self.engine setDefaultAudioRouteToSpeakerphone:YES];
	Class Encoder = NSClassFromString(@"AgoraVideoEncoderConfiguration");
	id encoder = [(id<FGAgoraEncoder>)[Encoder alloc] initWithSize:CGSizeMake(640, 360) frameRate:15 bitrate:0 orientationMode:0 mirrorMode:0];
	if (encoder) [self.engine setVideoEncoderConfiguration:encoder];
	self.localView.hidden = NO;
	id<FGAgoraCanvas> canvas = [NSClassFromString(@"AgoraRtcVideoCanvas") new];
	canvas.uid = 0;
	canvas.view = self.localView;
	canvas.renderMode = 1;
	[self.engine setupLocalVideo:canvas];
	[self.engine startPreview];
	// The user number must be the one the token was made for.
	self.uids = [NSMutableArray array];
	NSNumber *mine = @([FGCore shared].profileId.longLongValue);
	if (about[@"uid"]) [self.uids addObject:@([about[@"uid"] longLongValue])];
	for (NSNumber *n in @[mine, @0]) if (![self.uids containsObject:n]) [self.uids addObject:n];
	[self enter];
}

- (void)enter {
	NSNumber *uid = self.uids.firstObject;
	if (!uid) { [self endWith:L(@"The call could not start")]; return; }
	[self.uids removeObjectAtIndex:0];
	id<FGAgoraOptions> o = [NSClassFromString(@"AgoraRtcChannelMediaOptions") new];
	o.channelProfile = 0;
	o.clientRoleType = 1;
	o.publishCameraTrack = YES;
	o.publishMicrophoneTrack = YES;
	o.autoSubscribeAudio = YES;
	o.autoSubscribeVideo = YES;
	int code = [self.engine joinChannelByToken:self.token channelId:self.channel uid:uid.unsignedIntegerValue mediaOptions:o joinSuccess:nil];
	if (code != 0) {
		[FGJournal record:@"call.join" payload:@{@"code": @(code)}];
		[self endWith:L(@"The call could not start")];
	}
}

#pragma mark Agora events

- (void)onMain:(void (^)(void))block {
	if ([NSThread isMainThread]) block(); else dispatch_async(dispatch_get_main_queue(), block);
}

- (void)rtcEngine:(id)engine didJoinedOfUid:(NSUInteger)uid elapsed:(NSInteger)elapsed {
	[self onMain:^{
		if (self.state == FGCallOver) return;
		self.remoteUid = uid;
		id<FGAgoraCanvas> canvas = [NSClassFromString(@"AgoraRtcVideoCanvas") new];
		canvas.uid = uid;
		canvas.view = self.remoteView;
		canvas.renderMode = 1;
		[self.engine setupRemoteVideo:canvas];
		self.state = FGCallTalking;
		self.since = CFAbsoluteTimeGetCurrent();
		self.picture.hidden = YES;
	}];
}

- (void)rtcEngine:(id)engine didOfflineOfUid:(NSUInteger)uid reason:(NSUInteger)reason {
	[self onMain:^{ if (uid == self.remoteUid) [self endWith:L(@"Call ended")]; }];
}

- (void)rtcEngine:(id)engine didVideoMuted:(BOOL)muted byUid:(NSUInteger)uid {
	[self onMain:^{ if (uid == self.remoteUid) self.picture.hidden = !muted; }];
}

- (void)rtcEngine:(id)engine didOccurError:(NSInteger)code {
	[self onMain:^{
		if (self.state == FGCallOver) return;
		[FGJournal record:@"call.error" payload:@{@"code": @(code)}];
		// 110: this token is for another user number. 17: already in the channel.
		if (code == 110 && self.uids.count) { [self.engine leaveChannel:nil]; [self enter]; }
		else if (code == 101 || code == 109 || code == 110) [self endWith:[NSString stringWithFormat:@"%@ (%ld)", L(@"The call could not start"), (long)code]];
	}];
}

- (void)rtcEngine:(id)engine connectionChangedToState:(NSInteger)state reason:(NSInteger)reason {
	[self onMain:^{
		// State 5: refused. Reason 8: invalid token.
		if (state != 5 || self.state == FGCallOver) return;
		[FGJournal record:@"call.connection" payload:@{@"reason": @(reason)}];
		if (reason == 8 && self.uids.count) { [self.engine leaveChannel:nil]; [self enter]; }
		else [self endWith:L(@"Connection lost")];
	}];
}

- (void)rtcEngine:(id)engine tokenPrivilegeWillExpire:(NSString *)token {
	[[FGCore shared] request:@"PATCH" path:@"/v1/video-call" body:nil completion:^(id json, NSInteger status, NSError *e) {
		NSString *fresh = [FGUtil str:[FGUtil value:json path:@"token"]];
		if (fresh.length && self.state != FGCallOver) [self.engine renewToken:fresh];
	}];
}

#pragma mark Buttons

- (void)toggleMic {
	self.mic.selected = !self.mic.selected;
	[self.mic setImage:[FGIcons named:self.mic.selected ? @"mic-off" : @"mic"] forState:UIControlStateNormal];
	[self.engine muteLocalAudioStream:self.mic.selected];
}

- (void)toggleCamera {
	self.camera.selected = !self.camera.selected;
	[self.camera setImage:[FGIcons named:self.camera.selected ? @"video-off" : @"video"] forState:UIControlStateNormal];
	[self.engine muteLocalVideoStream:self.camera.selected];
	[self.engine enableLocalVideo:!self.camera.selected];
	self.localView.hidden = self.camera.selected;
}

- (void)turnCamera { [self.engine switchCamera]; }

- (void)hangUp { [self endWith:nil]; }

- (void)tellLeft:(NSString *)channel {
	[[FGCore shared] request:@"PATCH" path:@"/v1/video-call/leave" body:@{@"channelId": channel} completion:^(id j, NSInteger s, NSError *e) {}];
}

- (void)endWith:(NSString *)why {
	if (self.state == FGCallOver) return;
	self.state = FGCallOver;
	[self stopRinging];
	[self.clock invalidate];
	[UIApplication sharedApplication].idleTimerDisabled = NO;
	if (self.channel.length) [self tellLeft:self.channel];
	if (self.engine) {
		[self.engine stopPreview];
		[self.engine leaveChannel:nil];
		self.engine = nil;
		// Blocks until Agora has stopped: not on the main thread.
		dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{ [(id)FGAgora(@"AgoraRtcEngineKit") destroy]; });
	}
	FGCurrentCall = nil;
	for (UIView *v in self.buttons.arrangedSubviews) [v removeFromSuperview];
	self.localView.hidden = YES;
	self.status.text = why ?: L(@"Call ended");
	dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (int64_t)((why.length > 24 ? 3.5 : 1.2) * NSEC_PER_SEC)), dispatch_get_main_queue(), ^{
		[self.presentingViewController dismissViewControllerAnimated:YES completion:nil];
		[[NSNotificationCenter defaultCenter] postNotificationName:FGInboxChangedNotification object:nil];
	});
}

@end

#pragma mark - Incoming calls

@implementation FGCalls

+ (void)start {
	static BOOL listening;
	if (listening) return;
	listening = YES;
	[[NSNotificationCenter defaultCenter] addObserver:self selector:@selector(event:) name:FGWSEventNotification object:nil];
	[[NSNotificationCenter defaultCenter] addObserver:self selector:@selector(showWaiting) name:UIApplicationDidBecomeActiveNotification object:nil];
}

static NSDictionary *FGWaitingCall;   // arrived in the background: {sender, channel, at}

+ (void)event:(NSNotification *)note {
	if (![note.userInfo[@"type"] isEqualToString:@"videocall.v1.incoming_call"]) return;
	NSDictionary *p = [FGUtil value:note.userInfo path:@"payload.payload"];
	NSString *sender = [FGUtil str:[FGUtil value:p path:@"senderId"]], *channel = [FGUtil str:[FGUtil value:p path:@"channelId"]];
	if (!sender.length || !channel.length || [[FGCurrentCall channel] isEqualToString:channel]) return;
	if (FGCurrentCall) {   // already in a call: decline
		[[FGCore shared] request:@"PATCH" path:@"/v1/video-call/leave" body:@{@"channelId": channel} completion:^(id j, NSInteger s, NSError *e) {}];
		return;
	}
	FGWaitingCall = @{@"sender": sender, @"channel": channel, @"at": @(CFAbsoluteTimeGetCurrent())};
	if ([UIApplication sharedApplication].applicationState == UIApplicationStateBackground) {
		NSString *name = [[NSUserDefaults standardUserDefaults] dictionaryForKey:@"fg.names"][sender];
		UNMutableNotificationContent *content = [UNMutableNotificationContent new];
		content.title = name.length ? name : L(@"Someone");
		content.body = [@"📹 " stringByAppendingString:L(@"Incoming video call")];
		content.sound = [FGNotifier sound];
		[[UNUserNotificationCenter currentNotificationCenter] addNotificationRequest:
			[UNNotificationRequest requestWithIdentifier:channel content:content trigger:nil] withCompletionHandler:nil];
		return;
	}
	[self showWaiting];
}

+ (void)showWaiting {
	NSDictionary *c = FGWaitingCall;
	FGWaitingCall = nil;
	if (!c || CFAbsoluteTimeGetCurrent() - FGDbl(c[@"at"]) > 40 || FGCurrentCall) return;
	NSString *name = [[NSUserDefaults standardUserDefaults] dictionaryForKey:@"fg.names"][c[@"sender"]];
	[self show:[[FGCallViewController alloc] initWithProfile:c[@"sender"] name:name channel:c[@"channel"]]];
}

+ (void)show:(UIViewController *)call {
	UIViewController *top = ((FGAppDelegate *)[UIApplication sharedApplication].delegate).window.rootViewController;
	while (top.presentedViewController && !top.presentedViewController.isBeingDismissed) top = top.presentedViewController;
	[top presentViewController:call animated:YES completion:nil];
}

+ (void)call:(NSString *)profileId name:(NSString *)name from:(UIViewController *)vc {
	if (FGCurrentCall) return;
	[[FGCore shared] request:@"GET" path:@"/v3/video-call" body:nil completion:^(id json, NSInteger status, NSError *e) {
		id left = [FGUtil value:json path:@"remainingSeconds"];
		if (!e && left && FGInt(left) <= 0) { [FGUtil alert:vc title:L(@"Your call time for today is used up.") message:nil]; return; }
		NSString *message = !e && FGInt(left) > 0 && FGInt(left) < 36000 ? [NSString stringWithFormat:L(@"Grindr leaves you %ld seconds of video call today."), (long)FGInt(left)] : nil;
		UIAlertController *a = [UIAlertController alertControllerWithTitle:[NSString stringWithFormat:L(@"Video call %@?"), name.length ? name : L(@"this profile")]
			message:message preferredStyle:UIAlertControllerStyleAlert];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Call") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			[self show:[[FGCallViewController alloc] initWithProfile:profileId name:name channel:nil]];
		}]];
		[vc presentViewController:a animated:YES completion:nil];
	}];
}

@end
