#import "FG.h"
#import <AVKit/AVKit.h>
#import <Photos/Photos.h>

static UITableViewCell *FGCell(UITableViewCellStyle style) {
	UITableViewCell *cell = [[UITableViewCell alloc] initWithStyle:style reuseIdentifier:nil];
	cell.backgroundColor = [FGTheme surface];
	cell.textLabel.textColor = [FGTheme text];
	cell.detailTextLabel.textColor = [FGTheme muted];
	UIView *sel = [UIView new];
	sel.backgroundColor = [FGTheme surface2];
	cell.selectedBackgroundView = sel;
	return cell;
}

static UIImage *FGScaled(UIImage *image, CGFloat max) {
	CGFloat s = MIN(1, max / MAX(image.size.width, image.size.height));
	CGSize size = CGSizeMake(round(image.size.width * s), round(image.size.height * s));
	UIGraphicsBeginImageContextWithOptions(size, YES, 1);
	[image drawInRect:CGRectMake(0, 0, size.width, size.height)];
	UIImage *out = UIGraphicsGetImageFromCurrentImageContext();
	UIGraphicsEndImageContext();
	return out ?: image;
}

#pragma mark - Me

@interface FGMeViewController ()
@property (nonatomic, strong) NSDictionary *me;
@property (nonatomic, copy, nullable) NSString *menu;
@property (nonatomic, strong, nullable) NSMutableDictionary *grindrSettings;   // /v3/me/prefs/settings, in Privacy
@property (nonatomic, strong, nullable) NSMutableDictionary *myProfile;         // showDistance, in Privacy
@end

@implementation FGMeViewController

- (instancetype)init { return [self initWithMenu:nil]; }

- (instancetype)initWithMenu:(NSString *)menu {
	if ((self = [super initWithStyle:UITableViewStyleGrouped])) {
		_menu = [menu copy];
		self.title = menu ? L((@{@"account": @"Account", @"notifications": @"Notifications and sounds", @"display": @"App", @"privacy": @"Privacy"}[menu])) : nil;
	}
	return self;
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.tableView.backgroundColor = [FGTheme background];
	if ([self.menu isEqualToString:@"privacy"]) [self loadPrivacy];
}

- (void)viewWillAppear:(BOOL)animated {
	[super viewWillAppear:animated];
	if (self.menu) { [self.tableView reloadData]; return; }
	[FGAPI myProfile:^(id json, NSInteger s, NSError *e) {
		NSDictionary *p = FGDicts([FGUtil value:json path:@"profiles"]).firstObject;
		if ([p isKindOfClass:[NSDictionary class]]) self.me = p;
		[self.tableView reloadData];
	}];
}

// Three blocks: my profile, the settings (three submenus), then the QR code,
// updates and about on their own. "Edit profile" is on my profile. Signing out and deleting the account are in Account. Home and travel are in Edit profile › Travel.
- (NSArray *)sections {
	if ([self.menu isEqualToString:@"account"]) return @[@[@"Account type", @"Email"], @[@"Change password", @"Change email"], @[@"Sign out", @"Delete my account"]];
	if ([self.menu isEqualToString:@"privacy"]) {
		// Grouped by subject; a Grindr setting shows once Grindr gave it.
		NSMutableArray *groups = [NSMutableArray arrayWithObject:@[@"App lock"]];
		for (NSString *g in @[@"Location", @"Profile and views", @"Messages", @"Content"]) {
			NSMutableArray *rows = [NSMutableArray array];
			for (NSArray *r in self.privacyRows) if ([r[3] isEqualToString:g] && [self privacyValue:r] != nil) [rows addObject:r[1]];
			if (rows.count) [groups addObject:rows];
		}
		if (!self.grindrSettings) [groups addObject:@[@"Loading…"]];
		[groups addObject:@[@"Blocked profiles", @"Hidden profiles"]];
		return groups;
	}
	if ([self.menu isEqualToString:@"notifications"])
		return @[@[@"Notifications", @"Real-time notifications", @"Notification sound", @"New versions"],
			@[@"Sound in the app", @"Sound when sending", @"Sound when receiving", @"Call ringtone", @"Vibration in the app"]];
	if ([self.menu isEqualToString:@"display"])
		return @[@[@"Theme", @"Language", @"Units", @"Grid columns", @"App icon", @"Maps app"],
			@[@"Clear image cache", @"Journal"]];
	return @[
		@[@"View my profile", @"Private photos", @"My albums", @"Saved phrases"],
		@[@"App", @"Account", @"Privacy", @"Notifications and sounds"],   // A-Z in French: Application, Compte, Confidentialité, Notifications
		@[@"Open on another device", @"Check for updates", @"About Free Grind Retro"],
	];
}

- (NSInteger)numberOfSectionsInTableView:(UITableView *)tableView { return self.sections.count; }
- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return [self.sections[section] count]; }

// Privacy rows: key, title, detail, group, where it is kept: "device" (this phone),
// "grindr" (/v3/me/prefs/settings, as in Grindr's app) or "profile" (my profile).
- (NSArray<NSArray<NSString *> *> *)privacyRows {
	return @[
		@[@"showDistance", @"Show my distance", @"", @"Location", @"profile"],
		@[@"approximateDistance", @"Approximate distance", @"Show a rounded distance", @"Location", @"grindr"],
		@[@"showOnMap", @"Show me on the map", @"", @"Location", @"grindr"],
		@[@"locationSearchOptOut", @"Hide from location search", @"Not shown to people exploring your area", @"Location", @"grindr"],
		@[@"incognito", @"Incognito", @"Hide your profile from the grid", @"Profile and views", @"grindr"],
		@[@"hideViewedMe", @"Hide my views", @"Others don't see you in Viewed Me", @"Profile and views", @"grindr"],
		@[@"fg.reads.off", @"Send read receipts", @"", @"Messages", @"device"],
		@[@"fg.giphy.off", @"GIF search (GIPHY)", @"", @"Messages", @"device"],
		// Keeps a Honduras geohash on the session's refresh, which Grindr maps
		// to a region where Unsend for everyone is free of charge.
		@[@"fg.honduras.enabled", @"Unsend for everyone (Honduras)", @"Bypasses Grindr's paywall", @"Messages", @"honduras"],
		@[@"viewRightNowNsfw", @"Show NSFW in Right Now", @"", @"Content", @"grindr"],
		@[@"showNudity", @"Show nudity", @"", @"Content", @"grindr"],
	];
}

// The switch's value, nil while not known.
- (NSNumber *)privacyValue:(NSArray *)r {
	if ([r[4] isEqualToString:@"device"]) return @(![[NSUserDefaults standardUserDefaults] boolForKey:r[0]]);   // the key says "off"
	if ([r[4] isEqualToString:@"honduras"]) return @([FGHonduras shared].enabled);
	id v = [r[4] isEqualToString:@"profile"] ? self.myProfile[r[0]] : self.grindrSettings[r[0]];
	return [v isKindOfClass:[NSNumber class]] ? v : nil;
}

- (NSArray *)privacyRow:(NSString *)title {
	for (NSArray *r in self.privacyRows) if ([r[1] isEqualToString:title]) return r;
	return nil;
}

- (void)loadPrivacy {
	[FGAPI settings:^(id json, NSInteger s, NSError *e) {
		// GET gives the preferences at the top level ({incognito, …}); PUT takes them under "settings".
		NSDictionary *d = [json isKindOfClass:[NSDictionary class]] ? json : nil;
		if ([d[@"settings"] isKindOfClass:[NSDictionary class]]) d = d[@"settings"];
		if (!d) return;
		self.grindrSettings = [d mutableCopy];
		[self.tableView reloadData];
	}];
	// "Show my distance" is a field of my profile (also in Edit profile).
	[FGAPI myProfile:^(id json, NSInteger s, NSError *e) {
		NSDictionary *p = FGDicts([FGUtil value:json path:@"profiles"]).firstObject;
		if (![p isKindOfClass:[NSDictionary class]]) return;
		self.myProfile = [NSMutableDictionary dictionaryWithObject:@(FGFlag(p[@"showDistance"])) forKey:@"showDistance"];
		[self.tableView reloadData];
	}];
}

- (void)privacyToggled:(UISwitch *)sw {
	NSArray *r = [self privacyRow:sw.accessibilityIdentifier];
	NSString *key = r[0];
	if ([r[4] isEqualToString:@"device"]) { [[NSUserDefaults standardUserDefaults] setBool:!sw.on forKey:key]; return; }
	if ([r[4] isEqualToString:@"honduras"]) {
		if (sw.on) {
			// Enabling: confirm first, warn about Grindr ToS and payment-region
			// mismatch. If the user cancels, flip the switch back.
			UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Unsend for everyone (Honduras)")
				message:L(@"This briefly sends a Honduras geohash to Grindr at the moment of each unsend (and view-once photo sent while turned on), to bypass the paid-tier check. It violates Grindr's Terms of Service. If you currently pay a Grindr subscription tied to a different country, your account may be flagged. Turn on anyway?")
				preferredStyle:UIAlertControllerStyleAlert];
			[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:^(UIAlertAction *x) { sw.on = NO; }]];
			[a addAction:[UIAlertAction actionWithTitle:L(@"Turn on") style:UIAlertActionStyleDestructive handler:^(UIAlertAction *x) { [FGHonduras shared].enabled = YES; }]];
			[self presentViewController:a animated:YES completion:nil];
		} else {
			[FGHonduras shared].enabled = NO;
		}
		return;
	}
	FGJSONBlock done = ^(id j, NSInteger s, NSError *e) {
		if (e) { sw.on = !sw.on; [FGUtil alert:self title:L(@"Not saved") message:e.localizedDescription]; return; }
		if ([r[4] isEqualToString:@"profile"]) self.myProfile[key] = @(sw.on); else self.grindrSettings[key] = @(sw.on);
	};
	if ([r[4] isEqualToString:@"profile"]) [FGAPI patchMyProfile:@{key: @(sw.on)} completion:done];
	else [FGAPI putSettings:@{key: @(sw.on)} completion:done];
}

