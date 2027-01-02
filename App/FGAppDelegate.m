#import "FG.h"
#import <UserNotifications/UserNotifications.h>
#import <WebKit/WebKit.h>

@interface FGAppDelegate () <UNUserNotificationCenterDelegate>
@end

@implementation FGAppDelegate

// Recovery after crashes at launch: 2 in a row clear the caches and the
// filters, 4 also put the saved session aside (sign in again). The chosen
// location is kept: dropping it would send the real one to Grindr without
// the user knowing. The crash reason is shown once.
- (NSString *)recoverIfNeeded {
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	NSInteger unfinished = [d integerForKey:@"fg.unfinishedLaunches"] - 1;   // this launch already counted
	NSFileManager *fm = [NSFileManager defaultManager];
	NSString *dir = [NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, YES).firstObject
		stringByAppendingPathComponent:@"FreeGrindRetro"];
	NSMutableString *report = [NSMutableString string];
	for (NSString *name in @[@"crash.txt", @"panic.txt", @"signal.txt"]) {
		NSString *path = [dir stringByAppendingPathComponent:name];
		NSString *text = [NSString stringWithContentsOfFile:path encoding:NSUTF8StringEncoding error:nil];
		if (text.length) [report appendFormat:@"%@\n", text];
		[fm removeItemAtPath:path error:nil];
	}
	if (unfinished >= 2) {
		NSString *caches = [NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, YES).firstObject
			stringByAppendingPathComponent:@"fg-images"];
		[fm removeItemAtPath:caches error:nil];
		for (NSString *key in @[@"fg.notify.seen", @"fg.notify.lastMessage", @"fg.names", @"fg.filters", @"fg.inbox.filters"]) [d removeObjectForKey:key];
		[report appendString:@"\n[Recovery] Image cache, notification state and filters cleared."];
	}
	if (unfinished >= 4) {
		for (NSString *name in @[@"session.json", @"signing.json"]) {
			NSString *path = [dir stringByAppendingPathComponent:name];
			[fm removeItemAtPath:[path stringByAppendingString:@".bak"] error:nil];
			[fm moveItemAtPath:path toPath:[path stringByAppendingString:@".bak"] error:nil];
		}
		[report appendString:@"\n[Recovery] Saved session put aside: sign in again."];
	}
	dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (int64_t)(10 * NSEC_PER_SEC)), dispatch_get_main_queue(), ^{ [self launchSurvived]; });
	return report.length ? report : nil;
}

- (void)launchSurvived { [[NSUserDefaults standardUserDefaults] setInteger:0 forKey:@"fg.unfinishedLaunches"]; }

- (void)showCrashReport:(NSString *)report {
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"The app crashed last time")
		message:[NSString stringWithFormat:@"%@\n\n%@", L(@"Send this report so it can be fixed:"), report.length > 1500 ? [report substringToIndex:1500] : report]
		preferredStyle:UIAlertControllerStyleAlert];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Copy report") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
		[UIPasteboard generalPasteboard].string = report;
	}]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Close") style:UIAlertActionStyleCancel handler:nil]];
	[self.window.rootViewController presentViewController:a animated:YES completion:nil];
}

- (BOOL)application:(UIApplication *)application didFinishLaunchingWithOptions:(NSDictionary *)launchOptions {
	NSString *report = [self recoverIfNeeded];
	// Woken by iOS in the background: not a launch the user saw fail.
	if (application.applicationState == UIApplicationStateBackground) [self launchSurvived];
	[FGTheme refresh];
	[FGTheme apply];
	self.window = [[UIWindow alloc] initWithFrame:[UIScreen mainScreen].bounds];
	[self paintWindow];
	[UNUserNotificationCenter currentNotificationCenter].delegate = self;
	[application setMinimumBackgroundFetchInterval:[FGNotifier shared].enabled
		? UIApplicationBackgroundFetchIntervalMinimum : UIApplicationBackgroundFetchIntervalNever];

	[[NSNotificationCenter defaultCenter] addObserver:self selector:@selector(signedOut:) name:FGSignedOutNotification object:nil];

	if ([FGCore shared].hasSession) [self showMain];
	else [self showSignIn];
	[self.window makeKeyAndVisible];
	if ([FGCore shared].hasSession) [FGAppLock lockIfNeeded:self.window];
	if (report) {
		dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (int64_t)(1 * NSEC_PER_SEC)), dispatch_get_main_queue(), ^{
			[FGJournal record:@"crash" payload:@{@"report": report}];
			[self showCrashReport:report];
		});
	}
	return YES;
}

- (void)paintWindow {
	self.window.backgroundColor = [FGTheme background];
	self.window.tintColor = [FGTheme accent];
	// Keyboards, alerts and pickers follow the app's palette, not the iPhone's.
	if (@available(iOS 13.0, *)) self.window.overrideUserInterfaceStyle = [FGTheme light] ? UIUserInterfaceStyleLight : UIUserInterfaceStyleDark;
}

// The screens are built again in the new palette (colours are read when a screen is made).
- (void)themeChanged:(BOOL)backToDisplay {
	[FGTheme apply];
	[self paintWindow];
	if (![FGCore shared].hasSession) { [self showSignIn]; return; }
	UITabBarController *old = (UITabBarController *)self.window.rootViewController;
	NSUInteger tab = [old isKindOfClass:[UITabBarController class]] ? old.selectedIndex : 0;
	[self showMain];
	UITabBarController *tabs = (UITabBarController *)self.window.rootViewController;
	tabs.selectedIndex = backToDisplay ? 4 : tab;
	if (backToDisplay) [(UINavigationController *)tabs.selectedViewController pushViewController:[[FGDisplaySettingsViewController alloc] initWithStyle:UITableViewStyleGrouped] animated:NO];
}

