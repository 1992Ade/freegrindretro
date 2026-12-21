#import "FG.h"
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
@end

@implementation FGMeViewController

- (instancetype)init { return [super initWithStyle:UITableViewStyleGrouped]; }

- (void)viewDidLoad {
	[super viewDidLoad];
	self.tableView.backgroundColor = [FGTheme background];
}

- (void)viewWillAppear:(BOOL)animated {
	[super viewWillAppear:animated];
	[FGAPI myProfile:^(id json, NSInteger s, NSError *e) {
		NSDictionary *p = FGDicts([FGUtil value:json path:@"profiles"]).firstObject;
		if ([p isKindOfClass:[NSDictionary class]]) self.me = p;
		[self.tableView reloadData];
	}];
}

- (NSArray *)sections {
	return @[
		@[@"View my profile", @"Edit profile", @"Private photos", @"My albums"],
		@[@"Account & privacy", @"Change password", @"Change email", @"Open on another iPhone", @"Blocked profiles", @"Hidden profiles"],
		@[@"Notifications", @"Real-time notifications", @"Notification sound"],
		@[@"Display", @"Language", @"Saved phrases", @"App icon", @"App lock", @"Clear image cache", @"Check for updates", @"Journal", @"About Free Grind Retro"],
		@[@"Sign out", @"Delete my account"],
	];
}

- (NSInteger)numberOfSectionsInTableView:(UITableView *)tableView { return self.sections.count; }
- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return [self.sections[section] count]; }

- (NSString *)tableView:(UITableView *)tableView titleForHeaderInSection:(NSInteger)section {
	if (section == 0) {
		NSString *name = [FGUtil str:self.me[@"displayName"]];
		return name.length ? name : L(@"My profile");
	}
	return L((@[@"", @"Account", @"Notifications", @"App", @""][section]));
}

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section {
	if (section == 2) {
		return L(@"Notifications: Grindr only pushes to its own app. Free Grind Retro checks your inbox when iOS wakes it in the background (every 15 minutes or more) and shows a local notification.\n\nReal time keeps the app running in the background with a silent audio session, so every message is notified at once, and the inbox is also checked every minute. It uses more battery, and iOS can still close the app when memory runs low.");
	}
	return nil;
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
	UITableViewCell *cell = FGCell(UITableViewCellStyleValue1);
	NSString *title = self.sections[indexPath.section][indexPath.row];
	cell.textLabel.text = L(title);
	cell.accessoryType = UITableViewCellAccessoryDisclosureIndicator;
	if ([title isEqualToString:@"Location"]) {
		cell.detailTextLabel.text = [FGLocation shared].manual ? ([[FGLocation shared] manualName] ?: L(@"Manual")) : L(@"Automatic");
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
	} else if ([title isEqualToString:@"App lock"]) {
		UISwitch *s = [UISwitch new];
		s.on = [FGAppLock enabled];
		[s addTarget:self action:@selector(lockToggled:) forControlEvents:UIControlEventValueChanged];
		cell.accessoryView = s;
		cell.selectionStyle = UITableViewCellSelectionStyleNone;
		cell.detailTextLabel.text = L(@"Touch ID / passcode");
	} else if ([title isEqualToString:@"Notification sound"]) {
		cell.detailTextLabel.text = [FGNotifier soundName];
	} else if ([title isEqualToString:@"App icon"]) {
		cell.detailTextLabel.text = [FGAppIconViewController currentName];
	} else if ([title isEqualToString:@"Language"]) {
		cell.detailTextLabel.text = [FGLanguage currentName];
	} else if ([title isEqualToString:@"Sign out"] || [title isEqualToString:@"Delete my account"]) {
		cell.textLabel.textColor = [FGTheme danger];
		cell.accessoryType = UITableViewCellAccessoryNone;
	} else if ([title isEqualToString:@"Clear image cache"] || [title isEqualToString:@"Check for updates"]) {
		cell.accessoryType = UITableViewCellAccessoryNone;
	}
	return cell;
}

