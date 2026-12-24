// Interface check only: invented answers from the bundle, and a tour of the screens.
#import "FG.h"
#import "fgcore.h"
static NSArray *rules(void) {
	static NSArray *r; static dispatch_once_t once;
	dispatch_once(&once, ^{ r = [NSJSONSerialization JSONObjectWithData:[NSData dataWithContentsOfFile:[[NSBundle mainBundle] pathForResource:@"mock" ofType:@"json"]] options:0 error:nil]; });
	return r;
}
static char *fgdup(NSString *s) { return strdup(s.UTF8String); }
int32_t fg_init(const char *d) { return 1; }
char *fg_sign_in_email(const char *a, const char *b, const char *c) { return fgdup(@"{\"ok\":true}"); }
char *fg_sign_in_third_party(const char *a, const char *b, const char *c) { return fgdup(@"{\"ok\":true}"); }
void fg_sign_out(void) {}
char *fg_refresh_at_geohash(const char *g) { return fgdup(@"{\"ok\":true}"); }
char *fg_export_session(void) { return fgdup(@"{\"ok\":true,\"session\":{\"mock\":1}}"); }
char *fg_import_session(const char *s) { return fgdup(@"{\"ok\":true}"); }
char *fg_profile_id(void) { return fgdup(@"999"); }
char *fg_request(const char *m, const char *p, const char *b) {
	NSString *method = @(m), *path = @(p);
	for (NSArray *r in rules()) {
		if ([method rangeOfString:[NSString stringWithFormat:@"^%@$", r[0]] options:NSRegularExpressionSearch].location == NSNotFound) continue;
		if ([path rangeOfString:r[1] options:NSRegularExpressionSearch].location == NSNotFound) continue;
		NSString *body = [[NSString alloc] initWithData:[NSJSONSerialization dataWithJSONObject:r[3] options:0 error:nil] encoding:NSUTF8StringEncoding];
		return fgdup([[NSString alloc] initWithData:[NSJSONSerialization dataWithJSONObject:@{@"ok": @YES, @"status": r[2], @"body": body} options:0 error:nil] encoding:NSUTF8StringEncoding]);
	}
	return fgdup(@"{\"ok\":false}");
}
char *fg_request_public(const char *m, const char *p, const char *b) { return fg_request(m, p, b); }
char *fg_upload(const char *m, const char *p, const char *c, const uint8_t *d, size_t l, int32_t s) { return fgdup(@"{\"ok\":true,\"status\":200,\"body\":\"{}\"}"); }
uint8_t *fg_fetch_media(const char *url, int32_t v, size_t *len) {
	NSString *u = @(url); NSRange r = [u rangeOfString:@"a{38}[0-9]{2}" options:NSRegularExpressionSearch];
	if (r.location == NSNotFound) { *len = 0; return NULL; }
	NSString *n = [[u substringWithRange:r] substringFromIndex:38];
	NSData *d = [NSData dataWithContentsOfFile:[[NSBundle mainBundle] pathForResource:[@"p" stringByAppendingString:n] ofType:@"jpg"]];
	if (!d) { *len = 0; return NULL; }
	uint8_t *o = malloc(d.length); memcpy(o, d.bytes, d.length); *len = d.length; return o;
}
void fg_free_bytes(uint8_t *p, size_t l) { free(p); }
void fg_free(char *p) { free(p); }
void fg_ws_start(FgEventCallback cb, void *ctx) { cb("fg.ws_state", "{\"connected\":true}", ctx); }
int32_t fg_ws_send(const char *a, const char *b, const char *c) { return 1; }
void fg_set_active(int32_t a) {}
char *fg_version(void) { return fgdup(@"{\"core\":\"mock\",\"grindr\":\"mock\"}"); }