- (void)showMain {
	[[FGCore shared] start];
	[FGCalls start];
	[[FGNotifier shared] performSelector:@selector(requestBadgePermission)];   // also starts listening
	[FGAPI taps:^(id json, NSInteger s, NSError *e) {
		if (!e) [[FGNotifier shared] updateTaps:[FGUtil value:json path:@"profiles"]];
	}];
	[self countUnread];
	static BOOL observing;
	if (!observing) {
		observing = YES;
		NSNotificationCenter *nc = [NSNotificationCenter defaultCenter];
		[nc addObserver:self selector:@selector(unreadChanged) name:FGUnreadChangedNotification object:nil];
		[nc addObserver:self selector:@selector(countUnreadSoon) name:FGUnreadMayHaveChangedNotification object:nil];
		[nc addObserver:self selector:@selector(liveEvent:) name:FGWSEventNotification object:nil];
		[[FGOutbox shared] watch];   // messages that waited for the network leave by themselves
		// Also every minute while the app is open: a message read on another
		// device, or missed by the real-time connection, is caught up.
		[NSTimer scheduledTimerWithTimeInterval:60 target:self selector:@selector(countUnread) userInfo:nil repeats:YES];
	}
	[[FGLocation shared] refresh:nil];

	UITabBarController *tabs = [UITabBarController new];
	NSArray *items = @[
		@[[FGGridViewController new], @"Explorer", @"square.grid"],
		@[[FGRightNowViewController new], @"Right Now", @"splash"],
		@[[FGInterestViewController new], @"Interest", @"flame"],
		@[[FGMessagesViewController new], @"Chats", @"bubble"],
		@[[FGMeViewController new], @"Me", @"person"],
	];
	NSMutableArray *navs = [NSMutableArray array];
	NSInteger i = 0;
	for (NSArray *item in items) {
		UIViewController *vc = item[0];
		// No screen titles at the top: that space holds each tab's filters.
		vc.navigationItem.title = @"";
		// Pages opened from here: an arrow alone, no "Back".
		vc.navigationItem.backBarButtonItem = [[UIBarButtonItem alloc] initWithTitle:@"" style:UIBarButtonItemStylePlain target:nil action:nil];
		UINavigationController *nav = [[UINavigationController alloc] initWithRootViewController:vc];
		nav.tabBarItem = [[UITabBarItem alloc] initWithTitle:L(item[1]) image:[self tabIcon:i] tag:i];
		[navs addObject:nav];
		i++;
	}
	tabs.viewControllers = navs;
	self.window.rootViewController = tabs;
}

#pragma mark Unread messages

// From the first page of the inbox, as Grindr counts them.
- (void)countUnread {
	if (![FGCore shared].hasSession || [UIApplication sharedApplication].applicationState == UIApplicationStateBackground) return;
	[FGAPI inboxPage:1 completion:^(id json, NSInteger s, NSError *e) {
		if (e) return;
		NSInteger unread = 0;
		for (NSDictionary *entry in FGDicts([FGUtil value:json path:@"entries"])) unread += FGInt([FGUtil value:entry path:@"data.unreadCount"]);
		[[FGNotifier shared] setUnreadMessages:unread];
	}];
}

// Several events close together give one count.
- (void)countUnreadSoon {
	[NSObject cancelPreviousPerformRequestsWithTarget:self selector:@selector(countUnread) object:nil];
	[self performSelector:@selector(countUnread) withObject:nil afterDelay:1.5];
}

- (void)liveEvent:(NSNotification *)note {
	if ([note.userInfo[@"type"] hasPrefix:@"chat."]) dispatch_async(dispatch_get_main_queue(), ^{ [self countUnreadSoon]; });
}

// The Chats tab shows the same number as the app icon.
- (void)unreadChanged {
	dispatch_async(dispatch_get_main_queue(), ^{
		UITabBarController *tabs = (UITabBarController *)self.window.rootViewController;
		if (![tabs isKindOfClass:[UITabBarController class]] || tabs.viewControllers.count < 4) return;
		NSInteger n = [[NSUserDefaults standardUserDefaults] integerForKey:@"fg.badge.messages"];
		tabs.viewControllers[3].tabBarItem.badgeValue = n > 0 ? [NSString stringWithFormat:@"%ld", (long)n] : nil;
	});
}

- (UIImage *)tabIcon:(NSInteger)index { return [FGIcons named:@[@"tab-grid", @"tab-splash", @"tab-fire", @"tab-chat", @"tab-user"][index]]; }

- (void)showSignIn {
	UINavigationController *nav = [[UINavigationController alloc] initWithRootViewController:[FGSignInViewController new]];
	nav.navigationBarHidden = YES;
	self.window.rootViewController = nav;
}

- (void)signedOut:(NSNotification *)note {
	[[FGCore shared] signOut];
	[self showSignIn];
	if ([note.userInfo[@"type"] isEqualToString:@"fg.banned"]) {
		[FGUtil alert:self.window.rootViewController title:L(@"Account restricted") message:L(@"Grindr reports this account as banned.")];
	}
}

- (void)applicationWillEnterForeground:(UIApplication *)application {
	[FGAppLock lockIfNeeded:self.window];
}

- (void)applicationDidBecomeActive:(UIApplication *)application {
	[[FGNotifier shared] enterForeground];
	[[FGCore shared] setActive:YES];
	[[FGNotifier shared] resetBadge];
	[self countUnread];
	[FGPhrases syncIfDue];   // phrases added or removed on another device
	if ([FGCore shared].hasSession && self.window.rootViewController) [FGUpdates autoFrom:self.window.rootViewController];   // a new version: once a day
	// Auto: iOS may have switched between light and dark meanwhile. Not over a
	// call or a photo, which would close.
	if ([[FGTheme mode] isEqualToString:@"auto"] && !self.window.rootViewController.presentedViewController && [FGTheme refresh]) [self themeChanged:NO];
}

- (void)applicationWillTerminate:(UIApplication *)application { [self launchSurvived]; }

- (void)applicationDidEnterBackground:(UIApplication *)application {
	[self launchSurvived];   // left by the user before the 10 seconds: not a crash
	[[FGNotifier shared] enterBackground];
	if ([FGNotifier shared].realtime) return;   // stays connected, see FGNotifier
	// Keep the socket a little while so a reply in progress still arrives.
	__block UIBackgroundTaskIdentifier task = [application beginBackgroundTaskWithExpirationHandler:^{
		[[FGCore shared] setActive:NO];
		[application endBackgroundTask:task];
		task = UIBackgroundTaskInvalid;
	}];
	dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (int64_t)(25 * NSEC_PER_SEC)), dispatch_get_main_queue(), ^{
		if (application.applicationState == UIApplicationStateBackground) [[FGCore shared] setActive:NO];
		if (task != UIBackgroundTaskInvalid) { [application endBackgroundTask:task]; task = UIBackgroundTaskInvalid; }
	});
}