- (void)lockToggled:(UISwitch *)s { [FGAppLock setEnabled:s.on]; }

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
- (void)checkUpdates {
	NSURL *api = [NSURL URLWithString:@"https://api.github.com/repos/1992Ade/freegrindretro/releases/latest"];
	NSString *current = [[NSBundle mainBundle] objectForInfoDictionaryKey:@"CFBundleShortVersionString"];
	[[[NSURLSession sharedSession] dataTaskWithURL:api completionHandler:^(NSData *data, NSURLResponse *r, NSError *e) {
		NSDictionary *json = data ? [NSJSONSerialization JSONObjectWithData:data options:0 error:nil] : nil;
		NSString *latest = nil;
		for (NSDictionary *asset in FGDicts(json[@"assets"])) {
			NSString *name = asset[@"name"];
			if ([name hasPrefix:@"FreeGrindRetro-"] && [name hasSuffix:@".ipa"]) {
				latest = [[name stringByReplacingOccurrencesOfString:@"FreeGrindRetro-" withString:@""] stringByReplacingOccurrencesOfString:@".ipa" withString:@""];
			}
		}
		dispatch_async(dispatch_get_main_queue(), ^{
			if (!latest) { [FGUtil alert:self title:L(@"Could not check") message:e.localizedDescription]; return; }
			if ([latest compare:current options:NSNumericSearch] != NSOrderedDescending) {
				[FGUtil alert:self title:L(@"Up to date") message:[NSString stringWithFormat:L(@"Version %@"), current]];
				return;
			}
			UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Update available")
				message:[NSString stringWithFormat:L(@"Version %@ is available (you have %@)."), latest, current] preferredStyle:UIAlertControllerStyleAlert];
			[a addAction:[UIAlertAction actionWithTitle:L(@"Later") style:UIAlertActionStyleCancel handler:nil]];
			[a addAction:[UIAlertAction actionWithTitle:L(@"Open release") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
				[[UIApplication sharedApplication] openURL:[NSURL URLWithString:json[@"html_url"]] options:@{} completionHandler:nil];
			}]];
			[self presentViewController:a animated:YES completion:nil];
		});
	}] resume];
}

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
		message:L(@"The app keeps running in the background with a silent audio session, so messages arrive at once and the inbox is checked every minute.\n\nThis uses noticeably more battery, which matters on older iPhones. Without it, iOS checks for new messages on its own schedule (every 15 minutes or more).")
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
	else if ([title isEqualToString:@"Edit profile"]) vc = [[FGEditProfileViewController alloc] initWithStyle:UITableViewStyleGrouped];
	else if ([title isEqualToString:@"Private photos"]) vc = [FGPrivatePhotosViewController new];
	else if ([title isEqualToString:@"Hidden profiles"]) vc = [[FGHiddenViewController alloc] initWithStyle:UITableViewStylePlain];
	else if ([title isEqualToString:@"Display"]) vc = [[FGDisplaySettingsViewController alloc] initWithStyle:UITableViewStyleGrouped];
	else if ([title isEqualToString:@"Clear image cache"]) { [self clearCache]; return; }
	else if ([title isEqualToString:@"Check for updates"]) { [self checkUpdates]; return; }
	else if ([title isEqualToString:@"Notification sound"]) { [self pickSound]; return; }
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
	else if ([title isEqualToString:@"Open on another iPhone"]) vc = [FGTransferViewController new];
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

#pragma mark - Edit profile (text fields)

@interface FGEditProfileViewController ()
@property (nonatomic, strong) NSDictionary *me;
@property (nonatomic, strong) NSMutableDictionary *edits;
@end

@implementation FGEditProfileViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = L(@"Edit profile");
	self.tableView.backgroundColor = [FGTheme background];
	self.edits = [NSMutableDictionary dictionary];
	self.navigationItem.rightBarButtonItem = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemSave target:self action:@selector(save)];
	[FGAPI myProfile:^(id json, NSInteger s, NSError *e) {
		self.me = FGDicts([FGUtil value:json path:@"profiles"]).firstObject;
		[self.tableView reloadData];
	}];
}

- (NSArray *)fields {
	// key, label, numeric
	return @[@[@"displayName", @"Display name", @NO], @[@"aboutMe", @"About me", @NO], @[@"age", @"Age", @YES],
		@[@"height", @"Height (cm)", @YES], @[@"weight", @"Weight (kg)", @YES]];
}

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return self.fields.count + 2; }

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section {
	return L(@"Changes are saved to your Grindr profile. Grindr may review some of them.");
}