- (NSString *)tableView:(UITableView *)tableView titleForHeaderInSection:(NSInteger)section {
	if ([self.menu isEqualToString:@"privacy"]) {
		NSString *first = [self.sections[section] firstObject];
		if ([first isEqualToString:@"App lock"]) return L(@"This device");
		NSArray *r = [self privacyRow:first];
		return r ? L(r[3]) : nil;
	}
	if (self.menu) return nil;
	if (section == 0) {
		NSString *name = [FGUtil str:self.me[@"displayName"]];
		return name.length ? name : L(@"My profile");
	}
	return section == 1 ? L(@"Settings") : nil;
}

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section {
	if ([self.menu isEqualToString:@"privacy"] && [[self privacyRow:[self.sections[section] firstObject]][3] isEqualToString:@"Messages"])
		return [NSString stringWithFormat:@"%@ %@", L(@"Kept on this device."), L(@"GIF search off: the button is hidden and the app never contacts GIPHY.")];
	if ([self.menu isEqualToString:@"account"] && section == 0) return L(@"Known from the sign-in on this device (or the device that showed the QR code); Grindr does not send it back.");
	if ([self.menu isEqualToString:@"notifications"] && section == 0) {
		return L(@"Notifications: Grindr only pushes to its own app. Free Grind Retro checks your inbox when iOS wakes it in the background (every 15 minutes or more) and shows a local notification.\n\nReal time keeps the app running in the background with a silent audio session, so every message is notified at once, and the inbox is also checked every minute. It uses more battery, and iOS can still close the app when memory runs low.");
	}
	return nil;
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
	UITableViewCell *cell = FGCell(UITableViewCellStyleValue1);
	NSString *title = self.sections[indexPath.section][indexPath.row];
	cell.textLabel.text = L(title);
	cell.accessoryType = UITableViewCellAccessoryDisclosureIndicator;
	if ([title isEqualToString:@"Open on another device"]) {
		// The QR icon at the far right of the row.
		UIImageView *qr = [[UIImageView alloc] initWithImage:[FGIcons named:@"qr"]];
		qr.tintColor = [FGTheme accent];
		cell.accessoryView = qr;
	} else if ([title isEqualToString:@"Sound in the app"] || [title isEqualToString:@"Vibration in the app"]) {
		UISwitch *s = [UISwitch new];
		s.tag = [title hasPrefix:@"Sound"] ? 1 : 2;
		s.on = ![[NSUserDefaults standardUserDefaults] boolForKey:s.tag == 1 ? @"fg.inapp.sound.off" : @"fg.inapp.vibration.off"];
		[s addTarget:self action:@selector(inAppToggled:) forControlEvents:UIControlEventValueChanged];
		cell.accessoryView = s;
		cell.selectionStyle = UITableViewCellSelectionStyleNone;
	} else if ([title isEqualToString:@"New versions"]) {
		UISwitch *s = [UISwitch new];
		s.on = ![[NSUserDefaults standardUserDefaults] boolForKey:@"fg.updates.off"];
		[s addTarget:self action:@selector(updatesToggled:) forControlEvents:UIControlEventValueChanged];
		cell.accessoryView = s;
		cell.selectionStyle = UITableViewCellSelectionStyleNone;
	} else if ([title isEqualToString:@"Notifications"]) {
		UISwitch *s = [UISwitch new];
		s.on = [FGNotifier shared].enabled;
		[s addTarget:self action:@selector(notifyToggled:) forControlEvents:UIControlEventValueChanged];
		cell.accessoryView = s;
		cell.selectionStyle = UITableViewCellSelectionStyleNone;
	} else if ([title isEqualToString:@"Real-time notifications"]) {
		UISwitch *s = [UISwitch new];
		s.on = [FGNotifier shared].realtime;
		[s addTarget:self action:@selector(realtimeToggled:) forControlEvents:UIControlEventValueChanged];
		cell.accessoryView = s;
		cell.selectionStyle = UITableViewCellSelectionStyleNone;
	} else if ([title isEqualToString:@"Account type"] || [title isEqualToString:@"Email"]) {
		NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
		NSString *method = [d stringForKey:@"fg.account.method"];
		NSDictionary *names = @{@"email": @"Email and password", @"google": @"Google", @"apple": @"Apple", @"facebook": @"Facebook"};
		cell.detailTextLabel.text = [title isEqualToString:@"Email"] ? ([d stringForKey:@"fg.account.email"] ?: L(@"Not known"))
			: (names[method] ? L(names[method]) : L(@"Not known"));
		cell.accessoryType = UITableViewCellAccessoryNone;
		cell.selectionStyle = UITableViewCellSelectionStyleNone;
	} else if ([title isEqualToString:@"Loading…"]) {
		cell.accessoryType = UITableViewCellAccessoryNone;
		cell.textLabel.textColor = [FGTheme muted];
	} else if ([self.menu isEqualToString:@"privacy"] && [self privacyRow:title]) {
		NSArray *r = [self privacyRow:title];
		UITableViewCell *sub = FGCell(UITableViewCellStyleSubtitle);
		sub.textLabel.text = L(title);
		sub.detailTextLabel.text = [r[2] length] ? L(r[2]) : nil;
		UISwitch *s = [UISwitch new];
		s.accessibilityIdentifier = title;
		s.on = [[self privacyValue:r] boolValue];
		[s addTarget:self action:@selector(privacyToggled:) forControlEvents:UIControlEventValueChanged];
		sub.accessoryView = s;
		sub.selectionStyle = UITableViewCellSelectionStyleNone;
		return sub;
	} else if ([[self chatSwitches] objectForKey:title]) {
		// Chat switches, back in Display (the key says "off").
		UISwitch *s = [UISwitch new];
		s.accessibilityIdentifier = [self chatSwitches][title];
		s.on = ![[NSUserDefaults standardUserDefaults] boolForKey:s.accessibilityIdentifier];
		[s addTarget:self action:@selector(chatToggled:) forControlEvents:UIControlEventValueChanged];
		cell.accessoryView = s;
		cell.selectionStyle = UITableViewCellSelectionStyleNone;
		cell.textLabel.adjustsFontSizeToFitWidth = YES;
	} else if ([title isEqualToString:@"App lock"]) {
		UISwitch *s = [UISwitch new];
		s.on = [FGAppLock enabled];
		[s addTarget:self action:@selector(lockToggled:) forControlEvents:UIControlEventValueChanged];
		cell.accessoryView = s;
		cell.selectionStyle = UITableViewCellSelectionStyleNone;
		cell.detailTextLabel.text = L(@"Touch ID / passcode");
	} else if ([title isEqualToString:@"Notification sound"]) {
		cell.detailTextLabel.text = [FGNotifier soundName];
	} else if ([@[@"Sound when sending", @"Sound when receiving", @"Call ringtone"] containsObject:title]) {
		cell.detailTextLabel.text = [FGSounds nameFor:[self soundRole:title]];
	} else if ([title isEqualToString:@"App icon"]) {
		cell.detailTextLabel.text = [FGAppIconViewController currentName];
	} else if ([title isEqualToString:@"Language"]) {
		cell.detailTextLabel.text = [FGLanguage currentName];
	} else if ([title isEqualToString:@"Maps app"]) {
		cell.detailTextLabel.text = [FGMaps choiceName];
	} else if ([title isEqualToString:@"Units"]) {
		cell.detailTextLabel.text = [[NSUserDefaults standardUserDefaults] boolForKey:@"fg.imperial"] ? L(@"Imperial (mi, ft, lb)") : L(@"Metric (km, cm, kg)");
	} else if ([title isEqualToString:@"Grid columns"]) {
		cell.detailTextLabel.text = [NSString stringWithFormat:L(@"%ld columns"), (long)MAX(3, [[NSUserDefaults standardUserDefaults] integerForKey:@"fg.grid.columns"])];
	} else if ([title isEqualToString:@"Sign out"] || [title isEqualToString:@"Delete my account"]) {
		cell.textLabel.textColor = [FGTheme danger];
		cell.accessoryType = UITableViewCellAccessoryNone;
	} else if ([title isEqualToString:@"Clear image cache"] || [title isEqualToString:@"Check for updates"]) {
		cell.accessoryType = UITableViewCellAccessoryNone;
	}
	return cell;
}

- (void)pickMaps {
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Maps app") message:L(@"Where places sent in a conversation open. Only the apps installed on this iPhone are listed.") preferredStyle:UIAlertControllerStyleActionSheet];
	for (NSArray *c in [FGMaps choices]) {
		BOOL on = [c[1] isEqualToString:@""] ? NO : [L(c[1]) isEqualToString:[FGMaps choiceName]];
		[a addAction:[UIAlertAction actionWithTitle:on ? [@"✓ " stringByAppendingString:L(c[1])] : L(c[1]) style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { [FGMaps choose:c[0]]; [self.tableView reloadData]; }]];
	}
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[FGActions present:a from:self];
}

- (void)updatesToggled:(UISwitch *)s { [[NSUserDefaults standardUserDefaults] setBool:!s.on forKey:@"fg.updates.off"]; }

- (void)inAppToggled:(UISwitch *)s { [[NSUserDefaults standardUserDefaults] setBool:!s.on forKey:s.tag == 1 ? @"fg.inapp.sound.off" : @"fg.inapp.vibration.off"]; }

- (void)lockToggled:(UISwitch *)s { [FGAppLock setEnabled:s.on]; }

// Units and grid columns, back in Display (they were on the theme screen).
- (void)pickDisplay:(NSString *)title {
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	BOOL units = [title isEqualToString:@"Units"];
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(title) message:nil preferredStyle:UIAlertControllerStyleActionSheet];
	NSArray *names = units ? @[L(@"Metric (km, cm, kg)"), L(@"Imperial (mi, ft, lb)")]
		: @[[NSString stringWithFormat:L(@"%ld columns"), 3L], [NSString stringWithFormat:L(@"%ld columns"), 4L], [NSString stringWithFormat:L(@"%ld columns"), 5L]];
	NSInteger now = units ? ([d boolForKey:@"fg.imperial"] ? 1 : 0) : MAX(3, [d integerForKey:@"fg.grid.columns"]) - 3;
	for (NSUInteger i = 0; i < names.count; i++) {
		[a addAction:[UIAlertAction actionWithTitle:(NSInteger)i == now ? [@"✓ " stringByAppendingString:names[i]] : names[i] style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			if (units) [d setBool:i == 1 forKey:@"fg.imperial"]; else [d setInteger:(NSInteger)i + 3 forKey:@"fg.grid.columns"];
			[self.tableView reloadData];
		}]];
	}
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[FGActions present:a from:self];
}

- (NSDictionary<NSString *, NSString *> *)chatSwitches {
	return @{@"GIF search (GIPHY)": @"fg.giphy.off", @"Send read receipts": @"fg.reads.off"};
}
- (void)chatToggled:(UISwitch *)s { [[NSUserDefaults standardUserDefaults] setBool:!s.on forKey:s.accessibilityIdentifier]; }

- (NSString *)soundRole:(NSString *)title { return @{@"Sound when sending": @"sent", @"Sound when receiving": @"received", @"Call ringtone": @"ring"}[title]; }

- (void)pickSound {
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Notification sound") message:nil preferredStyle:UIAlertControllerStyleActionSheet];
	for (NSArray *s in [FGNotifier sounds]) {
		BOOL on = [L(s[1]) isEqualToString:[FGNotifier soundName]];
		[a addAction:[UIAlertAction actionWithTitle:on ? [@"✓ " stringByAppendingString:L(s[1])] : L(s[1]) style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			[FGNotifier useSound:s[0]];
			[self.tableView reloadData];
		}]];
	}
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[FGActions present:a from:self];
}

- (void)pickLanguage {
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Language") message:nil preferredStyle:UIAlertControllerStyleActionSheet];
	NSMutableArray *list = [NSMutableArray arrayWithObject:@[@"", L(@"System")]];
	[list addObjectsFromArray:[FGLanguage all]];
	for (NSArray *l in list) {
		BOOL on = [l[0] isEqualToString:[FGLanguage current]];
		[a addAction:[UIAlertAction actionWithTitle:on ? [@"✓ " stringByAppendingString:l[1]] : l[1] style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			[FGLanguage setCurrent:l[0]];
			// The screens are built again in the new language.
			FGAppDelegate *app = (FGAppDelegate *)[UIApplication sharedApplication].delegate;
			[app showMain];
			UITabBarController *tabs = (UITabBarController *)app.window.rootViewController;
			if ([tabs isKindOfClass:[UITabBarController class]]) tabs.selectedIndex = 4;
		}]];
	}
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[FGActions present:a from:self];
}

- (void)clearCache {
	NSString *dir = [NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, YES).firstObject stringByAppendingPathComponent:@"fg-images"];
	unsigned long long size = 0;
	for (NSString *f in [[NSFileManager defaultManager] contentsOfDirectoryAtPath:dir error:nil]) {
		size += [[[NSFileManager defaultManager] attributesOfItemAtPath:[dir stringByAppendingPathComponent:f] error:nil] fileSize];
	}
	[[NSFileManager defaultManager] removeItemAtPath:dir error:nil];
	[[NSFileManager defaultManager] createDirectoryAtPath:dir withIntermediateDirectories:YES attributes:nil error:nil];
	[[FGImageLoader shared] clearMemory];
	[FGUtil alert:self title:L(@"Cache cleared") message:[NSString stringWithFormat:L(@"%.1f MB freed."), size / 1048576.0]];
}

// Compares with the .ipa of the latest release on GitHub.
- (void)checkUpdates { [FGUpdates checkFrom:self]; }

- (void)notifyToggled:(UISwitch *)s {
	[FGNotifier shared].enabled = s.on;
	if (!s.on) [FGNotifier shared].realtime = NO;
	[self.tableView reloadData];
}