- (void)application:(UIApplication *)application performFetchWithCompletionHandler:(void (^)(UIBackgroundFetchResult))completionHandler {
	[[FGCore shared] setActive:YES];
	[[FGOutbox shared] resume];   // messages that waited for the network
	[[FGNotifier shared] backgroundFetch:^(UIBackgroundFetchResult result) {
		if (application.applicationState == UIApplicationStateBackground && ![FGNotifier shared].realtime) [[FGCore shared] setActive:NO];
		// A new version, at most once a day (notified, as the messages are).
		[FGUpdates backgroundCheck:^{ completionHandler(result); }];
	}];
}

- (void)userNotificationCenter:(UNUserNotificationCenter *)center willPresentNotification:(UNNotification *)notification
	withCompletionHandler:(void (^)(UNNotificationPresentationOptions))completionHandler {
	completionHandler(UNNotificationPresentationOptionAlert | UNNotificationPresentationOptionSound);
}

- (void)userNotificationCenter:(UNUserNotificationCenter *)center didReceiveNotificationResponse:(UNNotificationResponse *)response
	withCompletionHandler:(void (^)(void))completionHandler {
	UITabBarController *tabs = (UITabBarController *)self.window.rootViewController;
	if ([tabs isKindOfClass:[UITabBarController class]]) {
		tabs.selectedIndex = 3;
		// Straight to the conversation of the notification ("<id>:<id>").
		NSString *mine = [FGCore shared].profileId, *other = nil;
		NSArray *ids = [[FGUtil str:response.notification.request.content.userInfo[@"conversationId"]] componentsSeparatedByString:@":"];
		if (ids.count == 2 && [ids containsObject:mine ?: @""]) other = [ids[0] isEqualToString:mine] ? ids[1] : ids[0];
		if (other.length) {
			UINavigationController *nav = tabs.selectedViewController;
			[FGActions openChat:nav profile:other name:[[NSUserDefaults standardUserDefaults] dictionaryForKey:@"fg.names"][other]];
		}
	}
	completionHandler();
}

@end

#pragma mark - Sign in

@interface FGSignInViewController () <UITextFieldDelegate>
@property (nonatomic, strong) UITextField *email;
@property (nonatomic, strong) UITextField *password;
@property (nonatomic, strong) UIActivityIndicatorView *spinner;
@property (nonatomic, strong) UIStackView *stack;
@end

@implementation FGSignInViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.view.backgroundColor = [FGTheme background];

	UIScrollView *scroll = [UIScrollView new];
	scroll.translatesAutoresizingMaskIntoConstraints = NO;
	scroll.keyboardDismissMode = UIScrollViewKeyboardDismissModeInteractive;
	[self.view addSubview:scroll];

	UIImageView *logo = [[UIImageView alloc] initWithImage:[UIImage imageNamed:@"Logo"]];
	logo.contentMode = UIViewContentModeScaleAspectFit;
	logo.translatesAutoresizingMaskIntoConstraints = NO;
	[logo.heightAnchor constraintEqualToConstant:96].active = YES;

	UILabel *title = [FGTheme label:28 weight:UIFontWeightBold color:[FGTheme text]];
	title.text = L(@"Free Grind Retro");
	title.textAlignment = NSTextAlignmentCenter;
	UILabel *sub = [FGTheme label:14 weight:UIFontWeightRegular color:[FGTheme muted]];
	sub.numberOfLines = 0;
	sub.text = L(@"Light, unofficial client for older iPhones, from iOS 12");
	sub.textAlignment = NSTextAlignmentCenter;

	self.email = [FGTheme field:L(@"Email")];
	self.email.keyboardType = UIKeyboardTypeEmailAddress;
	self.email.returnKeyType = UIReturnKeyNext;
	self.email.delegate = self;
	self.password = [FGTheme field:L(@"Password")];
	self.password.secureTextEntry = YES;
	self.password.returnKeyType = UIReturnKeyGo;
	self.password.delegate = self;

	UIButton *signIn = [FGTheme primaryButton:L(@"Sign in")];
	[signIn addTarget:self action:@selector(signInEmail) forControlEvents:UIControlEventTouchUpInside];
	UIButton *forgot = [UIButton buttonWithType:UIButtonTypeSystem];
	[forgot setTitle:L(@"Forgot password?") forState:UIControlStateNormal];
	[forgot addTarget:self action:@selector(forgotPassword) forControlEvents:UIControlEventTouchUpInside];
	UIButton *google = [FGTheme secondaryButton:L(@"Continue with Google")];
	[google addTarget:self action:@selector(signInGoogle) forControlEvents:UIControlEventTouchUpInside];
	UIButton *apple = [FGTheme secondaryButton:L(@"Continue with Apple")];
	[apple addTarget:self action:@selector(signInApple) forControlEvents:UIControlEventTouchUpInside];
	UIButton *facebook = [FGTheme secondaryButton:L(@"Continue with Facebook")];
	[facebook addTarget:self action:@selector(signInFacebook) forControlEvents:UIControlEventTouchUpInside];

	UIButton *transfer = [FGTheme secondaryButton:L(@"From another Free Grind Retro app")];
	transfer.titleLabel.adjustsFontSizeToFitWidth = YES;
	transfer.titleLabel.minimumScaleFactor = 0.7;
	[transfer addTarget:self action:@selector(signInTransfer) forControlEvents:UIControlEventTouchUpInside];

	UILabel *note = [FGTheme label:12 weight:UIFontWeightRegular color:[FGTheme muted]];
	note.numberOfLines = 0;
	note.textAlignment = NSTextAlignmentJustified;
	note.text = L(@"Not affiliated with Grindr. Using an unofficial client may break Grindr's Terms of Service. New accounts are created in the official app or on web.grindr.com.");

	self.spinner = [[UIActivityIndicatorView alloc] initWithActivityIndicatorStyle:UIActivityIndicatorViewStyleWhite];
	self.spinner.hidesWhenStopped = YES;

	self.stack = [[UIStackView alloc] initWithArrangedSubviews:@[logo, title, sub, self.email, self.password, signIn, forgot, google, apple, facebook, transfer, self.spinner, note]];
	self.stack.axis = UILayoutConstraintAxisVertical;
	self.stack.spacing = 14;
	self.stack.translatesAutoresizingMaskIntoConstraints = NO;
	[self.stack setCustomSpacing:28 afterView:sub];
	[self.stack setCustomSpacing:4 afterView:signIn];
	[self.stack setCustomSpacing:18 afterView:forgot];
	[scroll addSubview:self.stack];

	[NSLayoutConstraint activateConstraints:@[
		[scroll.topAnchor constraintEqualToAnchor:self.view.topAnchor],
		[scroll.bottomAnchor constraintEqualToAnchor:self.view.bottomAnchor],
		[scroll.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor],
		[scroll.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor],
		[self.stack.topAnchor constraintEqualToAnchor:scroll.topAnchor constant:60],
		[self.stack.bottomAnchor constraintEqualToAnchor:scroll.bottomAnchor constant:-30],
		[self.stack.leadingAnchor constraintEqualToAnchor:scroll.leadingAnchor constant:24],
		[self.stack.widthAnchor constraintEqualToAnchor:scroll.widthAnchor constant:-48],
	]];
	[[FGLocation shared] refresh:nil];
}