- (id)currentValue:(NSString *)key {
	id v = self.edits[key] ?: self.me[key];
	if ([key isEqualToString:@"weight"] && [v isKindOfClass:[NSNumber class]] && !self.edits[key]) return @([v doubleValue] / 1000.0);
	return v;
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
	UITableViewCell *cell = FGCell(UITableViewCellStyleValue1);
	if (indexPath.row < (NSInteger)self.fields.count) {
		NSArray *f = self.fields[indexPath.row];
		cell.textLabel.text = L(f[1]);
		NSString *v = [FGUtil str:[self currentValue:f[0]]];
		cell.detailTextLabel.text = v.length ? v : @"—";
	} else if (indexPath.row == (NSInteger)self.fields.count) {
		cell.textLabel.text = L(@"Show my age");
		UISwitch *s = [UISwitch new];
		s.on = FGFlag(self.edits[@"showAge"] ?: self.me[@"showAge"]);
		s.tag = 1;
		[s addTarget:self action:@selector(toggle:) forControlEvents:UIControlEventValueChanged];
		cell.accessoryView = s;
	} else {
		cell.textLabel.text = L(@"Show my distance");
		UISwitch *s = [UISwitch new];
		s.on = FGFlag(self.edits[@"showDistance"] ?: self.me[@"showDistance"]);
		s.tag = 2;
		[s addTarget:self action:@selector(toggle:) forControlEvents:UIControlEventValueChanged];
		cell.accessoryView = s;
	}
	return cell;
}

- (void)toggle:(UISwitch *)s { self.edits[s.tag == 1 ? @"showAge" : @"showDistance"] = @(s.on); }

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)indexPath {
	[tableView deselectRowAtIndexPath:indexPath animated:YES];
	if (indexPath.row >= (NSInteger)self.fields.count) return;
	NSArray *f = self.fields[indexPath.row];
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(f[1]) message:nil preferredStyle:UIAlertControllerStyleAlert];
	[a addTextFieldWithConfigurationHandler:^(UITextField *t) {
		t.text = [FGUtil str:[self currentValue:f[0]]];
		if ([f[2] boolValue]) t.keyboardType = UIKeyboardTypeDecimalPad;
	}];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"OK") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
		NSString *text = a.textFields.firstObject.text;
		self.edits[f[0]] = [f[2] boolValue] ? (text.length ? @(text.doubleValue) : (id)[NSNull null]) : text;
		[tableView reloadData];
	}]];
	[self presentViewController:a animated:YES completion:nil];
}