- (void)realtimeToggled:(UISwitch *)s {
	if (!s.on) {
		[FGNotifier shared].realtime = NO;
		[self.tableView reloadData];
		return;
	}
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Real-time notifications")
		message:L(@"The app keeps running in the background with a silent audio session, so messages arrive at once and the inbox is checked every minute.\n\nThis is the only way to get instant notifications without sending your Grindr session to a third-party server. It uses noticeably more battery, which matters on older iPhones. Without it, iOS checks for new messages on its own schedule (every 15 minutes or more).")
		preferredStyle:UIAlertControllerStyleAlert];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:^(UIAlertAction *x) {
		[s setOn:NO animated:YES];
	}]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Turn on") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
		[FGNotifier shared].realtime = YES;
		[self.tableView reloadData];
	}]];
	[self presentViewController:a animated:YES completion:nil];
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)indexPath {
	[tableView deselectRowAtIndexPath:indexPath animated:YES];
	NSString *title = self.sections[indexPath.section][indexPath.row];
	UIViewController *vc = nil;
	if ([title isEqualToString:@"View my profile"]) vc = [[FGProfileViewController alloc] initWithProfileId:[FGCore shared].profileId];
	else if ([title isEqualToString:@"Private photos"]) vc = [FGPrivatePhotosViewController new];
	else if ([title isEqualToString:@"Hidden profiles"]) vc = [[FGHiddenViewController alloc] initWithStyle:UITableViewStylePlain];
	else if ([title isEqualToString:@"Theme"]) vc = [[FGDisplaySettingsViewController alloc] initWithStyle:UITableViewStyleGrouped];
	else if ([title isEqualToString:@"Units"] || [title isEqualToString:@"Grid columns"]) { [self pickDisplay:title]; return; }
	else if ([title isEqualToString:@"Account"]) vc = [[FGMeViewController alloc] initWithMenu:@"account"];
	else if ([title isEqualToString:@"Notifications and sounds"]) vc = [[FGMeViewController alloc] initWithMenu:@"notifications"];
	else if ([title isEqualToString:@"App"]) vc = [[FGMeViewController alloc] initWithMenu:@"display"];   // the app's settings
	else if ([title isEqualToString:@"Privacy"]) vc = [[FGMeViewController alloc] initWithMenu:@"privacy"];
	else if ([title isEqualToString:@"Clear image cache"]) { [self clearCache]; return; }
	else if ([title isEqualToString:@"Check for updates"]) { [self checkUpdates]; return; }
	else if ([title isEqualToString:@"Maps app"]) { [self pickMaps]; return; }
	else if ([title isEqualToString:@"Notification sound"]) { [self pickSound]; return; }
	else if ([@[@"Sound when sending", @"Sound when receiving", @"Call ringtone"] containsObject:title]) vc = [[FGSoundPickerViewController alloc] initWithRole:[self soundRole:title]];
	else if ([title isEqualToString:@"Language"]) { [self pickLanguage]; return; }
	else if ([title isEqualToString:@"Saved phrases"]) vc = [[FGPhrasesViewController alloc] initWithStyle:UITableViewStyleGrouped];
	else if ([title isEqualToString:@"App icon"]) vc = [[FGAppIconViewController alloc] initWithCollectionViewLayout:[UICollectionViewFlowLayout new]];
	else if ([title isEqualToString:@"Change password"]) vc = [[FGCredentialsViewController alloc] initForEmail:NO];
	else if ([title isEqualToString:@"Change email"]) vc = [[FGCredentialsViewController alloc] initForEmail:YES];
	else if ([title isEqualToString:@"My albums"]) vc = [[FGAlbumsViewController alloc] initWithStyle:UITableViewStylePlain];
	else if ([title isEqualToString:@"Account & privacy"]) vc = [[FGAccountSettingsViewController alloc] initWithStyle:UITableViewStyleGrouped];
	else if ([title isEqualToString:@"Blocked profiles"]) vc = [[FGBlockedViewController alloc] initWithStyle:UITableViewStylePlain];
	else if ([title hasPrefix:@"About"]) { [self about]; return; }
	else if ([title isEqualToString:@"Journal"]) vc = [[FGJournalViewController alloc] initWithStyle:UITableViewStyleGrouped];
	else if ([title isEqualToString:@"Open on another device"]) vc = [FGTransferViewController new];
	else if ([title isEqualToString:@"Delete my account"]) { [self deleteAccount]; return; }
	else if ([title isEqualToString:@"Sign out"]) { [self signOut]; return; }
	if (vc) [self.navigationController pushViewController:vc animated:YES];
}

- (void)about {
	NSDictionary *v = [[FGCore shared] versions];
	NSString *app = [[NSBundle mainBundle] objectForInfoDictionaryKey:@"CFBundleShortVersionString"];
	NSString *text = [NSString stringWithFormat:
		@"Version %@ (core %@, Grindr API %@)\n\n"
		"A native client for iOS 12 and later, built on Open Grind's grindr.rs library (MIT). "
		"Look and name from Free Grind by imaoreo (MIT).\n\n"
		"Not affiliated with or endorsed by Grindr LLC.", app, v[@"core"], v[@"grindrApp"]];
	[FGUtil alert:self title:L(@"Free Grind Retro") message:text];
}

// Two steps, the second one typed: Grindr cannot undo it.
- (void)deleteAccount {
	[FGActions confirm:L(@"Delete your Grindr account?") message:L(@"Your profile, photos, albums and conversations are deleted from Grindr, not only from this app. This can't be undone. A subscription bought in the App Store is not cancelled: do it in the App Store.")
		button:L(@"Continue") from:self action:^{
		NSString *word = L(@"DELETE");
		UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Last step") message:[NSString stringWithFormat:L(@"Type %@ to delete the account for good."), word] preferredStyle:UIAlertControllerStyleAlert];
		[a addTextFieldWithConfigurationHandler:^(UITextField *t) { t.autocapitalizationType = UITextAutocapitalizationTypeAllCharacters; t.autocorrectionType = UITextAutocorrectionTypeNo; }];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Delete my account") style:UIAlertActionStyleDestructive handler:^(UIAlertAction *x) {
			NSString *typed = [a.textFields.firstObject.text stringByTrimmingCharactersInSet:[NSCharacterSet whitespaceCharacterSet]];
			if ([typed caseInsensitiveCompare:word] != NSOrderedSame) { [FGUtil alert:self title:L(@"Nothing was deleted") message:nil]; return; }
			[FGAPI deleteAccount:^(id json, NSInteger status, NSError *e) {
				if (e) { [FGUtil alert:self title:L(@"Failed") message:e.localizedDescription]; return; }
				[[FGCore shared] signOut];
				FGAppDelegate *app = (FGAppDelegate *)[UIApplication sharedApplication].delegate;
				[app showSignIn];
				[FGUtil alert:app.window.rootViewController title:L(@"Account deleted") message:nil];
			}];
		}]];
		[self presentViewController:a animated:YES completion:nil];
	}];
}

- (void)signOut {
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Sign out?") message:nil preferredStyle:UIAlertControllerStyleAlert];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Sign out") style:UIAlertActionStyleDestructive handler:^(UIAlertAction *x) {
		[[FGCore shared] signOut];
		[(FGAppDelegate *)[UIApplication sharedApplication].delegate showSignIn];
	}]];
	[self presentViewController:a animated:YES completion:nil];
}

@end

#pragma mark - My photos

@interface FGMyPhotosViewController () <UIImagePickerControllerDelegate, UINavigationControllerDelegate>
@property (nonatomic, strong) NSMutableArray<NSString *> *hashes;
@end

@implementation FGMyPhotosViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = L(@"My photos");
	self.collectionView.backgroundColor = [FGTheme background];
	[self.collectionView registerClass:[UICollectionViewCell class] forCellWithReuseIdentifier:@"c"];
	UICollectionViewFlowLayout *layout = (UICollectionViewFlowLayout *)self.collectionViewLayout;
	CGFloat side = floor((self.view.bounds.size.width - 16) / 3);
	layout.itemSize = CGSizeMake(side, side);
	layout.minimumInteritemSpacing = 4;
	layout.minimumLineSpacing = 4;
	layout.sectionInset = UIEdgeInsetsMake(4, 4, 4, 4);
	self.navigationItem.rightBarButtonItem = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemAdd target:self action:@selector(add)];
	[self load];
}

- (void)load {
	[FGAPI myProfile:^(id json, NSInteger s, NSError *e) {
		NSDictionary *p = FGDicts([FGUtil value:json path:@"profiles"]).firstObject;
		self.hashes = [NSMutableArray array];
		for (NSDictionary *m in FGDicts(p[@"medias"])) {
			NSString *h = [FGUtil str:m[@"mediaHash"]];
			if (h.length) [self.hashes addObject:h];
		}
		[self.collectionView reloadData];
	}];
}

- (NSInteger)collectionView:(UICollectionView *)cv numberOfItemsInSection:(NSInteger)section { return self.hashes.count; }

- (UICollectionViewCell *)collectionView:(UICollectionView *)cv cellForItemAtIndexPath:(NSIndexPath *)ip {
	UICollectionViewCell *cell = [cv dequeueReusableCellWithReuseIdentifier:@"c" forIndexPath:ip];
	UIImageView *iv = [cell.contentView viewWithTag:7];
	if (!iv) {
		iv = [[UIImageView alloc] initWithFrame:cell.contentView.bounds];
		iv.tag = 7;
		iv.contentMode = UIViewContentModeScaleAspectFill;
		iv.clipsToBounds = YES;
		iv.layer.cornerRadius = 6;
		iv.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
		[cell.contentView addSubview:iv];
	}
	iv.layer.borderWidth = ip.item == 0 ? 2 : 0;
	iv.layer.borderColor = [FGTheme accent].CGColor;
	[iv fg_setURL:[FGUtil thumbURL:self.hashes[ip.item]] placeholder:nil];
	return cell;
}

- (void)collectionView:(UICollectionView *)cv didSelectItemAtIndexPath:(NSIndexPath *)ip {
	NSString *hash = self.hashes[ip.item];
	UIAlertController *a = [UIAlertController alertControllerWithTitle:nil message:nil preferredStyle:UIAlertControllerStyleActionSheet];
	if (ip.item > 0) {
		[a addAction:[UIAlertAction actionWithTitle:L(@"Make main photo") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			[self.hashes removeObjectAtIndex:ip.item];
			[self.hashes insertObject:hash atIndex:0];
			[self commit];
		}]];
	}
	[a addAction:[UIAlertAction actionWithTitle:L(@"Remove") style:UIAlertActionStyleDestructive handler:^(UIAlertAction *x) {
		[self.hashes removeObjectAtIndex:ip.item];
		[self commit];
	}]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[self presentViewController:a animated:YES completion:nil];
}

- (void)commit {
	[self.collectionView reloadData];
	[FGAPI saveProfilePhotos:self.hashes completion:^(id j, NSInteger s, NSError *e) {
		if (e) [FGUtil alert:self title:L(@"Not saved") message:e.localizedDescription];
		[self load];
	}];
}

- (void)add {
	UIImagePickerController *p = [UIImagePickerController new];
	p.sourceType = UIImagePickerControllerSourceTypePhotoLibrary;
	p.delegate = self;
	[self presentViewController:p animated:YES completion:nil];
}

- (void)imagePickerController:(UIImagePickerController *)picker didFinishPickingMediaWithInfo:(NSDictionary *)info {
	[picker dismissViewControllerAnimated:YES completion:nil];
	UIImage *image = info[UIImagePickerControllerOriginalImage];
	if (!image) return;
	self.title = L(@"Uploading…");
	[FGAPI uploadProfilePhoto:UIImageJPEGRepresentation(FGScaled(image, 1600), 0.88) completion:^(id json, NSInteger s, NSError *e) {
		self.title = L(@"My photos");
		NSString *hash = [FGUtil str:FGDicts([FGUtil value:json path:@"imageSizes"]).firstObject[@"mediaHash"]];
		if (e || !hash.length) { [FGUtil alert:self title:L(@"Upload failed") message:e.localizedDescription]; return; }
		[self.hashes addObject:hash];
		[self commit];
		[FGUtil alert:self title:L(@"Photo added") message:L(@"Grindr reviews new photos before showing them.")];
	}];
}

@end

#pragma mark - My albums (and album picker for sharing in a chat)

@interface FGAlbumsViewController ()
@property (nonatomic, strong) NSArray *albums;
@end

@implementation FGAlbumsViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = self.shareTarget ? L(@"Share an album") : L(@"My albums");
	self.tableView.backgroundColor = [FGTheme background];
	self.tableView.rowHeight = 64;
	// Also when sharing one in a conversation: a new album can be made there.
	self.navigationItem.rightBarButtonItem = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemAdd target:self action:@selector(create)];
	[self load];
}

- (void)viewWillAppear:(BOOL)animated { [super viewWillAppear:animated]; [self load]; }

- (void)load {
	[FGAPI myAlbums:^(id json, NSInteger s, NSError *e) {
		NSArray *list = [FGUtil value:json path:@"albums"];
		self.albums = FGDicts(list);
		[self.tableView reloadData];
	}];
}

- (void)create {
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"New album") message:nil preferredStyle:UIAlertControllerStyleAlert];
	[a addTextFieldWithConfigurationHandler:^(UITextField *t) { t.placeholder = L(@"Name"); }];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Create") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
		[FGAPI createAlbum:a.textFields.firstObject.text ?: @"" completion:^(id j, NSInteger s, NSError *e) {
			if (e) [FGUtil alert:self title:L(@"Failed") message:e.localizedDescription];
			[self load];
		}];
	}]];
	[self presentViewController:a animated:YES completion:nil];
}

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return self.albums.count; }

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section {
	return self.albums.count ? nil : L(@"No albums yet.");
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
	UITableViewCell *cell = FGCell(UITableViewCellStyleSubtitle);
	NSDictionary *album = self.albums[indexPath.row];
	NSString *name = [FGUtil str:album[@"albumName"]];
	cell.textLabel.text = name.length ? name : L(@"Untitled album");
	NSArray *content = album[@"content"];
	NSInteger count = [content isKindOfClass:[NSArray class]] ? content.count : FGAlbumCount(album[@"contentCount"]);
	cell.detailTextLabel.text = [NSString stringWithFormat:L(@"%ld items · shared with %@"), (long)count, album[@"sharedCount"] ?: @0];
	cell.accessoryType = self.shareTarget ? UITableViewCellAccessoryNone : UITableViewCellAccessoryDisclosureIndicator;
	return cell;
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)indexPath {
	[tableView deselectRowAtIndexPath:indexPath animated:YES];
	NSDictionary *album = self.albums[indexPath.row];
	NSString *albumId = [FGUtil str:album[@"albumId"]];
	if (self.shareTarget) {
		[self pickDuration:albumId];
		return;
	}
	FGAlbumViewController *vc = [[FGAlbumViewController alloc] initWithAlbumId:albumId title:[FGUtil str:album[@"albumName"]] mine:YES];
	[self.navigationController pushViewController:vc animated:YES];
}