- (BOOL)textFieldShouldReturn:(UITextField *)textField {
	if (textField == self.email) [self.password becomeFirstResponder];
	else [self signInEmail];
	return YES;
}

- (void)busy:(BOOL)busy {
	self.view.userInteractionEnabled = !busy;
	busy ? [self.spinner startAnimating] : [self.spinner stopAnimating];
}

- (void)handle:(NSDictionary *)result {
	[self busy:NO];
	if (!FGFlag(result[@"ok"])) {
		[FGUtil alert:self title:L(@"Sign-in failed") message:[FGUtil str:result[@"error"]]];
		return;
	}
	[FGPhrases sync];   // any sign-in (e-mail, Google, Apple, Facebook, QR): the account's phrases joined with mine
	// The account may be signed in but restricted (age check to do in the official app, a ban…):
	// say so plainly, then go in anyway. The restriction is Grindr's, lifted only in the official app.
	NSDictionary *rest = [result[@"restriction"] isKindOfClass:[NSDictionary class]] ? result[@"restriction"] : nil;
	void (^enter)(void) = ^{ [(FGAppDelegate *)[UIApplication sharedApplication].delegate showMain]; };
	if (!rest) { enter(); return; }
	NSString *kind = [FGUtil str:rest[@"kind"]], *msg;
	if ([kind isEqualToString:@"age"]) msg = L(@"Grindr needs this account's age verified. Open the official Grindr app once to complete it, then come back. Free Grind Retro can't do age verification.");
	else if ([kind isEqualToString:@"ban"]) { double until = FGDbl(rest[@"until"]); msg = until > 0 ? [NSString stringWithFormat:L(@"Grindr has suspended this account until %@."), [NSDateFormatter localizedStringFromDate:[NSDate dateWithTimeIntervalSince1970:until / 1000] dateStyle:NSDateFormatterMediumStyle timeStyle:NSDateFormatterShortStyle]] : L(@"Grindr has suspended this account."); }
	else if ([kind isEqualToString:@"fraud"]) msg = L(@"Grindr's anti-fraud check rejected this account. This is Grindr's decision; the official app may say more.");
	else msg = L(@"Grindr reports a restriction on this account. The official app may say more.");
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Account restricted") message:msg preferredStyle:UIAlertControllerStyleAlert];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Continue") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { enter(); }]];
	[self presentViewController:a animated:YES completion:nil];
}

- (void)signInEmail {
	[self.view endEditing:YES];
	if (!self.email.text.length || !self.password.text.length) return;
	[self busy:YES];
	[[FGCore shared] signInEmail:self.email.text password:self.password.text completion:^(NSDictionary *result) {
		[self handle:result];
	}];
}

- (void)forgotPassword {
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Forgot password?") message:L(@"Grindr sends you an email with a link to choose a new one.") preferredStyle:UIAlertControllerStyleAlert];
	[a addTextFieldWithConfigurationHandler:^(UITextField *t) { t.placeholder = L(@"Email"); t.text = self.email.text; t.keyboardType = UIKeyboardTypeEmailAddress; t.autocapitalizationType = UITextAutocapitalizationTypeNone; }];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Send") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
		NSString *email = [a.textFields.firstObject.text stringByTrimmingCharactersInSet:[NSCharacterSet whitespaceCharacterSet]];
		if (!email.length) return;
		[FGAPI forgotPassword:email completion:^(id json, NSInteger status, NSError *e) {
			[FGUtil alert:self title:e ? L(@"Failed") : L(@"Check your emails") message:e ? e.localizedDescription : email];
		}];
	}]];
	[self presentViewController:a animated:YES completion:nil];
}

- (void)signInTransfer {
	FGScanViewController *scan = [FGScanViewController new];
	scan.onResult = ^(NSDictionary *result) { [self handle:result]; };
	[self presentViewController:[[UINavigationController alloc] initWithRootViewController:scan] animated:YES completion:nil];
}

// iOS 12 to 13.3: iOS's own window first, the built-in page if it fails.
- (void)signInSystem:(NSString *)provider {
	[[FGSystemSignIn shared] signIn:provider completion:^(NSArray<NSString *> *tokens, NSString *error) {
		if (!tokens.count) {
			if (error.length) [FGJournal record:@"signin" payload:@{@"provider": provider, @"error": error}];
			UIAlertController *a = [UIAlertController alertControllerWithTitle:error.length ? L(@"Sign-in failed") : L(@"Sign-in cancelled") message:error preferredStyle:UIAlertControllerStyleAlert];
			[a addAction:[UIAlertAction actionWithTitle:L(@"Try the other window") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { [self signInPage:provider]; }]];
			[a addAction:[UIAlertAction actionWithTitle:L(@"Close") style:UIAlertActionStyleCancel handler:nil]];
			[self presentViewController:a animated:YES completion:nil];
			return;
		}
		[self busy:YES];
		[self provider:provider tokens:tokens];
	}];
}

- (void)provider:(NSString *)provider tokens:(NSArray<NSString *> *)tokens {
	[[FGCore shared] signInProvider:provider token:tokens.firstObject completion:^(NSDictionary *result) {
		if (!FGFlag(result[@"ok"]) && tokens.count > 1) { [self provider:provider tokens:[tokens subarrayWithRange:NSMakeRange(1, tokens.count - 1)]]; return; }
		if (!FGFlag(result[@"ok"])) [FGJournal record:@"signin" payload:@{@"provider": provider, @"refused": [FGUtil str:result[@"error"]]}];
		[self handle:result];
	}];
}