- (void)save {
	if (!self.edits.count) { [self.navigationController popViewControllerAnimated:YES]; return; }
	NSMutableDictionary *patch = [self.edits mutableCopy];
	if ([patch[@"weight"] isKindOfClass:[NSNumber class]]) patch[@"weight"] = @(FGDbl(patch[@"weight"]) * 1000.0);
	if ([patch[@"age"] isKindOfClass:[NSNumber class]]) patch[@"age"] = @(FGInt(patch[@"age"]));
	[FGAPI patchMyProfile:patch completion:^(id json, NSInteger s, NSError *e) {
		if (e) { [FGUtil alert:self title:L(@"Not saved") message:e.localizedDescription]; return; }
		[self.navigationController popViewControllerAnimated:YES];
	}];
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
	if (!self.shareTarget) {
		self.navigationItem.rightBarButtonItem = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemAdd target:self action:@selector(create)];
	}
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
			self.navigationItem.rightBarButtonItems = @[
				[[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemAdd target:self action:@selector(add)],
				[[UIBarButtonItem alloc] initWithTitle:L(@"Select") style:UIBarButtonItemStylePlain target:self action:@selector(toggleSelect)]];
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
	FGJSONBlock done = ^(id json, NSInteger s, NSError *e) {
		// Taken back or expired: the shared albums list must drop it.
		if (!self.mine && (s == 403 || s == 404)) [[NSNotificationCenter defaultCenter] postNotificationName:FGAlbumsChangedNotification object:nil];
		NSArray *content = [FGUtil value:json path:@"content"];
		self.content = FGDicts(content);
		if (e) self.empty.text = s == 403 ? L(@"This album is no longer shared with you.") : e.localizedDescription;
		else self.empty.text = self.content.count ? nil : L(@"Empty album.");
		[self.collectionView reloadData];
	};
	if (self.mine) [[FGCore shared] request:@"GET" path:[NSString stringWithFormat:@"/v2/albums/%@", self.albumId] body:nil completion:done];
	else [FGAPI openAlbum:self.albumId completion:done];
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
	if ([[FGUtil str:c[@"contentType"]] hasPrefix:@"video"]) {
		NSString *url = [FGUtil str:c[@"url"]];
		if (!url.length) return;
		[[FGImageLoader shared] loadData:url completion:^(NSData *data) {
			dispatch_async(dispatch_get_main_queue(), ^{
				if (!data) return;
				NSString *path = [NSTemporaryDirectory() stringByAppendingPathComponent:@"fg-album.mp4"];
				[data writeToFile:path atomically:YES];
				self.doc = [UIDocumentInteractionController interactionControllerWithURL:[NSURL fileURLWithPath:path]];
				self.doc.delegate = (id<UIDocumentInteractionControllerDelegate>)self;
				[self.doc presentPreviewAnimated:YES];
			});
		}];
		return;
	}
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

- (void)showPhotosFrom:(NSInteger)index {
	NSMutableArray *urls = [NSMutableArray array];
	NSInteger start = 0;
	for (NSInteger i = 0; i < (NSInteger)self.content.count; i++) {
		NSDictionary *c = self.content[i];
		if ([[FGUtil str:c[@"contentType"]] hasPrefix:@"video"]) continue;
		if (i == index) start = urls.count;
		NSString *url = [FGUtil str:c[@"url"]];
		[urls addObject:url.length ? url : [self thumb:c]];
	}
	// Saving only for my own albums; someone else's album stays in the app.
	FGPhotoViewer *viewer = [[FGPhotoViewer alloc] initWithURLs:urls index:start allowSave:self.mine];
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

#pragma mark - Photo viewer

@interface FGPhotoViewer () <UIScrollViewDelegate>
@property (nonatomic, strong) UIImage *image;
@property (nonatomic, strong) NSArray<NSString *> *urls;
@property (nonatomic) NSInteger index;
@property (nonatomic) BOOL allowSave;
@property (nonatomic, strong) UIScrollView *pages;
@property (nonatomic, strong) NSMutableArray<UIScrollView *> *zooms;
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

- (void)viewDidLoad {
	[super viewDidLoad];
	self.view.backgroundColor = [UIColor blackColor];
	CGRect b = self.view.bounds;
	self.pages = [[UIScrollView alloc] initWithFrame:b];
	self.pages.pagingEnabled = YES;
	self.pages.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
	self.pages.contentSize = CGSizeMake(b.size.width * self.urls.count, b.size.height);
	[self.view addSubview:self.pages];
	self.zooms = [NSMutableArray array];
	for (NSUInteger i = 0; i < self.urls.count; i++) {
		UIScrollView *z = [[UIScrollView alloc] initWithFrame:CGRectMake(i * b.size.width, 0, b.size.width, b.size.height)];
		z.minimumZoomScale = 1;
		z.maximumZoomScale = 4;
		z.delegate = self;
		UIImageView *iv = [[UIImageView alloc] initWithFrame:z.bounds];
		iv.contentMode = UIViewContentModeScaleAspectFit;
		iv.tag = 1;
		if (self.image) iv.image = self.image;
		else [iv fg_setURL:self.urls[i] placeholder:nil];
		[z addSubview:iv];
		[self.pages addSubview:z];
		[self.zooms addObject:z];
	}
	self.pages.contentOffset = CGPointMake(self.index * b.size.width, 0);

	UIButton *close = [UIButton buttonWithType:UIButtonTypeSystem];
	close.frame = CGRectMake(12, 24, 70, 40);
	[close setTitle:L(@"Close") forState:UIControlStateNormal];
	[close setTitleColor:[UIColor whiteColor] forState:UIControlStateNormal];
	[close addTarget:self action:@selector(close) forControlEvents:UIControlEventTouchUpInside];
	[self.view addSubview:close];

	if (self.allowSave) {
		UIButton *save = [UIButton buttonWithType:UIButtonTypeSystem];
		save.frame = CGRectMake(b.size.width - 82, 24, 70, 40);
		save.autoresizingMask = UIViewAutoresizingFlexibleLeftMargin;
		[save setTitle:L(@"Save") forState:UIControlStateNormal];
		[save setTitleColor:[FGTheme accent] forState:UIControlStateNormal];
		[save addTarget:self action:@selector(save) forControlEvents:UIControlEventTouchUpInside];
		[self.view addSubview:save];
	}
	UISwipeGestureRecognizer *down = [[UISwipeGestureRecognizer alloc] initWithTarget:self action:@selector(close)];
	down.direction = UISwipeGestureRecognizerDirectionDown;
	[self.view addGestureRecognizer:down];
}

- (UIView *)viewForZoomingInScrollView:(UIScrollView *)scrollView { return [scrollView viewWithTag:1]; }

- (void)close { [self dismissViewControllerAnimated:YES completion:nil]; }

- (void)save {
	NSInteger i = (NSInteger)round(self.pages.contentOffset.x / MAX(1, self.pages.bounds.size.width));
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
			if (error) [FGUtil alert:self title:L(@"Icon not changed") message:error.localizedDescription];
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