- (void)pickDuration:(NSString *)albumId {
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Share for how long?") message:nil preferredStyle:UIAlertControllerStyleActionSheet];
	void (^done)(NSError *) = ^(NSError *e) {
		if (e) { [FGUtil alert:self title:L(@"Not shared") message:e.localizedDescription]; return; }
		if (self.onShared) self.onShared();
		[self.navigationController popViewControllerAnimated:YES];
	};
	for (NSArray *d in @[@[@"INDEFINITE", @"Until I stop sharing"], @[@"ONCE", @"One view"], @[@"TEN_MINUTES", @"10 minutes"], @[@"ONE_HOUR", @"1 hour"], @[@"ONE_DAY", @"24 hours"]]) {
		[a addAction:[UIAlertAction actionWithTitle:L(d[1]) style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			[FGAPI shareAlbum:albumId with:self.shareTarget expiration:d[0] completion:^(id j, NSInteger s, NSError *e) { done(e); }];
		}]];
	}
	[a addAction:[UIAlertAction actionWithTitle:L(@"Stop sharing with this person") style:UIAlertActionStyleDestructive handler:^(UIAlertAction *x) {
		[FGAPI unshareAlbum:albumId with:self.shareTarget completion:^(id j, NSInteger s, NSError *e) { done(e); }];
	}]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[FGActions present:a from:self];
}

- (BOOL)tableView:(UITableView *)tableView canEditRowAtIndexPath:(NSIndexPath *)indexPath { return !self.shareTarget; }

- (NSArray<UITableViewRowAction *> *)tableView:(UITableView *)tableView editActionsForRowAtIndexPath:(NSIndexPath *)indexPath {
	NSDictionary *album = self.albums[indexPath.row];
	NSString *albumId = [FGUtil str:album[@"albumId"]];
	UITableViewRowAction *del = [UITableViewRowAction rowActionWithStyle:UITableViewRowActionStyleDestructive title:L(@"Delete")
		handler:^(UITableViewRowAction *a, NSIndexPath *ip) {
		[FGActions confirm:L(@"Delete this album?") message:nil button:L(@"Delete") from:self action:^{
			[FGAPI deleteAlbum:albumId completion:^(id j, NSInteger s, NSError *e) { [self load]; }];
		}];
	}];
	UITableViewRowAction *rename = [UITableViewRowAction rowActionWithStyle:UITableViewRowActionStyleNormal title:L(@"Rename")
		handler:^(UITableViewRowAction *a, NSIndexPath *ip) {
		UIAlertController *al = [UIAlertController alertControllerWithTitle:L(@"Rename") message:nil preferredStyle:UIAlertControllerStyleAlert];
		[al addTextFieldWithConfigurationHandler:^(UITextField *t) { t.text = [FGUtil str:album[@"albumName"]]; }];
		[al addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
		[al addAction:[UIAlertAction actionWithTitle:L(@"Save") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			[FGAPI renameAlbum:albumId name:al.textFields.firstObject.text ?: @"" completion:^(id j, NSInteger s, NSError *e) { [self load]; }];
		}]];
		[self presentViewController:al animated:YES completion:nil];
	}];
	rename.backgroundColor = [FGTheme border];
	return @[del, rename];
}

@end

#pragma mark - Album content (mine or shared with me)

@interface FGAlbumViewController ()
@property (nonatomic, strong) NSMutableSet<NSString *> *picked;   // selection, my albums only
@property (nonatomic, copy) NSString *albumId;
@property (nonatomic) BOOL mine;
@property (nonatomic, strong) NSArray *content;
@property (nonatomic, strong) UILabel *empty;
@property (nonatomic, strong) UIDocumentInteractionController *doc;
@end

#pragma mark - Albums kept until they expire

// Someone else's album, kept on the iPhone from its first opening until it expires, so that a failed
// load (or Grindr counting an opening that showed nothing) does not cost the one look the sender
// gave. Nothing is kept past the end of the share: an expired album is deleted, and one without a
// known end is deleted when Grindr says it is no longer shared.
// Time left, short: 45 min, 5 h, 3 d.
NSString *FGTimeLeft(double ms) {
	if (ms < 3600e3) return [NSString stringWithFormat:L(@"%.0f min"), ceil(ms / 60e3)];
	if (ms < 86400e3) return [NSString stringWithFormat:L(@"%.0f h"), ms / 3600e3];
	return [NSString stringWithFormat:L(@"%.0f d"), ms / 86400e3];
}

@interface FGAlbumCache : NSObject
@end

@implementation FGAlbumCache

+ (NSString *)dir {
	NSString *d = [NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, YES).firstObject stringByAppendingPathComponent:@"albums"];
	[[NSFileManager defaultManager] createDirectoryAtPath:d withIntermediateDirectories:YES attributes:nil error:nil];
	return d;
}
+ (NSString *)meta:(NSString *)albumId { return [[self dir] stringByAppendingPathComponent:[albumId stringByAppendingString:@".json"]]; }
+ (NSString *)files:(NSString *)albumId { return [[self dir] stringByAppendingPathComponent:albumId]; }

+ (nullable NSDictionary *)read:(NSString *)albumId {
	NSData *d = [NSData dataWithContentsOfFile:[self meta:albumId]];
	id j = d ? [NSJSONSerialization JSONObjectWithData:d options:0 error:nil] : nil;
	return [j isKindOfClass:[NSDictionary class]] ? j : nil;
}

+ (double)nowMs { return [[NSDate date] timeIntervalSince1970] * 1000; }

// An ephemeral album whose end Grindr did not give is kept one day after its first opening.
+ (void)keep:(NSString *)albumId content:(NSArray<NSDictionary *> *)content expires:(double)expires ephemeral:(BOOL)ephemeral {
	double end = expires > 0 ? expires : (ephemeral ? [self nowMs] + 24 * 3600e3 : 0);
	double kept = FGDbl([self read:albumId][@"expires"]);
	if (kept > 0) end = kept;   // the first opening's end stays
	dispatch_async(dispatch_get_global_queue(QOS_CLASS_UTILITY, 0), ^{
		NSString *folder = [self files:albumId];
		[[NSFileManager defaultManager] createDirectoryAtPath:folder withIntermediateDirectories:YES attributes:nil error:nil];
		NSMutableArray *list = [NSMutableArray array];
		dispatch_semaphore_t wait = dispatch_semaphore_create(0);
		for (NSUInteger n = 0; n < content.count; n++) {
			NSMutableDictionary *c = [content[n] mutableCopy];
			BOOL video = [[FGUtil str:c[@"contentType"]] hasPrefix:@"video"];
			NSDictionary *wanted = @{@"url": [NSString stringWithFormat:@"%lu%@", (unsigned long)n, video ? @".mp4" : @".jpg"],
				@"thumbUrl": [NSString stringWithFormat:@"%lu-thumb.jpg", (unsigned long)n]};
			for (NSString *key in wanted) {
				NSString *remote = [FGUtil str:c[key]];
				if ([key isEqualToString:@"thumbUrl"] && !video) continue;
				NSString *local = [folder stringByAppendingPathComponent:wanted[key]];
				if (![[NSFileManager defaultManager] fileExistsAtPath:local] && remote.length) {
					[[FGCore shared] fetchMedia:remote video:video && [key isEqualToString:@"url"] completion:^(NSData *data) {
						if (data) [data writeToFile:local atomically:YES];
						dispatch_semaphore_signal(wait);
					}];
					dispatch_semaphore_wait(wait, dispatch_time(DISPATCH_TIME_NOW, (int64_t)(120 * NSEC_PER_SEC)));
				}
				if ([[NSFileManager defaultManager] fileExistsAtPath:local]) c[key] = [@"file://" stringByAppendingString:local];
			}
			[list addObject:c];
		}
		NSData *d = [NSJSONSerialization dataWithJSONObject:@{@"expires": @(end), @"ephemeral": @(ephemeral), @"content": list} options:0 error:nil];
		[d writeToFile:[self meta:albumId] atomically:YES];
	});
}

// The kept copy, if any and not expired.
+ (nullable NSArray<NSDictionary *> *)get:(NSString *)albumId {
	NSDictionary *j = [self read:albumId];
	if (!j) return nil;
	double end = FGDbl(j[@"expires"]);
	if (end > 0 && end < [self nowMs]) { [self forget:albumId]; return nil; }
	NSArray *c = FGDicts(j[@"content"]);
	return c.count ? c : nil;
}

+ (double)expires:(NSString *)albumId { return FGDbl([self read:albumId][@"expires"]); }

// Grindr says it is no longer shared: kept only if its known end is still ahead (an ephemeral album).
+ (void)noLongerShared:(NSString *)albumId {
	NSDictionary *j = [self read:albumId];
	if (j && FGDbl(j[@"expires"]) <= [self nowMs]) [self forget:albumId];
}

+ (void)forget:(NSString *)albumId {
	[[NSFileManager defaultManager] removeItemAtPath:[self meta:albumId] error:nil];
	[[NSFileManager defaultManager] removeItemAtPath:[self files:albumId] error:nil];
}

// Expired albums go.
+ (void)sweep {
	dispatch_async(dispatch_get_global_queue(QOS_CLASS_UTILITY, 0), ^{
		for (NSString *f in [[NSFileManager defaultManager] contentsOfDirectoryAtPath:[self dir] error:nil]) {
			if (![f hasSuffix:@".json"]) continue;
			NSString *albumId = [f stringByDeletingPathExtension];
			NSDictionary *j = [self read:albumId];
			double end = FGDbl(j[@"expires"]);
			if (!j || (end > 0 && end < [self nowMs])) [self forget:albumId];
		}
	});
}

@end

@implementation FGAlbumViewController

- (instancetype)initWithAlbumId:(NSString *)albumId title:(NSString *)title mine:(BOOL)mine {
	UICollectionViewFlowLayout *layout = [UICollectionViewFlowLayout new];
	if ((self = [super initWithCollectionViewLayout:layout])) {
		_albumId = [albumId copy];
		_mine = mine;
		self.title = title.length ? title : L(@"Album");
	}
	return self;
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.collectionView.backgroundColor = [FGTheme background];
	[self.collectionView registerClass:[UICollectionViewCell class] forCellWithReuseIdentifier:@"c"];
	UICollectionViewFlowLayout *layout = (UICollectionViewFlowLayout *)self.collectionViewLayout;
	CGFloat side = floor((self.view.bounds.size.width - 16) / 3);
	layout.itemSize = CGSizeMake(side, side);
	layout.minimumInteritemSpacing = 4;
	layout.minimumLineSpacing = 4;
	layout.sectionInset = UIEdgeInsetsMake(4, 4, 4, 4);
	self.picked = [NSMutableSet set];
	if (@available(iOS 14.0, *)) self.collectionView.allowsSelectionDuringEditing = YES;
	[self refreshBar];
	self.empty = [FGTheme label:15 weight:UIFontWeightRegular color:[FGTheme muted]];
	self.empty.textAlignment = NSTextAlignmentCenter;
	self.empty.numberOfLines = 0;
	[self.view addSubview:self.empty];
	[NSLayoutConstraint activateConstraints:@[
		[self.empty.centerYAnchor constraintEqualToAnchor:self.view.centerYAnchor],
		[self.empty.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor constant:30],
		[self.empty.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor constant:-30],
	]];
	[self load];
}