- (void)signInWith:(NSString *)provider {
	if (@available(iOS 13.4, *)) { [self signInPage:provider]; return; }
	if ([provider isEqualToString:@"google"]) { [self signInSystem:provider]; return; }
	if ([provider isEqualToString:@"apple"]) {
		if (@available(iOS 13.0, *)) { [self signInPage:provider]; return; }
		UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Apple and iOS 12")
			message:L(@"Signing in with your fingerprint comes with iOS 13: iOS 12 does not have it, and Apple's web page no longer works there. Use another device where Free Grind Retro is signed in.") preferredStyle:UIAlertControllerStyleAlert];
		[a addAction:[UIAlertAction actionWithTitle:L(@"From another Free Grind Retro app") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { [self signInTransfer]; }]];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Try Apple's page") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { [self signInPage:provider]; }]];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
		[self presentViewController:a animated:YES completion:nil];
		return;
	}
	[self signInPage:provider];   // Facebook: its cookie notice can be handled there
}

- (void)signInPage:(NSString *)provider {
	FGWebAuthViewController *web = [[FGWebAuthViewController alloc] initWithProvider:provider completion:^(NSString *token, NSString *error) {
		[self dismissViewControllerAnimated:YES completion:nil];
		if (!token) {
			if (error.length) [FGUtil alert:self title:L(@"Sign-in failed") message:error];
			return;
		}
		[self busy:YES];
		[[FGCore shared] signInProvider:provider token:token completion:^(NSDictionary *result) { [self handle:result]; }];
	}];
	UINavigationController *nav = [[UINavigationController alloc] initWithRootViewController:web];
	[self presentViewController:nav animated:YES completion:nil];
}

- (void)signInGoogle { [self signInWith:@"google"]; }
- (void)signInApple { [self signInWith:@"apple"]; }
- (void)signInFacebook { [self signInWith:@"facebook"]; }

@end

#pragma mark - Web sign-in (same flows as Open Grind's iOS sign-in sheet)
// Apple: Grindr Web's "Sign in with Apple", code returned in the redirect
// fragment to web.grindr.com/apple-login.
// Google: Grindr Web's Google authorization with Open Grind's relay script
// (grindr-google-oauth-webextension), which hands the token to
// web.grindr.com/__open_grind_oauth__.

@interface FGWebAuthViewController () <WKNavigationDelegate, WKUIDelegate, WKScriptMessageHandler>
@property (nonatomic, copy) NSString *provider;
@property (nonatomic, copy) void (^completion)(NSString *, NSString *);
@property (nonatomic, copy) NSString *nonce;
@property (nonatomic, strong) WKWebView *web;
@property (nonatomic) BOOL done;
@property (nonatomic) double zoom;
@property (nonatomic, strong) NSURL *startURL;
@end

@implementation FGWebAuthViewController

- (instancetype)initWithProvider:(NSString *)provider completion:(void (^)(NSString *, NSString *))completion {
	if ((self = [super init])) {
		_provider = provider;
		_completion = [completion copy];
		_nonce = [[FGUtil uuid] stringByReplacingOccurrencesOfString:@"-" withString:@""];
	}
	return self;
}

- (NSString *)iphoneSafariUA {
	NSOperatingSystemVersion v = [NSProcessInfo processInfo].operatingSystemVersion;
	NSString *os = [NSString stringWithFormat:@"%ld_%ld", (long)v.majorVersion, (long)v.minorVersion];
	return [NSString stringWithFormat:@"Mozilla/5.0 (iPhone; CPU iPhone OS %@ like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/%ld.%ld Mobile/15E148 Safari/604.1",
		os, (long)v.majorVersion, (long)v.minorVersion];
}

// The browser the page is told about. By default this iPhone's own Safari; the
// person can pick a more recent one in the Facebook bar, to try.
+ (NSArray<NSArray<NSString *> *> *)browsers {
	NSString *safari = @"Mozilla/5.0 (iPhone; CPU iPhone OS %@ like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/%@ Mobile/15E148 Safari/604.1";
	return @[
		@[@"Safari 15.8 (iOS 15)", [NSString stringWithFormat:safari, @"15_8", @"15.6"]],
		@[@"Safari 16.7 (iOS 16)", [NSString stringWithFormat:safari, @"16_7", @"16.6"]],
		@[@"Safari 17.6 (iOS 17)", [NSString stringWithFormat:safari, @"17_6", @"17.6"]],
		@[@"Safari 18.6 (iOS 18)", [NSString stringWithFormat:safari, @"18_6", @"18.6"]],
		@[@"Chrome 131 (iOS 17)", @"Mozilla/5.0 (iPhone; CPU iPhone OS 17_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) CriOS/131.0.6778.73 Mobile/15E148 Safari/604.1"],
		@[@"Firefox 133 (iOS 17)", @"Mozilla/5.0 (iPhone; CPU iPhone OS 17_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) FxiOS/133.0 Mobile/15E148 Safari/605.1.15"]];
}

- (NSString *)userAgent {
	NSString *chosen = [[NSUserDefaults standardUserDefaults] stringForKey:@"fg.web.browser"];
	for (NSArray *b in [FGWebAuthViewController browsers]) if ([b[0] isEqualToString:chosen]) return b[1];
	return [self iphoneSafariUA];
}

- (void)pickBrowser {
	NSString *chosen = [[NSUserDefaults standardUserDefaults] stringForKey:@"fg.web.browser"];
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Browser version")
		message:L(@"To try: the page is told this browser. Facebook may then ask for a security check.") preferredStyle:UIAlertControllerStyleActionSheet];
	NSMutableArray *names = [NSMutableArray arrayWithObject:L(@"This iPhone (default)")];
	for (NSArray *b in [FGWebAuthViewController browsers]) [names addObject:b[0]];
	for (NSUInteger i = 0; i < names.count; i++) {
		BOOL on = i == 0 ? !chosen.length : [names[i] isEqualToString:chosen];
		NSString *name = names[i];
		[a addAction:[UIAlertAction actionWithTitle:on ? [@"✓ " stringByAppendingString:name] : name style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			if (i == 0) [[NSUserDefaults standardUserDefaults] removeObjectForKey:@"fg.web.browser"];
			else [[NSUserDefaults standardUserDefaults] setObject:name forKey:@"fg.web.browser"];
			[FGJournal record:@"page" payload:@{@"provider": self.provider, @"browser": i == 0 ? @"default" : name}];
			self.web.customUserAgent = [self userAgent];
			[self.web loadRequest:[NSURLRequest requestWithURL:self.startURL]];
		}]];
	}
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	a.popoverPresentationController.sourceView = self.view;
	a.popoverPresentationController.sourceRect = CGRectMake(CGRectGetMidX(self.view.bounds), CGRectGetMaxY(self.view.bounds) - 40, 1, 1);
	[self presentViewController:a animated:YES completion:nil];
}