@interface Tour : NSObject @end
@implementation Tour
static UIScrollView *scrollIn(UIView *v) {
	if ([v isKindOfClass:[UIScrollView class]] && ![v isKindOfClass:[UITextView class]] && v.bounds.size.height > 300) return (UIScrollView *)v;
	for (UIView *s in v.subviews) { UIScrollView *f = scrollIn(s); if (f) return f; }
	return nil;
}
+ (void)load {
	NSString *name = NSProcessInfo.processInfo.environment[@"FG_SCREEN"];
	if (!name) return;
	[NSUserDefaults.standardUserDefaults registerDefaults:@{}];
	[NSUserDefaults.standardUserDefaults setBool:YES forKey:@"fg.loc.manual"];
	[NSUserDefaults.standardUserDefaults setObject:@"u09tvw0f6szy" forKey:@"fg.loc.manualHash"];
	[NSUserDefaults.standardUserDefaults setObject:@"Paris" forKey:@"fg.loc.manualName"];
	[[NSNotificationCenter defaultCenter] addObserverForName:UIApplicationDidFinishLaunchingNotification object:nil queue:nil usingBlock:^(NSNotification *n) {
		dispatch_after(dispatch_time(DISPATCH_TIME_NOW, NSEC_PER_SEC * 8 / 10), dispatch_get_main_queue(), ^{ [self open:name]; });
	}];
}
+ (UIViewController *)make:(NSString *)s {
	UITableViewStyle g = UITableViewStyleGrouped;
	if ([s isEqual:@"profile"]) return [[FGProfileViewController alloc] initWithProfileId:@"1001"];
	if ([s isEqual:@"profile4"]) return [[FGProfileViewController alloc] initWithProfileId:@"1004"];
	if ([s isEqual:@"myprofile"]) return [[FGProfileViewController alloc] initWithProfileId:@"999"];
	if ([s isEqual:@"note"]) return [[FGNoteViewController alloc] initWithProfileId:@"1001" name:@"Léo"];
	if ([s isEqual:@"chat"]) return [[FGChatViewController alloc] initWithConversationId:@"999:1001" profileId:@"1001" name:@"Léo"];
	if ([s isEqual:@"received"]) return [[FGReceivedPhotosViewController alloc] initWithConversationId:@"999:1001" profileId:@"1001" name:@"Léo"];
	if ([s isEqual:@"filters"]) return [[FGFiltersViewController alloc] initWithStyle:g];
	if ([s isEqual:@"inboxfilters"]) { FGFiltersViewController *f = [[FGFiltersViewController alloc] initWithStyle:g]; f.inbox = YES; return f; }
	if ([s isEqual:@"edit"]) return [[FGEditProfileViewController alloc] initWithStyle:g];
	if ([s hasPrefix:@"menu-"]) return [[FGMeViewController alloc] initWithMenu:[s substringFromIndex:5]];
	if ([s isEqual:@"theme"]) return [[FGDisplaySettingsViewController alloc] initWithStyle:g];
	if ([s isEqual:@"location"]) return [FGLocationViewController new];
	if ([s isEqual:@"composer"]) return [[FGRightNowComposer alloc] initWithStyle:g];
	if ([s isEqual:@"myphotos"]) return [[FGMyPhotosViewController alloc] initWithCollectionViewLayout:[UICollectionViewFlowLayout new]];
	if ([s isEqual:@"private"]) return [[FGPrivatePhotosViewController alloc] initWithCollectionViewLayout:[UICollectionViewFlowLayout new]];
	if ([s isEqual:@"myalbums"]) return [[FGAlbumsViewController alloc] initWithStyle:g];
	if ([s isEqual:@"album"]) { FGAlbumViewController *a = [[FGAlbumViewController alloc] initWithAlbumId:@"501" title:@"Léo" mine:NO]; a.ownerId = @"1001"; a.ownerName = @"Léo"; return a; }
	if ([s isEqual:@"blocked"]) return [[FGBlockedViewController alloc] initWithStyle:g];
	if ([s isEqual:@"hidden"]) return [[FGHiddenViewController alloc] initWithStyle:g];
	if ([s isEqual:@"phrases"]) return [[FGPhrasesViewController alloc] initWithStyle:g];
	if ([s isEqual:@"report"]) { FGReportViewController *r = [[FGReportViewController alloc] initWithStyle:g]; r.profileId = @"1001"; r.name = @"Léo"; return r; }
	if ([s isEqual:@"terminal"]) return [FGTerminalViewController new];
	if ([s isEqual:@"journal"]) return [[FGJournalViewController alloc] initWithStyle:g];
	if ([s isEqual:@"trips"]) return [[FGTripsViewController alloc] initWithStyle:g];
	if ([s isEqual:@"trip"]) return [[NSClassFromString(@"FGTripViewController") alloc] initWithStyle:g];
	if ([s isEqual:@"sound"]) return [[FGSoundPickerViewController alloc] initWithRole:@"received"];
	if ([s isEqual:@"icons"]) return [[FGAppIconViewController alloc] initWithCollectionViewLayout:[UICollectionViewFlowLayout new]];
	if ([s isEqual:@"password"]) return [[FGCredentialsViewController alloc] initForEmail:NO];
	if ([s isEqual:@"color"]) return [[FGColorPickerViewController alloc] initWithTitle:L(@"Main colour") color:[FGTheme accent] done:^(UIColor *c) {}];
	if ([s isEqual:@"transfer"]) return [FGTransferViewController new];
	if ([s isEqual:@"signin"]) return [FGSignInViewController new];
	return nil;
}
+ (void)open:(NSString *)full {
	NSArray *parts = [full componentsSeparatedByString:@"@"]; NSString *s = parts[0], *where = parts.count > 1 ? parts[1] : nil;
	UITabBarController *tabs = (UITabBarController *)UIApplication.sharedApplication.delegate.window.rootViewController;
	NSArray *names = @[@"explorer", @"rightnow", @"interest", @"chats", @"me"];
	NSUInteger t = [names indexOfObject:s]; double wait = 0.1;
	if (t != NSNotFound) tabs.selectedIndex = t;
	else { UIViewController *vc = [self make:s]; tabs.selectedIndex = [s isEqual:@"chat"] ? 3 : 4; [(UINavigationController *)tabs.selectedViewController pushViewController:vc animated:NO]; }
	dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (int64_t)(NSEC_PER_SEC * (1.5 + wait))), dispatch_get_main_queue(), ^{
		UIViewController *top = [(UINavigationController *)tabs.selectedViewController topViewController];
		if ([where isEqual:@"second"]) {   // the second pill of the bar
			NSMutableArray *q = [NSMutableArray arrayWithObject:tabs.view];
			while (q.count) { UIView *v = q[0]; [q removeObjectAtIndex:0]; if ([v isKindOfClass:[FGPills class]]) { [(FGPills *)v setSelectedSegmentIndex:1]; [(UIControl *)v sendActionsForControlEvents:UIControlEventValueChanged]; break; } [q addObjectsFromArray:v.subviews]; }
		} else if ([where isEqual:@"select"]) {
			UIBarButtonItem *b = top.navigationItem.rightBarButtonItems.lastObject; if (b.action) [UIApplication.sharedApplication sendAction:b.action to:b.target from:b forEvent:nil];
		} else if (where) {
			UIScrollView *sc = scrollIn(top.view); double p = [where doubleValue] / 100;
			CGFloat max = MAX(0, sc.contentSize.height + sc.adjustedContentInset.bottom - sc.bounds.size.height);
			[sc setContentOffset:CGPointMake(0, max * p) animated:NO];
			[sc layoutIfNeeded]; max = MAX(0, sc.contentSize.height + sc.adjustedContentInset.bottom - sc.bounds.size.height); [sc setContentOffset:CGPointMake(0, max * p) animated:NO];
		}
		dispatch_after(dispatch_time(DISPATCH_TIME_NOW, NSEC_PER_SEC), dispatch_get_main_queue(), ^{ [@"1" writeToFile:@"/tmp/fg-ready" atomically:YES encoding:NSUTF8StringEncoding error:nil]; });
	});
}
@end

// No system question over the pictures.
#import <objc/runtime.h>
#import <UserNotifications/UserNotifications.h>
@interface UNUserNotificationCenter (FGQuiet) @end
@implementation UNUserNotificationCenter (FGQuiet)
- (void)fgq_request:(UNAuthorizationOptions)o completionHandler:(void (^)(BOOL, NSError *))done { if (done) done(NO, nil); }
+ (void)load { method_exchangeImplementations(class_getInstanceMethod(self, @selector(requestAuthorizationWithOptions:completionHandler:)), class_getInstanceMethod(self, @selector(fgq_request:completionHandler:))); }
@end