// Mine: add and select. Someone else's: their conversation and their profile.
- (void)refreshBar {
	if (self.mine) {
		if (self.isEditing) {
			UIBarButtonItem *trash = [[UIBarButtonItem alloc] initWithImage:[FGIcons trash] style:UIBarButtonItemStylePlain target:self action:@selector(removePicked)];
			trash.tintColor = [FGTheme danger];
			trash.enabled = self.picked.count > 0;
			trash.accessibilityLabel = L(@"Remove from album");
			self.navigationItem.rightBarButtonItems = @[[[UIBarButtonItem alloc] initWithTitle:L(@"Done") style:UIBarButtonItemStyleDone target:self action:@selector(toggleSelect)], trash];
		} else {
			UIBarButtonItem *download = [[UIBarButtonItem alloc] initWithImage:[FGIcons named:@"download"] style:UIBarButtonItemStylePlain target:self action:@selector(saveAll)];
			download.accessibilityLabel = L(@"Save all");
			self.navigationItem.rightBarButtonItems = @[
				[[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemAdd target:self action:@selector(add)],
				[[UIBarButtonItem alloc] initWithTitle:L(@"Select") style:UIBarButtonItemStylePlain target:self action:@selector(toggleSelect)], download];
		}
		return;
	}
	if (!self.ownerId.length) return;
	UIBarButtonItem *chat = [[UIBarButtonItem alloc] initWithImage:[FGIcons bubble] style:UIBarButtonItemStylePlain target:self action:@selector(openChat)];
	chat.accessibilityLabel = L(@"Chat");
	UIBarButtonItem *person = [[UIBarButtonItem alloc] initWithImage:[FGIcons person] style:UIBarButtonItemStylePlain target:self action:@selector(openOwner)];
	person.accessibilityLabel = L(@"Profile");
	self.navigationItem.rightBarButtonItems = @[chat, person];
}

- (void)openChat { [FGActions openChat:self.navigationController profile:self.ownerId name:self.ownerName]; }
- (void)openOwner { [FGActions openProfile:self.navigationController profile:self.ownerId]; }

- (void)toggleSelect {
	[self setEditing:!self.isEditing animated:YES];
	[self.picked removeAllObjects];
	[self refreshBar];
	[self.collectionView reloadData];
}

- (void)removePicked {
	NSArray *ids = self.picked.allObjects;
	[FGActions confirm:[NSString stringWithFormat:L(@"Remove %lu item(s) from the album?"), (unsigned long)ids.count] message:nil button:L(@"Remove") from:self action:^{
		dispatch_group_t group = dispatch_group_create();
		__block NSInteger failures = 0;
		for (NSString *contentId in ids) {
			dispatch_group_enter(group);
			[FGAPI deleteAlbumContent:self.albumId contentId:contentId completion:^(id j, NSInteger s, NSError *e) {
				if (e) failures++;
				dispatch_group_leave(group);
			}];
		}
		dispatch_group_notify(group, dispatch_get_main_queue(), ^{
			if (failures) [FGUtil alert:self title:[NSString stringWithFormat:L(@"%ld failed"), (long)failures] message:nil];
			if (self.isEditing) [self toggleSelect];
			[self load];
		});
	}];
}

- (void)load {
	if (!self.mine) [FGAlbumCache sweep];
	// Kept on the iPhone: shown at once (and without network), then brought up to date.
	NSArray *early = self.mine ? nil : [FGAlbumCache get:self.albumId];
	if (early.count) { self.content = early; self.empty.text = nil; [self.collectionView reloadData]; }
	FGJSONBlock done = ^(id json, NSInteger s, NSError *e) {
		// The album's own answer says whether its share ends: it has the last word.
		for (NSString *k in @[@"expiresAt", @"shareExpiresAt", @"album.expiresAt", @"album.shareExpiresAt"]) {
			double end = FGDbl([FGUtil value:json path:k]);
			if (end > 0) { self.expires = end; self.ephemeral = YES; break; }
		}
		// Taken back or expired: the shared albums list must drop it.
		if (!self.mine && (s == 403 || s == 404)) [[NSNotificationCenter defaultCenter] postNotificationName:FGAlbumsChangedNotification object:nil];
		NSArray *got = FGDicts([FGUtil value:json path:@"content"]);
		NSArray *kept = self.mine ? nil : [FGAlbumCache get:self.albumId];
		BOOL fromCopy = NO;
		if (!self.mine && !e && got.count) {
			// Someone else's album, seen: kept on the iPhone until it expires.
			self.content = got;
			[FGAlbumCache keep:self.albumId content:got expires:self.expires ephemeral:self.ephemeral];
		} else if (kept && (e || !got.count)) {
			// Refused or failed after the first opening: the copy kept on the iPhone, until its end.
			// A refusal is not always the end of the share: Grindr also refuses albums beyond what a
			// free account may open. The copy goes only if the album is really no longer in the list
			// of what this person shares with me.
			if (s == 403 && self.ownerId.length) {
				NSString *albumId = self.albumId;
				[FGAPI sharedAlbumsOf:self.ownerId completion:^(id list, NSInteger s2, NSError *e2) {
					BOOL listed = NO;
					for (NSDictionary *a in FGDicts([FGUtil value:list path:@"albums"])) if ([[FGUtil str:a[@"albumId"]] isEqualToString:albumId]) { listed = YES; break; }
					if (!e2 && !listed) dispatch_async(dispatch_get_main_queue(), ^{ [FGAlbumCache noLongerShared:albumId]; });
				}];
			}
			self.content = [FGAlbumCache get:self.albumId] ?: @[];
			fromCopy = self.content.count > 0;
		} else {
			self.content = got;
		}
		if (fromCopy) self.empty.text = [self keptNote];
		else if (e) self.empty.text = s == 403 ? L(@"This album is no longer shared with you.") : e.localizedDescription;
		else if (!self.content.count) self.empty.text = L(@"Empty album.");
		else self.empty.text = (self.ephemeral || self.expires > 0) ? [self keptNote] : nil;
		[self.collectionView reloadData];
	};
	if (self.mine) [[FGCore shared] request:@"GET" path:[NSString stringWithFormat:@"/v2/albums/%@", self.albumId] body:nil completion:done];
	else [FGAPI openAlbum:self.albumId completion:done];
}

// An ephemeral album says so, with how long it stays.
- (NSString *)keptNote {
	double end = [FGAlbumCache expires:self.albumId];
	if (end <= 0) end = self.expires;
	double rest = end - [[NSDate date] timeIntervalSince1970] * 1000;
	if (rest <= 0) return L(@"⏳ Ephemeral album");
	return [@"⏳ " stringByAppendingString:[NSString stringWithFormat:L(@"Ephemeral album: kept on this phone for %@ more"), FGTimeLeft(rest)]];
}

- (NSString *)thumb:(NSDictionary *)c {
	NSString *t = [FGUtil str:c[@"thumbUrl"]];
	return t.length ? t : [FGUtil str:c[@"coverUrl"]];
}

- (NSInteger)collectionView:(UICollectionView *)cv numberOfItemsInSection:(NSInteger)section { return self.content.count; }

- (UICollectionViewCell *)collectionView:(UICollectionView *)cv cellForItemAtIndexPath:(NSIndexPath *)ip {
	UICollectionViewCell *cell = [cv dequeueReusableCellWithReuseIdentifier:@"c" forIndexPath:ip];
	UIImageView *iv = [cell.contentView viewWithTag:7];
	if (!iv) {
		iv = [[UIImageView alloc] initWithFrame:cell.contentView.bounds];
		iv.tag = 7;
		iv.contentMode = UIViewContentModeScaleAspectFill;
		iv.clipsToBounds = YES;
		iv.layer.cornerRadius = 6;
		iv.backgroundColor = [FGTheme surface2];
		iv.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
		[cell.contentView addSubview:iv];
		UILabel *play = [[UILabel alloc] initWithFrame:cell.contentView.bounds];
		play.tag = 8;
		play.text = @"▶";
		play.textAlignment = NSTextAlignmentCenter;
		play.textColor = [UIColor whiteColor];
		play.font = [UIFont systemFontOfSize:28];
		[cell.contentView addSubview:play];
	}
	NSDictionary *c = self.content[ip.item];
	[iv fg_setURL:[self thumb:c] placeholder:nil];
	[cell.contentView viewWithTag:8].hidden = ![[FGUtil str:c[@"contentType"]] hasPrefix:@"video"];
	BOOL on = self.isEditing && [self.picked containsObject:[FGUtil str:c[@"contentId"]]];
	iv.alpha = self.isEditing && !on ? 0.5 : 1;
	iv.layer.borderWidth = on ? 3 : 0;
	iv.layer.borderColor = [FGTheme accent].CGColor;
	return cell;
}

- (void)collectionView:(UICollectionView *)cv didSelectItemAtIndexPath:(NSIndexPath *)ip {
	NSDictionary *c = self.content[ip.item];
	if (self.isEditing) {
		NSString *contentId = [FGUtil str:c[@"contentId"]];
		[self.picked containsObject:contentId] ? [self.picked removeObject:contentId] : [self.picked addObject:contentId];
		[self refreshBar];
		[UIView performWithoutAnimation:^{ [cv reloadItemsAtIndexPaths:@[ip]]; }];
		return;
	}
	if ([[FGUtil str:c[@"contentType"]] hasPrefix:@"video"]) { [self showPhotosFrom:ip.item]; return; }   // swiped with the photos
	if (self.mine) {
		UIAlertController *a = [UIAlertController alertControllerWithTitle:nil message:nil preferredStyle:UIAlertControllerStyleActionSheet];
		[a addAction:[UIAlertAction actionWithTitle:L(@"View") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { [self showPhotosFrom:ip.item]; }]];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Remove from album") style:UIAlertActionStyleDestructive handler:^(UIAlertAction *x) {
			[FGAPI deleteAlbumContent:self.albumId contentId:[FGUtil str:c[@"contentId"]] completion:^(id j, NSInteger s, NSError *e) { [self load]; }];
		}]];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
		[self presentViewController:a animated:YES completion:nil];
		return;
	}
	[self showPhotosFrom:ip.item];
}

// My album, photos and videos, into Photos one after the other.
- (void)saveAll {
	NSArray *items = self.content;
	if (!items.count) return;
	[FGActions confirm:[NSString stringWithFormat:L(@"Save %lu item(s) to Photos?"), (unsigned long)items.count] message:nil button:L(@"Save") from:self action:^{
		[PHPhotoLibrary requestAuthorization:^(PHAuthorizationStatus status) {
			dispatch_async(dispatch_get_main_queue(), ^{
				if (status != PHAuthorizationStatusAuthorized) { [FGUtil alert:self title:L(@"No access to Photos") message:L(@"Allow it in Settings → Privacy → Photos.")]; return; }
				[self save:items from:0 saved:0 title:self.title];
			});
		}];
	}];
}

- (void)save:(NSArray<NSDictionary *> *)items from:(NSUInteger)i saved:(NSUInteger)saved title:(NSString *)title {
	if (i >= items.count) {
		self.title = title;
		[FGUtil alert:self title:[NSString stringWithFormat:L(@"%lu of %lu item(s) saved"), (unsigned long)saved, (unsigned long)items.count] message:nil];
		return;
	}
	self.title = [NSString stringWithFormat:@"%lu / %lu", (unsigned long)i + 1, (unsigned long)items.count];
	NSDictionary *c = items[i];
	BOOL video = [[FGUtil str:c[@"contentType"]] hasPrefix:@"video"];
	NSString *url = [FGUtil str:c[@"url"]];
	if (!url.length) url = [self thumb:c];
	[[FGImageLoader shared] loadData:url completion:^(NSData *data) {
		void (^next)(BOOL) = ^(BOOL ok) { dispatch_async(dispatch_get_main_queue(), ^{ [self save:items from:i + 1 saved:saved + (ok ? 1 : 0) title:title]; }); };
		if (!data) { next(NO); return; }
		NSURL *file = nil;
		if (video) {
			file = [NSURL fileURLWithPath:[NSTemporaryDirectory() stringByAppendingPathComponent:[NSString stringWithFormat:@"fg-%@.mp4", [FGUtil uuid]]]];
			if (![data writeToURL:file atomically:YES]) { next(NO); return; }
		}
		[[PHPhotoLibrary sharedPhotoLibrary] performChanges:^{
			PHAssetCreationRequest *req = [PHAssetCreationRequest creationRequestForAsset];
			if (video) [req addResourceWithType:PHAssetResourceTypeVideo fileURL:file options:nil];
			else [req addResourceWithType:PHAssetResourceTypePhoto data:data options:nil];
		} completionHandler:^(BOOL success, NSError *error) {
			if (file) [[NSFileManager defaultManager] removeItemAtURL:file error:nil];
			next(success);
		}];
	}];
}

// Photos and videos in one row, swiped from one to the next.
- (void)showPhotosFrom:(NSInteger)index {
	NSMutableArray *urls = [NSMutableArray array], *videos = [NSMutableArray array];
	for (NSDictionary *c in self.content) {
		BOOL video = [[FGUtil str:c[@"contentType"]] hasPrefix:@"video"];
		NSString *url = [FGUtil str:c[@"url"]];
		[urls addObject:video || !url.length ? [self thumb:c] : url];
		[videos addObject:video ? url : @""];
	}
	// Saving only for my own albums; someone else's album stays in the app.
	FGPhotoViewer *viewer = [[FGPhotoViewer alloc] initWithURLs:urls index:index allowSave:self.mine];
	viewer.videos = videos;
	[self presentViewController:viewer animated:YES completion:nil];
}

- (UIViewController *)documentInteractionControllerViewControllerForPreview:(UIDocumentInteractionController *)controller { return self; }

- (void)add {
	[FGLibraryPicker presentFrom:self limit:FGMaxPhotos completion:^(NSArray<NSData *> *jpegs) { [self upload:jpegs]; }];
}

// One after the other, so the photos keep their order.
- (void)upload:(NSArray<NSData *> *)jpegs {
	if (!jpegs.count) { self.navigationItem.prompt = nil; [self load]; return; }
	self.navigationItem.prompt = [NSString stringWithFormat:L(@"Uploading… %lu left"), (unsigned long)jpegs.count];
	[FGAPI addImage:jpegs.firstObject toAlbum:self.albumId completion:^(id j, NSInteger s, NSError *e) {
		if (e) {
			self.navigationItem.prompt = nil;
			[FGUtil alert:self title:L(@"Upload failed") message:e.localizedDescription];
			[self load];
			return;
		}
		[self upload:[jpegs subarrayWithRange:NSMakeRange(1, jpegs.count - 1)]];
	}];
}

@end

#pragma mark - Photo and video viewers