- (NSString *)resource:(NSString *)name ext:(NSString *)ext {
	NSString *path = [[NSBundle mainBundle] pathForResource:name ofType:ext];
	return path ? [NSString stringWithContentsOfFile:path encoding:NSUTF8StringEncoding error:nil] : nil;
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = [self.provider isEqualToString:@"apple"] ? L(@"Sign in with Apple")
		: [self.provider isEqualToString:@"facebook"] ? L(@"Sign in with Facebook") : L(@"Sign in with Google");
	self.view.backgroundColor = [UIColor whiteColor];
	self.navigationItem.leftBarButtonItem = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemCancel target:self action:@selector(cancel)];

	WKWebViewConfiguration *config = [WKWebViewConfiguration new];
	config.websiteDataStore = [WKWebsiteDataStore nonPersistentDataStore];
	NSURL *start = nil;

	if ([self.provider isEqualToString:@"apple"]) {
		NSURLComponents *c = [NSURLComponents componentsWithString:@"https://appleid.apple.com/auth/authorize"];
		c.queryItems = @[
			[NSURLQueryItem queryItemWithName:@"client_id" value:@"com.grindrguy.grindrx.signin"],
			[NSURLQueryItem queryItemWithName:@"redirect_uri" value:@"https://web.grindr.com/apple-login"],
			[NSURLQueryItem queryItemWithName:@"response_type" value:@"code"],
			[NSURLQueryItem queryItemWithName:@"response_mode" value:@"fragment"],
			[NSURLQueryItem queryItemWithName:@"state" value:self.nonce],
		];
		start = c.URL;
	} else if ([self.provider isEqualToString:@"facebook"]) {
		// Grindr Web's Facebook app, token returned in the fragment of web.grindr.com/.
		NSURLComponents *c = [NSURLComponents componentsWithString:@"https://www.facebook.com/v16.0/dialog/oauth"];
		c.queryItems = @[
			[NSURLQueryItem queryItemWithName:@"client_id" value:@"1273378622718674"],
			[NSURLQueryItem queryItemWithName:@"redirect_uri" value:@"https://web.grindr.com/"],
			[NSURLQueryItem queryItemWithName:@"response_type" value:@"token"],
			[NSURLQueryItem queryItemWithName:@"scope" value:@"public_profile,email"],
			// "popup" is laid out for a computer; "touch" for a phone.
			[NSURLQueryItem queryItemWithName:@"display" value:self.oldWebKit ? @"touch" : @"popup"],
			[NSURLQueryItem queryItemWithName:@"state" value:self.nonce],
		];
		start = c.URL;
	} else {
		NSString *settingsText = [self resource:@"google-authorize" ext:@"json"];
		NSString *relay = [self resource:@"google-relay" ext:@"js"];
		NSString *init = [self resource:@"oauth_init" ext:@"js"];
		NSDictionary *settings = settingsText ? [FGUtil parseJSON:settingsText] : nil;
		if (!settings || !relay || !init) {
			dispatch_async(dispatch_get_main_queue(), ^{ [self finish:nil error:@"Google sign-in files are missing from this build."]; });
			return;
		}
		NSInteger digits = MAX(1, FGInt(settings[@"requestIdDigits"]));
		uint32_t floorV = 1; for (NSInteger i = 1; i < digits; i++) floorV *= 10;
		uint32_t requestId = floorV + arc4random_uniform(9 * floorV);
		NSURLComponents *c = [NSURLComponents componentsWithString:settings[@"endpoint"]];
		NSMutableArray *items = [NSMutableArray array];
		[settings[@"params"] enumerateKeysAndObjectsUsingBlock:^(NSString *k, NSString *v, BOOL *stop) {
			[items addObject:[NSURLQueryItem queryItemWithName:k value:v]];
		}];
		[items addObject:[NSURLQueryItem queryItemWithName:@"redirect_uri"
			value:[NSString stringWithFormat:@"%@%u", settings[@"redirectUri"], requestId]]];
		c.queryItems = items;
		start = c.URL;
		NSString *script = [NSString stringWithFormat:@"%@\n(%@)(%@);", relay, init, [FGUtil jsonString:@{@"nonce": self.nonce}]];
		[config.userContentController addUserScript:[[WKUserScript alloc] initWithSource:script
			injectionTime:WKUserScriptInjectionTimeAtDocumentStart forMainFrameOnly:NO]];
	}

	if (self.oldWebKit) {
		// Before the page's own scripts, and before the Google one above.
		NSArray *others = config.userContentController.userScripts;
		[config.userContentController removeAllUserScripts];
		NSString *polyfill = [self resource:@"polyfill" ext:@"js"];
		if (polyfill) [config.userContentController addUserScript:[[WKUserScript alloc] initWithSource:polyfill injectionTime:WKUserScriptInjectionTimeAtDocumentStart forMainFrameOnly:NO]];
		for (WKUserScript *s in others) [config.userContentController addUserScript:s];
		[config.userContentController addScriptMessageHandler:self name:@"fgreport"];
		[config.userContentController addUserScript:[[WKUserScript alloc] initWithSource:[FGWebAuthViewController repairScript]
			injectionTime:WKUserScriptInjectionTimeAtDocumentEnd forMainFrameOnly:NO]];
		self.zoom = 1;
		self.navigationItem.rightBarButtonItems = @[
			[[UIBarButtonItem alloc] initWithTitle:@"A+" style:UIBarButtonItemStylePlain target:self action:@selector(zoomIn)],
			[[UIBarButtonItem alloc] initWithTitle:@"A−" style:UIBarButtonItemStylePlain target:self action:@selector(zoomOut)]];
	}
	self.web = [[WKWebView alloc] initWithFrame:self.view.bounds configuration:config];
	self.web.UIDelegate = self;
	self.web.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
	self.web.navigationDelegate = self;
	self.web.customUserAgent = [self userAgent];
	[self.view addSubview:self.web];
	self.startURL = start;
	if (self.oldWebKit && [self.provider isEqualToString:@"facebook"]) [self addCookieBar];
	[self.web loadRequest:[NSURLRequest requestWithURL:start]];
}