// White text on a dark rounded label: readable on any photo or video.
// A 44 pt round button on a dark disc, a glyph or an icon: the close and save buttons of the viewers, as on Android.
static UIButton *FGRound(NSString *glyph, NSString *icon, NSString *label) {
	UIButton *b = [UIButton buttonWithType:UIButtonTypeCustom];
	b.translatesAutoresizingMaskIntoConstraints = NO;
	if (icon) { [b setImage:[FGIcons named:icon color:[UIColor whiteColor]] forState:UIControlStateNormal]; b.imageView.contentMode = UIViewContentModeScaleAspectFit; b.imageEdgeInsets = UIEdgeInsetsMake(11, 11, 11, 11); }
	else { [b setTitle:glyph forState:UIControlStateNormal]; [b setTitleColor:[UIColor whiteColor] forState:UIControlStateNormal]; b.titleLabel.font = [UIFont systemFontOfSize:20 weight:UIFontWeightBold]; }
	b.backgroundColor = [UIColor colorWithWhite:0 alpha:0.6];
	b.layer.cornerRadius = 22;
	b.clipsToBounds = YES;
	b.accessibilityLabel = label;
	[b.widthAnchor constraintEqualToConstant:44].active = YES;
	[b.heightAnchor constraintEqualToConstant:44].active = YES;
	return b;
}

static UIButton *FGPill(NSString *title, UIColor *color) {
	UIButton *b = [UIButton buttonWithType:UIButtonTypeCustom];
	b.translatesAutoresizingMaskIntoConstraints = NO;
	[b setTitle:title forState:UIControlStateNormal];
	[b setTitleColor:color forState:UIControlStateNormal];
	[b setTitleColor:[UIColor colorWithWhite:0.6 alpha:1] forState:UIControlStateHighlighted];
	b.titleLabel.font = [UIFont systemFontOfSize:15 weight:UIFontWeightMedium];
	b.contentEdgeInsets = UIEdgeInsetsMake(0, 14, 0, 14);
	b.backgroundColor = [UIColor colorWithWhite:0 alpha:0.6];
	b.layer.cornerRadius = 16;
	b.clipsToBounds = YES;
	[b.heightAnchor constraintEqualToConstant:32].active = YES;
	return b;
}

@interface FGPhotoViewer () <UIScrollViewDelegate>
@property (nonatomic, strong) UIImage *image;
@property (nonatomic, strong) NSArray<NSString *> *urls;
@property (nonatomic) NSInteger index;
@property (nonatomic) BOOL allowSave;
@property (nonatomic) BOOL asking;
@property (nonatomic) CGSize laidOut;
@property (nonatomic, strong) UIScrollView *pages;
@property (nonatomic, strong) UIButton *count;
@property (nonatomic, strong) NSMutableArray<UIView *> *chrome;
@property (nonatomic) BOOL chromeHidden;
@property (nonatomic, strong) NSMutableDictionary<NSNumber *, UIScrollView *> *zooms;   // only the photo shown and its neighbours
@end

@implementation FGPhotoViewer

- (instancetype)initWithURLs:(NSArray<NSString *> *)urls index:(NSInteger)index allowSave:(BOOL)allowSave {
	if ((self = [super init])) {
		_urls = urls;
		_index = index;
		_allowSave = allowSave;
		self.modalPresentationStyle = UIModalPresentationFullScreen;
	}
	return self;
}

- (instancetype)initWithImage:(UIImage *)image {
	if ((self = [self initWithURLs:@[@""] index:0 allowSave:NO])) _image = image;
	return self;
}

- (BOOL)prefersStatusBarHidden { return YES; }

- (UIButton *)chromed:(UIButton *)b action:(SEL)action {
	[b addTarget:self action:action forControlEvents:UIControlEventTouchUpInside];
	[self.view addSubview:b];
	[self.chrome addObject:b];
	return b;
}

- (UIButton *)pill:(NSString *)title color:(UIColor *)color action:(SEL)action {
	UIButton *b = FGPill(title, color);
	if (action) [b addTarget:self action:action forControlEvents:UIControlEventTouchUpInside];
	else b.userInteractionEnabled = NO;
	[self.view addSubview:b];
	[self.chrome addObject:b];
	return b;
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.view.backgroundColor = [UIColor blackColor];
	self.zooms = [NSMutableDictionary dictionary];
	self.chrome = [NSMutableArray array];
	self.pages = [[UIScrollView alloc] initWithFrame:self.view.bounds];
	self.pages.pagingEnabled = YES;
	self.pages.showsHorizontalScrollIndicator = NO;
	self.pages.contentInsetAdjustmentBehavior = UIScrollViewContentInsetAdjustmentNever;
	self.pages.delegate = self;
	[self.view addSubview:self.pages];

	UILayoutGuide *safe = self.view.safeAreaLayoutGuide;
	// Same bar as on Android: close on the left, the counter in the middle, the save icon on the right.
	UIButton *close = [self chromed:FGRound(@"✕", nil, L(@"Close")) action:@selector(close)];
	[NSLayoutConstraint activateConstraints:@[[close.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor constant:10], [close.topAnchor constraintEqualToAnchor:safe.topAnchor constant:10]]];
	if (self.allowSave) {
		UIButton *save = [self chromed:FGRound(nil, @"download", L(@"Save")) action:@selector(save)];
		[NSLayoutConstraint activateConstraints:@[[save.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor constant:-10], [save.centerYAnchor constraintEqualToAnchor:close.centerYAnchor]]];
	}
	self.count = [self pill:@"" color:[UIColor whiteColor] action:nil];
	[NSLayoutConstraint activateConstraints:@[[self.count.centerXAnchor constraintEqualToAnchor:self.view.centerXAnchor], [self.count.centerYAnchor constraintEqualToAnchor:close.centerYAnchor]]];

	// One tap hides the buttons, another one shows them again.
	[self.view addGestureRecognizer:[[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(toggleChrome)]];
	UISwipeGestureRecognizer *down = [[UISwipeGestureRecognizer alloc] initWithTarget:self action:@selector(close)];
	down.direction = UISwipeGestureRecognizerDirectionDown;
	[self.view addGestureRecognizer:down];
}

- (void)toggleChrome {
	self.chromeHidden = !self.chromeHidden;
	[UIView animateWithDuration:0.2 animations:^{ for (UIView *v in self.chrome) v.alpha = self.chromeHidden ? 0 : 1; }];
}

- (void)viewDidLayoutSubviews {
	[super viewDidLayoutSubviews];
	if (CGSizeEqualToSize(self.laidOut, self.view.bounds.size)) return;
	self.laidOut = self.view.bounds.size;
	[self rebuild];
}

// Lays the pages out again around the photo shown (first display, or older photos put before it).
- (void)rebuild {
	CGSize s = self.view.bounds.size;
	for (UIScrollView *z in self.zooms.allValues) [z removeFromSuperview];
	[self.zooms removeAllObjects];
	NSInteger now = self.index;
	self.pages.delegate = nil;
	self.pages.frame = self.view.bounds;
	self.pages.contentSize = CGSizeMake(s.width * self.urls.count, s.height);
	self.pages.contentOffset = CGPointMake(now * s.width, 0);
	self.pages.delegate = self;
	[self show:now];
}

- (void)show:(NSInteger)index {
	self.index = index;
	CGSize s = self.pages.bounds.size;
	for (NSNumber *n in self.zooms.allKeys) {
		if (labs(n.integerValue - index) > 1) { [self.zooms[n] removeFromSuperview]; [self.zooms removeObjectForKey:n]; }
		else if (n.integerValue != index) self.zooms[n].zoomScale = 1;
	}
	for (NSInteger i = MAX(0, index - 1); i <= MIN((NSInteger)self.urls.count - 1, index + 1); i++) {
		if (self.zooms[@(i)]) continue;
		UIScrollView *z = [[UIScrollView alloc] initWithFrame:CGRectMake(i * s.width, 0, s.width, s.height)];
		z.contentInsetAdjustmentBehavior = UIScrollViewContentInsetAdjustmentNever;
		z.minimumZoomScale = 1;
		z.maximumZoomScale = 4;
		z.delegate = self;
		UIImageView *iv = [[UIImageView alloc] initWithFrame:z.bounds];
		iv.contentMode = UIViewContentModeScaleAspectFit;
		iv.tag = 1;
		if (self.image) iv.image = self.image;
		else [iv fg_setURL:self.urls[i] placeholder:nil];
		[z addSubview:iv];
		// A video among the photos (album): its picture with a play button, the player on a tap.
		if (i < (NSInteger)self.videos.count && self.videos[i].length) {
			z.maximumZoomScale = 1;
			UIButton *play = [UIButton buttonWithType:UIButtonTypeCustom];
			[play setTitle:@"▶" forState:UIControlStateNormal];
			play.titleLabel.font = [UIFont systemFontOfSize:34];
			play.backgroundColor = [UIColor colorWithWhite:0 alpha:0.6];
			play.layer.cornerRadius = 36;
			play.frame = CGRectMake(s.width / 2 - 36, s.height / 2 - 36, 72, 72);
			play.tag = i;
			play.accessibilityLabel = L(@"Play");
			[play addTarget:self action:@selector(playVideo:) forControlEvents:UIControlEventTouchUpInside];
			[z addSubview:play];
		}
		[self.pages addSubview:z];
		self.zooms[@(i)] = z;
	}
	[self.count setTitle:[NSString stringWithFormat:@"%ld / %lu", (long)index + 1, (unsigned long)self.urls.count] forState:UIControlStateNormal];
	self.count.hidden = self.urls.count < 2;
	if (index <= 1) [self askOlder];
}

- (void)playVideo:(UIButton *)b {
	NSString *url = b.tag < (NSInteger)self.videos.count ? self.videos[b.tag] : @"";
	if (!url.length) return;
	[self presentViewController:[[FGVideoViewer alloc] initWithLoader:^(void (^done)(NSURL *)) {
		[[FGImageLoader shared] loadData:url completion:^(NSData *data) {
			NSString *path = [NSTemporaryDirectory() stringByAppendingPathComponent:[NSString stringWithFormat:@"fg-%@.mp4", [FGUtil uuid]]];
			done(data && [data writeToFile:path atomically:YES] ? [NSURL fileURLWithPath:path] : nil);
		}];
	} allowShare:self.allowSave] animated:YES completion:nil];
}

- (void)askOlder {
	if (!self.older || self.asking) return;
	self.asking = YES;
	__weak typeof(self) weak = self;
	self.older(^(NSArray<NSString *> *urls) {
		FGPhotoViewer *me = weak;
		if (!me) return;
		if (!urls.count) { me.older = nil; me.asking = NO; return; }
		[me putBefore:urls];
	});
}

// Never under a moving finger: the page would jump.
- (void)putBefore:(NSArray<NSString *> *)urls {
	if (self.pages.dragging || self.pages.decelerating || self.zooms[@(self.index)].zoomScale > 1) {
		__weak typeof(self) weak = self;
		dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (int64_t)(0.3 * NSEC_PER_SEC)), dispatch_get_main_queue(), ^{ [weak putBefore:urls]; });
		return;
	}
	self.asking = NO;
	self.urls = [urls arrayByAddingObjectsFromArray:self.urls];
	if (self.videos.count) {
		NSMutableArray *none = [NSMutableArray array];
		for (NSUInteger k = 0; k < urls.count; k++) [none addObject:@""];
		self.videos = [none arrayByAddingObjectsFromArray:self.videos];
	}
	self.index += urls.count;
	if (self.laidOut.width > 0) [self rebuild];
}

- (void)scrollViewDidScroll:(UIScrollView *)scrollView {
	if (scrollView != self.pages || self.pages.bounds.size.width < 1) return;
	NSInteger i = (NSInteger)round(scrollView.contentOffset.x / self.pages.bounds.size.width);
	i = MAX(0, MIN((NSInteger)self.urls.count - 1, i));
	if (i != self.index) [self show:i];
}

- (UIView *)viewForZoomingInScrollView:(UIScrollView *)scrollView { return scrollView == self.pages ? nil : [scrollView viewWithTag:1]; }

- (void)close { [self dismissViewControllerAnimated:YES completion:nil]; }

- (void)save {
	NSInteger i = self.index;
	if (i < 0 || i >= (NSInteger)self.urls.count) return;
	[[FGImageLoader shared] loadData:self.urls[i] completion:^(NSData *data) {
		dispatch_async(dispatch_get_main_queue(), ^{
			if (!data) { [FGUtil alert:self title:L(@"Could not load the photo") message:nil]; return; }
			[PHPhotoLibrary requestAuthorization:^(PHAuthorizationStatus status) {
				if (status != PHAuthorizationStatusAuthorized) {
					dispatch_async(dispatch_get_main_queue(), ^{ [FGUtil alert:self title:L(@"No access to Photos") message:L(@"Allow it in Settings → Privacy → Photos.")]; });
					return;
				}
				[[PHPhotoLibrary sharedPhotoLibrary] performChanges:^{
					PHAssetCreationRequest *req = [PHAssetCreationRequest creationRequestForAsset];
					[req addResourceWithType:PHAssetResourceTypePhoto data:data options:nil];
				} completionHandler:^(BOOL success, NSError *error) {
					dispatch_async(dispatch_get_main_queue(), ^{
						[FGUtil alert:self title:success ? L(@"Saved to Photos") : L(@"Not saved") message:error.localizedDescription];
					});
				}];
			}];
		});
	}];
}

@end

#pragma mark - Choosing a sound

@interface FGSoundPickerViewController ()
@property (nonatomic, copy) NSString *role;
@property (nonatomic, strong) NSArray<NSArray<NSString *> *> *choices;
@end

@implementation FGSoundPickerViewController

- (instancetype)initWithRole:(NSString *)role {
	if ((self = [super initWithStyle:UITableViewStyleGrouped])) {
		_role = [role copy];
		self.title = L((@{@"sent": @"Sound when sending", @"received": @"Sound when receiving", @"ring": @"Call ringtone"}[role]));
	}
	return self;
}

- (void)viewWillDisappear:(BOOL)animated {
	[super viewWillDisappear:animated];
	[FGSounds stopPreview];
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.tableView.backgroundColor = [FGTheme background];
	self.choices = [FGSounds choicesFor:self.role];
}

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return self.choices.count; }

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section {
	return L(@"Tap to hear a sound. They are iOS's own sounds, read on this iPhone, and Free Grind's.");
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)ip {
	UITableViewCell *cell = FGCell(UITableViewCellStyleDefault);
	NSArray *c = self.choices[ip.row];
	cell.textLabel.text = L(c[1]);
	cell.tintColor = [FGTheme accent];
	cell.accessoryType = [L(c[1]) isEqualToString:[FGSounds nameFor:self.role]] ? UITableViewCellAccessoryCheckmark : UITableViewCellAccessoryNone;
	return cell;
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)ip {
	[tableView deselectRowAtIndexPath:ip animated:YES];
	NSString *key = self.choices[ip.row][0];
	[FGSounds choose:key for:self.role];
	[FGSounds preview:key];
	[tableView reloadData];
}

@end

#pragma mark - Video viewer

@interface FGVideoViewer ()
@property (nonatomic, copy) void (^loader)(void (^)(NSURL *));
@property (nonatomic) BOOL allowShare;
@property (nonatomic, strong) AVPlayerViewController *player;
@property (nonatomic, strong) UIActivityIndicatorView *spinner;
@property (nonatomic, strong) UILabel *note;
@property (nonatomic, strong) UIButton *share;
@property (nonatomic, strong) NSURL *file;
@end

@implementation FGVideoViewer

- (instancetype)initWithLoader:(void (^)(void (^)(NSURL *)))loader allowShare:(BOOL)allowShare {
	if ((self = [super init])) {
		_loader = [loader copy];
		_allowShare = allowShare;
		self.modalPresentationStyle = UIModalPresentationFullScreen;
	}
	return self;
}

- (void)dealloc { if (self.file) [[NSFileManager defaultManager] removeItemAtURL:self.file error:nil]; }

- (UIStatusBarStyle)preferredStatusBarStyle { return UIStatusBarStyleLightContent; }

- (void)viewDidLoad {
	[super viewDidLoad];
	self.view.backgroundColor = [UIColor blackColor];
	UILayoutGuide *safe = self.view.safeAreaLayoutGuide;
	// The buttons stay above the picture: nothing covers the player's own controls.
	self.player = [AVPlayerViewController new];
	[self addChildViewController:self.player];
	self.player.view.translatesAutoresizingMaskIntoConstraints = NO;
	self.player.view.backgroundColor = [UIColor blackColor];
	[self.view addSubview:self.player.view];
	[self.player didMoveToParentViewController:self];
	UIButton *close = FGRound(@"✕", nil, L(@"Close"));
	[close addTarget:self action:@selector(close) forControlEvents:UIControlEventTouchUpInside];
	self.share = FGRound(nil, @"download", L(@"Save"));
	[self.share addTarget:self action:@selector(saveFile) forControlEvents:UIControlEventTouchUpInside];
	self.share.hidden = YES;
	self.spinner = [[UIActivityIndicatorView alloc] initWithActivityIndicatorStyle:UIActivityIndicatorViewStyleWhiteLarge];
	self.spinner.translatesAutoresizingMaskIntoConstraints = NO;
	[self.spinner startAnimating];
	self.note = [FGTheme label:15 weight:UIFontWeightRegular color:[UIColor whiteColor]];
	self.note.textAlignment = NSTextAlignmentCenter;
	self.note.numberOfLines = 0;
	self.note.text = L(@"Loading…");
	for (UIView *v in @[close, self.share, self.spinner, self.note]) [self.view addSubview:v];
	[NSLayoutConstraint activateConstraints:@[
		[close.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor constant:10], [close.topAnchor constraintEqualToAnchor:safe.topAnchor constant:10],
		[self.share.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor constant:-10], [self.share.topAnchor constraintEqualToAnchor:safe.topAnchor constant:10],
		[self.player.view.topAnchor constraintEqualToAnchor:close.bottomAnchor constant:10], [self.player.view.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor],
		[self.player.view.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor], [self.player.view.bottomAnchor constraintEqualToAnchor:self.view.bottomAnchor],
		[self.spinner.centerXAnchor constraintEqualToAnchor:self.view.centerXAnchor], [self.spinner.centerYAnchor constraintEqualToAnchor:self.view.centerYAnchor],
		[self.note.topAnchor constraintEqualToAnchor:self.spinner.bottomAnchor constant:12],
		[self.note.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor constant:30], [self.note.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor constant:-30]]];
	__weak typeof(self) weak = self;
	self.loader(^(NSURL *file) { dispatch_async(dispatch_get_main_queue(), ^{ [weak loaded:file]; }); });
}

- (void)loaded:(NSURL *)file {
	[self.spinner stopAnimating];
	if (!file) { self.note.text = L(@"Could not load the media"); return; }
	self.note.hidden = YES;
	self.file = file;
	self.player.player = [AVPlayer playerWithURL:file];
	[self.player.player play];
	self.share.hidden = !self.allowShare;
}

- (void)close {
	[self.player.player pause];
	[self dismissViewControllerAnimated:YES completion:nil];
}

// Straight into Photos, as on Android.
- (void)saveFile {
	NSURL *file = self.file;
	if (!file) return;
	[PHPhotoLibrary requestAuthorization:^(PHAuthorizationStatus status) {
		if (status != PHAuthorizationStatusAuthorized) {
			dispatch_async(dispatch_get_main_queue(), ^{ [FGUtil alert:self title:L(@"No access to Photos") message:L(@"Allow it in Settings → Privacy → Photos.")]; });
			return;
		}
		[[PHPhotoLibrary sharedPhotoLibrary] performChanges:^{
			[[PHAssetCreationRequest creationRequestForAsset] addResourceWithType:PHAssetResourceTypeVideo fileURL:file options:nil];
		} completionHandler:^(BOOL success, NSError *error) {
			dispatch_async(dispatch_get_main_queue(), ^{ [FGUtil alert:self title:success ? L(@"Saved to Photos") : L(@"Could not save") message:error.localizedDescription]; });
		}];
	}];
}

@end

#pragma mark - App icon

@implementation FGAppIconViewController

// Alternate icon name, label. The first is the original; "Discreet" is this
// app's own; the others come from Open Grind (credits in the README).
+ (NSArray<NSArray<NSString *> *> *)icons {
	return @[@[@"", @"Free Grind"], @[@"Discreet", @"Discreet"],
		@[@"disguise-open-back-door", @"Open Back Door"],
		@[@"disguise-navigaitor", @"Navigaitor"],
		@[@"disguise-papizza", @"papizza"],
		@[@"disguise-hook-app", @"Hook App"],
		@[@"disguise-bus-sy", @"Bus.sy"],
		@[@"disguise-food-amarelo", @"Food Amarelo"],
		@[@"disguise-kvirchat", @"KVirChat"],
		@[@"disguise-vibrogym", @"VibroGym"],
		@[@"disguise-taps24", @"Taps24"],
		@[@"disguise-sosim-settings", @"soSim settings"],
		@[@"disguise-cogsoccer", @"CogSoccer"],
		@[@"disguise-cornball", @"Cornball"],
		@[@"disguise-peaches-online", @"Peaches Online"],
		@[@"disguise-myeggplants", @"MyEggplants"],
		@[@"disguise-picdictionary", @"PicDictionary"],
		@[@"disguise-hayman", @"HayMan"],
		@[@"disguise-pasact", @"PASACT"],
		@[@"disguise-blow-today", @"Blow Today"],
		@[@"disguise-greener", @"Greener"],
		@[@"disguise-catfishers", @"CatFishers"],
		@[@"disguise-bible", @"Bible"],
		@[@"disguise-grindle", @"grindle"]];
}

+ (NSString *)currentName {
	NSString *now = [UIApplication sharedApplication].alternateIconName ?: @"";
	for (NSArray *i in [self icons]) if ([i[0] isEqualToString:now]) return L(i[1]);
	return @"";
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = L(@"App icon");
	self.collectionView.backgroundColor = [FGTheme background];
	self.collectionView.alwaysBounceVertical = YES;
	[self.collectionView registerClass:[UICollectionViewCell class] forCellWithReuseIdentifier:@"i"];
	[self.collectionView registerClass:[UICollectionReusableView class] forSupplementaryViewOfKind:UICollectionElementKindSectionHeader withReuseIdentifier:@"h"];
	UICollectionViewFlowLayout *layout = (UICollectionViewFlowLayout *)self.collectionViewLayout;
	layout.itemSize = CGSizeMake(floor(([UIScreen mainScreen].bounds.size.width - 32) / 4), 98);
	layout.minimumInteritemSpacing = 0;
	layout.minimumLineSpacing = 10;
	layout.sectionInset = UIEdgeInsetsMake(8, 16, 20, 16);
	layout.headerReferenceSize = CGSizeMake(100, 54);
}

- (UICollectionReusableView *)collectionView:(UICollectionView *)cv viewForSupplementaryElementOfKind:(NSString *)kind atIndexPath:(NSIndexPath *)ip {
	UICollectionReusableView *v = [cv dequeueReusableSupplementaryViewOfKind:kind withReuseIdentifier:@"h" forIndexPath:ip];
	UILabel *l = [v viewWithTag:5];
	if (!l) {
		l = [[UILabel alloc] initWithFrame:CGRectMake(16, 6, cv.bounds.size.width - 32, 44)];
		l.tag = 5;
		l.numberOfLines = 0;
		l.font = [UIFont systemFontOfSize:13];
		l.textColor = [FGTheme muted];
		[v addSubview:l];
	}
	l.text = L(@"iOS only lets an app change its picture: the name under the icon stays Free Grind.");
	return v;
}

- (NSInteger)collectionView:(UICollectionView *)cv numberOfItemsInSection:(NSInteger)section { return [FGAppIconViewController icons].count; }

- (UICollectionViewCell *)collectionView:(UICollectionView *)cv cellForItemAtIndexPath:(NSIndexPath *)ip {
	UICollectionViewCell *cell = [cv dequeueReusableCellWithReuseIdentifier:@"i" forIndexPath:ip];
	UIImageView *iv = [cell.contentView viewWithTag:7];
	UILabel *l = [cell.contentView viewWithTag:8];
	CGFloat w = cell.contentView.bounds.size.width;
	if (!iv) {
		iv = [[UIImageView alloc] initWithFrame:CGRectMake((w - 60) / 2, 4, 60, 60)];
		iv.tag = 7;
		iv.layer.cornerRadius = 13.5;
		iv.clipsToBounds = YES;
		[cell.contentView addSubview:iv];
		l = [[UILabel alloc] initWithFrame:CGRectMake(1, 68, w - 2, 28)];
		l.tag = 8;
		l.numberOfLines = 2;
		l.font = [UIFont systemFontOfSize:11];
		l.textAlignment = NSTextAlignmentCenter;
		[cell.contentView addSubview:l];
	}
	NSArray *icon = [FGAppIconViewController icons][ip.item];
	NSString *file = [icon[0] length] == 0 ? @"AppIcon60x60" : [icon[0] isEqualToString:@"Discreet"] ? @"Discreet60x60" : icon[0];
	iv.image = [UIImage imageNamed:file];
	BOOL on = [icon[0] isEqualToString:[UIApplication sharedApplication].alternateIconName ?: @""];
	iv.layer.borderWidth = on ? 3 : 0;
	iv.layer.borderColor = [FGTheme accent].CGColor;
	l.text = L(icon[1]);
	l.textColor = on ? [FGTheme accent] : [FGTheme muted];
	return cell;
}