// WebKit before iOS 13.4: the sign-in pages rely on CSS it does not have, so
// a dialog taller than the screen is cut and its buttons cannot be reached.
- (BOOL)oldWebKit {
	if (@available(iOS 13.4, *)) return NO;
	return YES;
}

// Lets a cut page scroll: undoes "overflow: hidden" on the page, and gives
// tall fixed panels (cookie notice) their own scrolling. Runs again while the
// page builds itself, only on what is really too tall.
+ (NSString *)repairScript {
	return @"(function () {\n"
		"  if (window.__fgRepair) return; window.__fgRepair = true;\n"
		"  function free(e) { e.style.setProperty('overflow-y', 'auto', 'important'); e.style.setProperty('-webkit-overflow-scrolling', 'touch', 'important'); }\n"
		"  function repair() {\n"
		"    var h = window.innerHeight, root = document.documentElement, body = document.body;\n"
		"    if (!body || h < 100) return;\n"
		"    [root, body].forEach(function (e) {\n"
		"      var c = getComputedStyle(e);\n"
		"      if (c.overflowY === 'hidden' || c.position === 'fixed') { free(e); e.style.setProperty('position', 'static', 'important'); e.style.setProperty('height', 'auto', 'important'); }\n"
		"    });\n"
		"    var all = body.getElementsByTagName('*');\n"
		"    for (var i = 0; i < all.length && i < 4000; i++) {\n"
		"      var e = all[i];\n"
		"      if (e.scrollHeight <= e.clientHeight + 4 && e.offsetHeight <= h) continue;\n"
		"      var c = getComputedStyle(e);\n"
		"      if (c.position === 'fixed') {\n"
		"        if (e.offsetHeight > h) { e.style.setProperty('top', '0', 'important'); e.style.setProperty('bottom', 'auto', 'important'); e.style.setProperty('transform', 'none', 'important'); }\n"
		"        e.style.setProperty('max-height', h + 'px', 'important'); free(e);\n"
		"      } else if (c.overflowY === 'hidden' && e.clientHeight > h * 0.4 && e.scrollHeight > e.clientHeight + 20) free(e);\n"
		"    }\n"
		"  }\n"
		"  var pending = false;\n"
		"  function later() { if (pending) return; pending = true; setTimeout(function () { pending = false; try { repair(); } catch (x) {} }, 400); }\n"
		"  later();\n"
		"  new MutationObserver(later).observe(document.documentElement, { childList: true, subtree: true });\n"
		"  window.addEventListener('resize', later);\n"
		"})();";
}

// Smaller or larger page, for what is still cut.
- (void)zoomOut { [self setPageZoom:MAX(0.5, self.zoom - 0.15)]; }
- (void)zoomIn { [self setPageZoom:MIN(1.3, self.zoom + 0.15)]; }

- (void)setPageZoom:(double)zoom {
	self.zoom = zoom;
	NSString *js = [NSString stringWithFormat:@"(function () { var m = document.querySelector('meta[name=viewport]');"
		"if (!m) { m = document.createElement('meta'); m.name = 'viewport'; document.head.appendChild(m); }"
		"m.content = 'width=%.0f, initial-scale=%.3f, minimum-scale=0.3, maximum-scale=3, user-scalable=yes'; })();",
		self.web.bounds.size.width / zoom, zoom];
	[self.web evaluateJavaScript:js completionHandler:nil];
}

- (void)webView:(WKWebView *)webView didFinishNavigation:(WKNavigation *)navigation {
	if (self.oldWebKit && fabs(self.zoom - 1) > 0.01) [self setPageZoom:self.zoom];   // kept from page to page
}

// Links that ask for a new window open here.
- (WKWebView *)webView:(WKWebView *)webView createWebViewWithConfiguration:(WKWebViewConfiguration *)configuration
	forNavigationAction:(WKNavigationAction *)action windowFeatures:(WKWindowFeatures *)features {
	if (!action.targetFrame && action.request.URL) [webView loadRequest:action.request];
	return nil;
}

#pragma mark Cookie notice (Facebook on iOS 12)
// The notice covers the page and its own buttons cannot be reached: the same
// choices, in a bar of the app. Nothing is chosen for the person.

// White on black, two rows: four labels do not fit side by side on a 5s.
- (void)addCookieBar {
	UIView *bar = [UIView new];
	bar.translatesAutoresizingMaskIntoConstraints = NO;
	bar.backgroundColor = [UIColor blackColor];
	UIButton *(^button)(NSString *, SEL) = ^(NSString *title, SEL action) {
		UIButton *b = [UIButton buttonWithType:UIButtonTypeCustom];
		[b setTitle:title forState:UIControlStateNormal];
		[b setTitleColor:[UIColor whiteColor] forState:UIControlStateNormal];
		[b setTitleColor:[UIColor colorWithWhite:0.6 alpha:1] forState:UIControlStateHighlighted];
		b.titleLabel.font = [UIFont systemFontOfSize:16 weight:UIFontWeightSemibold];
		b.titleLabel.adjustsFontSizeToFitWidth = YES;
		b.titleLabel.minimumScaleFactor = 0.7;
		b.contentEdgeInsets = UIEdgeInsetsMake(0, 6, 0, 6);
		b.backgroundColor = [UIColor colorWithWhite:0.2 alpha:1];
		b.layer.cornerRadius = 8;
		[b addTarget:self action:action forControlEvents:UIControlEventTouchUpInside];
		return b;
	};
	UIStackView *(^row)(NSArray *) = ^(NSArray *buttons) {
		UIStackView *r = [[UIStackView alloc] initWithArrangedSubviews:buttons];
		r.distribution = UIStackViewDistributionFillEqually;
		r.spacing = 8;
		return r;
	};
	UIStackView *rows = [[UIStackView alloc] initWithArrangedSubviews:@[
		row(@[button(L(@"Refuse cookies"), @selector(refuseCookies)), button(L(@"Accept"), @selector(acceptCookies))]),
		row(@[button(L(@"Hide the notice"), @selector(hideNotice)), button(L(@"Browser version"), @selector(pickBrowser))])]];
	rows.translatesAutoresizingMaskIntoConstraints = NO;
	rows.axis = UILayoutConstraintAxisVertical;
	rows.distribution = UIStackViewDistributionFillEqually;
	rows.spacing = 8;
	[self.view addSubview:bar];
	[bar addSubview:rows];
	UILayoutGuide *safe = self.view.safeAreaLayoutGuide;
	[NSLayoutConstraint activateConstraints:@[[bar.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor], [bar.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor],
		[bar.bottomAnchor constraintEqualToAnchor:self.view.bottomAnchor], [bar.topAnchor constraintEqualToAnchor:rows.topAnchor constant:-8],
		[rows.leadingAnchor constraintEqualToAnchor:safe.leadingAnchor constant:8], [rows.trailingAnchor constraintEqualToAnchor:safe.trailingAnchor constant:-8],
		[rows.bottomAnchor constraintEqualToAnchor:safe.bottomAnchor constant:-8], [rows.heightAnchor constraintEqualToConstant:88]]];
	// The page stops above the bar: nothing of it is hidden behind.
	self.web.autoresizingMask = UIViewAutoresizingNone;
	self.web.translatesAutoresizingMaskIntoConstraints = NO;
	[NSLayoutConstraint activateConstraints:@[[self.web.topAnchor constraintEqualToAnchor:safe.topAnchor], [self.web.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor],
		[self.web.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor], [self.web.bottomAnchor constraintEqualToAnchor:bar.topAnchor]]];
}

- (void)cookies:(NSString *)choice {
	NSString *js = [self resource:@"cookies" ext:@"js"];
	if (!js) return;
	[self.web evaluateJavaScript:[NSString stringWithFormat:@"(%@)(\"%@\")", js, choice] completionHandler:^(id result, NSError *error) {
		[FGJournal record:@"page" payload:@{@"provider": self.provider, @"cookies": choice, @"result": [FGUtil str:result], @"error": error.localizedDescription ?: @""}];
		if (![[FGUtil str:result] length]) [FGUtil alert:self title:L(@"No notice found on this page") message:nil];
	}];
}

- (void)refuseCookies { [self cookies:@"refuse"]; }
- (void)acceptCookies { [self cookies:@"accept"]; }
- (void)hideNotice { [self cookies:@"hide"]; }


- (void)userContentController:(WKUserContentController *)controller didReceiveScriptMessage:(WKScriptMessage *)message {
	if ([message.body isKindOfClass:[NSString class]]) [FGJournal record:@"page" payload:@{@"provider": self.provider, @"says": message.body}];
}

- (void)cancel { [self finish:nil error:nil]; }

- (void)finish:(NSString *)token error:(NSString *)error {
	if (self.done) return;
	self.done = YES;
	[NSObject cancelPreviousPerformRequestsWithTarget:self];
	[self.web.configuration.userContentController removeScriptMessageHandlerForName:@"fgreport"];   // it holds this screen
	[self.web stopLoading];
	self.completion(token, error);
}

- (NSDictionary *)pairs:(NSString *)query {
	NSMutableDictionary *d = [NSMutableDictionary dictionary];
	for (NSString *part in [query componentsSeparatedByString:@"&"]) {
		NSArray *kv = [part componentsSeparatedByString:@"="];
		if (kv.count != 2) continue;
		NSString *v = [[kv[1] stringByReplacingOccurrencesOfString:@"+" withString:@" "] stringByRemovingPercentEncoding];
		d[kv[0]] = v ?: kv[1];
	}
	return d;
}

- (void)webView:(WKWebView *)webView decidePolicyForNavigationAction:(WKNavigationAction *)action
	decisionHandler:(void (^)(WKNavigationActionPolicy))decisionHandler {
	NSURL *url = action.request.URL;
	if ([url.host isEqualToString:@"web.grindr.com"] && [url.path isEqualToString:@"/apple-login"]) {
		NSDictionary *f = [self pairs:url.fragment ?: @""];
		decisionHandler(WKNavigationActionPolicyCancel);
		if ([f[@"error"] isEqualToString:@"user_cancelled_authorize"]) [self finish:nil error:nil];
		else if (f[@"code"] && [f[@"state"] isEqualToString:self.nonce]) [self finish:f[@"code"] error:nil];
		else [self finish:nil error:@"Apple refused the sign-in."];
		return;
	}
	if ([url.host isEqualToString:@"web.grindr.com"] && [url.path isEqualToString:@"/__open_grind_oauth__"]) {
		NSDictionary *q = [self pairs:url.query ?: @""];
		decisionHandler(WKNavigationActionPolicyCancel);
		if (![q[@"nonce"] isEqualToString:self.nonce]) [self finish:nil error:@"Sign-in could not be verified."];
		else if (q[@"token"]) [self finish:q[@"token"] error:nil];
		else [self finish:nil error:q[@"error"] ?: @"Google refused the sign-in."];
		return;
	}
	if ([self.provider isEqualToString:@"facebook"] && [url.host isEqualToString:@"web.grindr.com"] &&
		(url.path.length == 0 || [url.path isEqualToString:@"/"])) {
		NSDictionary *f = [self pairs:url.fragment ?: @""];
		NSDictionary *q = [self pairs:url.query ?: @""];
		decisionHandler(WKNavigationActionPolicyCancel);
		if (q[@"error"]) {
			[self finish:nil error:[q[@"error"] isEqualToString:@"access_denied"] ? nil : (q[@"error_description"] ?: @"Facebook refused the sign-in.")];
		} else if (f[@"access_token"] && [f[@"state"] isEqualToString:self.nonce]) {
			[self finish:f[@"access_token"] error:nil];
		} else {
			[self finish:nil error:@"Sign-in could not be verified."];
		}
		return;
	}
	NSString *scheme = url.scheme.lowercaseString;
	decisionHandler(([scheme isEqualToString:@"https"] || [scheme isEqualToString:@"about"]) ? WKNavigationActionPolicyAllow : WKNavigationActionPolicyCancel);
}

@end