- (void)collectionView:(UICollectionView *)cv didSelectItemAtIndexPath:(NSIndexPath *)ip {
	NSString *name = [FGAppIconViewController icons][ip.item][0];
	[[UIApplication sharedApplication] setAlternateIconName:name.length ? name : nil completionHandler:^(NSError *error) {
		dispatch_async(dispatch_get_main_queue(), ^{
			if (error) [FGUtil alert:self title:L(@"Icon not changed") message:[NSString stringWithFormat:@"%@\n(%@ %ld)", error.localizedDescription, error.domain, (long)error.code]];
			[cv reloadData];
		});
	}];
}

@end

#pragma mark - Change password or email

@interface FGCredentialsViewController ()
@property (nonatomic) BOOL forEmail;
@property (nonatomic, strong) NSArray<UITextField *> *fields;
@end

@implementation FGCredentialsViewController

- (instancetype)initForEmail:(BOOL)email {
	if ((self = [super initWithStyle:UITableViewStyleGrouped])) _forEmail = email;
	return self;
}

- (UITextField *)field:(NSString *)placeholder secret:(BOOL)secret {
	UITextField *f = [FGTheme field:placeholder];
	f.translatesAutoresizingMaskIntoConstraints = YES;
	f.secureTextEntry = secret;
	f.autocorrectionType = UITextAutocorrectionTypeNo;
	f.autocapitalizationType = UITextAutocapitalizationTypeNone;
	if (!secret) f.keyboardType = UIKeyboardTypeEmailAddress;
	return f;
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = self.forEmail ? L(@"Change email") : L(@"Change password");
	self.tableView.backgroundColor = [FGTheme background];
	self.tableView.rowHeight = 56;
	self.tableView.separatorStyle = UITableViewCellSeparatorStyleNone;
	self.fields = self.forEmail
		? @[[self field:L(@"New email") secret:NO], [self field:L(@"Password") secret:YES]]
		: @[[self field:L(@"Email of the account") secret:NO], [self field:L(@"Current password") secret:YES], [self field:L(@"New password") secret:YES], [self field:L(@"New password again") secret:YES]];
	self.navigationItem.rightBarButtonItem = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemSave target:self action:@selector(save)];
}

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return self.fields.count; }

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section {
	return L(@"For accounts that sign in with an email and a password. An account opened with Google, Apple or Facebook has no Grindr password.");
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)ip {
	UITableViewCell *cell = [[UITableViewCell alloc] initWithStyle:UITableViewCellStyleDefault reuseIdentifier:nil];
	cell.backgroundColor = [UIColor clearColor];
	cell.selectionStyle = UITableViewCellSelectionStyleNone;
	UITextField *f = self.fields[ip.row];
	f.frame = CGRectInset(cell.contentView.bounds, 14, 0);
	f.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
	cell.contentView.layoutMargins = UIEdgeInsetsZero;
	[cell.contentView addSubview:f];
	return cell;
}

- (void)save {
	for (UITextField *f in self.fields) if (!f.text.length) { [f becomeFirstResponder]; return; }
	NSString *email = [self.fields[0].text stringByTrimmingCharactersInSet:[NSCharacterSet whitespaceCharacterSet]];
	NSString *next = self.forEmail ? self.fields[1].text : self.fields[2].text;
	if (!self.forEmail && ![next isEqualToString:self.fields[3].text]) { [FGUtil alert:self title:L(@"The two new passwords differ") message:nil]; return; }
	[self.view endEditing:YES];
	UIBarButtonItem *button = self.navigationItem.rightBarButtonItem;
	button.enabled = NO;
	FGJSONBlock done = ^(id json, NSInteger status, NSError *e) {
		if (e) { button.enabled = YES; [FGUtil alert:self title:L(@"Not saved") message:e.localizedDescription]; return; }
		// Sign in again so this iPhone keeps a valid session.
		[[FGCore shared] signInEmail:email password:next completion:^(NSDictionary *result) {
			button.enabled = YES;
			UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Saved")
				message:FGFlag(result[@"ok"]) ? nil : L(@"The change is done. If the app stops responding, sign out and sign in again.") preferredStyle:UIAlertControllerStyleAlert];
			[a addAction:[UIAlertAction actionWithTitle:L(@"OK") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { [self.navigationController popViewControllerAnimated:YES]; }]];
			[self presentViewController:a animated:YES completion:nil];
		}];
	};
	if (self.forEmail) [FGAPI changeEmail:email password:next completion:done];
	else [FGAPI changePassword:self.fields[1].text to:next completion:done];
}

@end

#pragma mark - New versions

// New versions on GitHub: checked by hand in Me, and by itself at most once a day (at opening, and
// with the periodic background check, which notifies) unless turned off in Me. The .ipa goes straight
// to TrollStore when it is there; otherwise it is downloaded and offered to Filza or another app.
@implementation FGUpdates

static NSString *const FGReleaseAPI = @"https://api.github.com/repos/1992Ade/freegrindretro/releases/latest";
static NSString *const FGReleasePage = @"https://github.com/1992Ade/freegrindretro/releases/latest";

+ (NSString *)current { return [[NSBundle mainBundle] objectForInfoDictionaryKey:@"CFBundleShortVersionString"] ?: @"0"; }

// "1.10.0" is newer than "1.9.2".
+ (BOOL)version:(NSString *)a newerThan:(NSString *)b {
	NSArray *x = [a componentsSeparatedByCharactersInSet:[NSCharacterSet characterSetWithCharactersInString:@".-"]];
	NSArray *y = [b componentsSeparatedByCharactersInSet:[NSCharacterSet characterSetWithCharactersInString:@".-"]];
	for (NSUInteger i = 0; i < MAX(x.count, y.count); i++) {
		NSInteger p = i < x.count ? [x[i] integerValue] : 0, q = i < y.count ? [y[i] integerValue] : 0;
		if (p != q) return p > q;
	}
	return NO;
}

// {version, ipa (download address, may be nil)} or nil.
+ (void)fetch:(void (^)(NSDictionary *_Nullable release))done {
	NSMutableURLRequest *req = [NSMutableURLRequest requestWithURL:[NSURL URLWithString:FGReleaseAPI]];
	req.timeoutInterval = 15;
	[[[NSURLSession sharedSession] dataTaskWithRequest:req completionHandler:^(NSData *data, NSURLResponse *r, NSError *e) {
		NSDictionary *json = data ? [NSJSONSerialization JSONObjectWithData:data options:0 error:nil] : nil;
		NSString *version = [[FGUtil str:json[@"tag_name"]] stringByReplacingOccurrencesOfString:@"v" withString:@"" options:NSAnchoredSearch range:NSMakeRange(0, [FGUtil str:json[@"tag_name"]].length)];
		NSString *ipa = nil;
		for (NSDictionary *asset in FGDicts(json[@"assets"])) if ([[FGUtil str:asset[@"name"]] hasSuffix:@".ipa"]) ipa = [FGUtil str:asset[@"browser_download_url"]];
		dispatch_async(dispatch_get_main_queue(), ^{ done(version.length ? @{@"version": version, @"ipa": ipa ?: @""} : nil); });
	}] resume];
}

+ (void)checkFrom:(UIViewController *)vc {
	[self fetch:^(NSDictionary *release) {
		if (!release) { [FGUtil alert:vc title:L(@"Could not check") message:nil]; return; }
		if (![self version:release[@"version"] newerThan:[self current]]) {
			[FGUtil alert:vc title:L(@"Up to date") message:[NSString stringWithFormat:L(@"Version %@"), [self current]]];
			return;
		}
		[self offer:release from:vc];
	}];
}

+ (void)offer:(NSDictionary *)release from:(UIViewController *)vc {
	[[NSUserDefaults standardUserDefaults] setObject:release[@"version"] forKey:@"fg.updates.offered"];
	NSString *ipa = release[@"ipa"];
	NSURL *troll = ipa.length ? [NSURL URLWithString:[@"apple-magnifier://install?url=" stringByAppendingString:[ipa stringByAddingPercentEncodingWithAllowedCharacters:[NSCharacterSet alphanumericCharacterSet]]]] : nil;
	BOOL trollStore = troll && [[UIApplication sharedApplication] canOpenURL:troll];
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Update available")
		message:[NSString stringWithFormat:L(@"Version %@ is available (you have %@)."), release[@"version"], [self current]] preferredStyle:UIAlertControllerStyleAlert];
	if (trollStore) [a addAction:[UIAlertAction actionWithTitle:L(@"Install with TrollStore") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
		[[UIApplication sharedApplication] openURL:troll options:@{} completionHandler:nil];
	}]];
	if (ipa.length) [a addAction:[UIAlertAction actionWithTitle:L(@"Download the .ipa") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { [self download:ipa from:vc]; }]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Open release") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
		[[UIApplication sharedApplication] openURL:[NSURL URLWithString:FGReleasePage] options:@{} completionHandler:nil];
	}]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Later") style:UIAlertActionStyleCancel handler:nil]];
	[vc presentViewController:a animated:YES completion:nil];
}

// Jailbreak + AppSync: the file, offered to Filza (or any app that installs it).
+ (void)download:(NSString *)ipa from:(UIViewController *)vc {
	[FGUtil alert:vc title:L(@"Downloading…") message:nil];
	[[[NSURLSession sharedSession] downloadTaskWithURL:[NSURL URLWithString:ipa] completionHandler:^(NSURL *tmp, NSURLResponse *r, NSError *e) {
		NSURL *file = tmp ? [NSURL fileURLWithPath:[NSTemporaryDirectory() stringByAppendingPathComponent:r.suggestedFilename ?: @"FreeGrindRetro.ipa"]] : nil;
		if (file) { [[NSFileManager defaultManager] removeItemAtURL:file error:nil]; [[NSFileManager defaultManager] moveItemAtURL:tmp toURL:file error:nil]; }
		// A download cut short gave an incomplete file, refused when installing: its size is checked.
		long long got = file ? [[[NSFileManager defaultManager] attributesOfItemAtPath:file.path error:nil] fileSize] : 0;
		if (file && (got <= 0 || (r.expectedContentLength > 0 && got != r.expectedContentLength))) {
			[[NSFileManager defaultManager] removeItemAtURL:file error:nil];
			file = nil;
			if (!e) e = [NSError errorWithDomain:@"FG" code:1 userInfo:@{NSLocalizedDescriptionKey: L(@"The file arrived incomplete. Try again in a moment.")}];
		}
		dispatch_async(dispatch_get_main_queue(), ^{
			[vc dismissViewControllerAnimated:YES completion:^{
				if (!file || e) { [FGUtil alert:vc title:L(@"Could not download the update") message:e.localizedDescription]; return; }
				UIActivityViewController *share = [[UIActivityViewController alloc] initWithActivityItems:@[file] applicationActivities:nil];
				share.popoverPresentationController.sourceView = vc.view;
				share.popoverPresentationController.sourceRect = CGRectMake(CGRectGetMidX(vc.view.bounds), CGRectGetMidY(vc.view.bounds), 1, 1);
				[vc presentViewController:share animated:YES completion:nil];
			}];
		});
	}] resume];
}

// Looked up at most once a day; the newest version found is kept for the next opening.
+ (void)lookUp:(void (^)(void))done {
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	if ([d boolForKey:@"fg.updates.off"] || [[NSDate date] timeIntervalSince1970] - [d doubleForKey:@"fg.updates.checked"] < 20 * 3600) { done(); return; }
	[d setDouble:[[NSDate date] timeIntervalSince1970] forKey:@"fg.updates.checked"];
	[self fetch:^(NSDictionary *release) {
		if (release) [d setObject:release forKey:@"fg.updates.latest"];
		done();
	}];
}

+ (void)autoFrom:(UIViewController *)vc {
	[self lookUp:^{
		NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
		NSDictionary *latest = [d dictionaryForKey:@"fg.updates.latest"];
		if ([d boolForKey:@"fg.updates.off"] || !latest || ![self version:latest[@"version"] newerThan:[self current]]) return;
		if ([latest[@"version"] isEqualToString:[d stringForKey:@"fg.updates.offered"]]) return;   // said once per version
		UIViewController *top = vc;
		while (top.presentedViewController) top = top.presentedViewController;
		[self offer:latest from:top];
	}];
}

+ (void)backgroundCheck:(void (^)(void))done {
	[self lookUp:^{
		NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
		NSDictionary *latest = [d dictionaryForKey:@"fg.updates.latest"];
		if ([d boolForKey:@"fg.updates.off"] || !latest || ![self version:latest[@"version"] newerThan:[self current]]
			|| [latest[@"version"] isEqualToString:[d stringForKey:@"fg.updates.notified"]]) { done(); return; }
		[d setObject:latest[@"version"] forKey:@"fg.updates.notified"];
		UNMutableNotificationContent *c = [UNMutableNotificationContent new];
		c.title = [NSString stringWithFormat:L(@"Free Grind Retro %@ is available"), latest[@"version"]];
		c.body = L(@"Open the app to install it.");
		[[UNUserNotificationCenter currentNotificationCenter] addNotificationRequest:[UNNotificationRequest requestWithIdentifier:@"fg.update" content:c trigger:nil] withCompletionHandler:^(NSError *e) { done(); }];
	}];
}

@end
