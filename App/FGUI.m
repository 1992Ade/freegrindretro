#import "FG.h"
#import <LocalAuthentication/LocalAuthentication.h>

#pragma mark - Icons (Phosphor Icons, MIT, and Open Grind's splash; Resources/ic-*)

@implementation FGIcons

// Black shape on a clear background, coloured by what shows it.
+ (UIImage *)named:(NSString *)name {
	return [[UIImage imageNamed:[@"ic-" stringByAppendingString:name]] imageWithRenderingMode:UIImageRenderingModeAlwaysTemplate];
}

+ (UIImage *)named:(NSString *)name color:(UIColor *)color {
	NSString *key = [NSString stringWithFormat:@"%@ %@", name, color];
	static NSCache *made;
	if (!made) made = [NSCache new];
	UIImage *done = [made objectForKey:key];
	if (done) return done;
	UIImage *shape = [UIImage imageNamed:[@"ic-" stringByAppendingString:name]];
	if (!shape) return [UIImage new];
	CGRect r = CGRectMake(0, 0, shape.size.width, shape.size.height);
	UIGraphicsBeginImageContextWithOptions(r.size, NO, 0);
	[color setFill];
	UIRectFill(r);
	[shape drawInRect:r blendMode:kCGBlendModeDestinationIn alpha:1];
	done = [UIGraphicsGetImageFromCurrentImageContext() imageWithRenderingMode:UIImageRenderingModeAlwaysOriginal];
	UIGraphicsEndImageContext();
	if (done) [made setObject:done forKey:key];
	return done;
}

// Small icon inside a text, centred on the capitals of the font.
+ (NSAttributedString *)text:(NSString *)name color:(UIColor *)color font:(UIFont *)font {
	NSTextAttachment *a = [NSTextAttachment new];
	a.image = [self named:name color:color];
	CGFloat side = round(font.pointSize * 1.1);
	a.bounds = CGRectMake(0, round((font.capHeight - side) / 2), side, side);
	return [NSAttributedString attributedStringWithAttachment:a];
}

// Grey silhouette on the surface colour, drawn for the current palette.
+ (UIImage *)noPhoto {
	static NSMutableDictionary *made;
	if (!made) made = [NSMutableDictionary dictionary];
	NSString *key = [NSString stringWithFormat:@"%@", [FGTheme surface2]];
	if (made[key]) return made[key];
	// Drawn as shapes (no small icon enlarged), big enough to stay sharp on
	// the full-width profile photo.
	CGFloat s = 400;
	CGRect r = CGRectMake(0, 0, s, s);
	UIGraphicsBeginImageContextWithOptions(r.size, YES, 2);
	[[FGTheme surface2] setFill];
	UIRectFill(r);
	[[[FGTheme muted] colorWithAlphaComponent:0.55] setFill];
	[[UIBezierPath bezierPathWithOvalInRect:CGRectMake(s * 0.37, s * 0.22, s * 0.26, s * 0.26)] fill];
	UIBezierPath *body = [UIBezierPath bezierPath];
	[body moveToPoint:CGPointMake(s * 0.22, s * 0.80)];
	[body addCurveToPoint:CGPointMake(s * 0.78, s * 0.80) controlPoint1:CGPointMake(s * 0.22, s * 0.50) controlPoint2:CGPointMake(s * 0.78, s * 0.50)];
	[body closePath];
	[body fill];
	UIImage *image = UIGraphicsGetImageFromCurrentImageContext();
	UIGraphicsEndImageContext();
	if (image) made[key] = image;
	return image;
}

+ (UIImage *)pin { return [self named:@"pin"]; }
+ (UIImage *)sliders { return [self named:@"sliders"]; }
+ (UIImage *)terminal { return [self named:@"terminal"]; }
+ (UIImage *)up { return [self named:@"up"]; }
+ (UIImage *)bubble { return [self named:@"bubble"]; }
+ (UIImage *)person { return [self named:@"person"]; }
+ (UIImage *)trash { return [self named:@"trash"]; }
+ (UIImage *)pushpin:(BOOL)crossed { return [self named:crossed ? @"pushpin-off" : @"pushpin"]; }
+ (UIImage *)bell:(BOOL)crossed { return [self named:crossed ? @"bell-off" : @"bell"]; }
// Favourites: always yellow, whatever the theme.
+ (UIImage *)star:(BOOL)filled { return [self named:filled ? @"star-on" : @"star" color:filled ? [UIColor colorWithRed:1 green:0.8 blue:0.004 alpha:1] : [FGTheme muted]]; }
+ (UIImage *)jet:(UIColor *)color { return color ? [self named:@"splash" color:color] : [self named:@"splash"]; }
+ (UIImage *)envelope:(UIColor *)color { return [self named:@"envelope" color:color]; }
+ (UIImage *)checks:(UIColor *)color { return [self named:@"checks" color:color]; }
+ (UIImage *)house:(UIColor *)color { return [self named:@"house" color:color]; }
+ (UIImage *)slidersColored:(UIColor *)color { return [self named:@"sliders" color:color]; }
+ (UIImage *)hiddenPhoto { return [self named:@"hidden" color:[FGTheme muted]]; }

+ (UIImage *)dot:(UIColor *)color {
	UIGraphicsBeginImageContextWithOptions(CGSizeMake(22, 22), NO, 0);
	[color setFill];
	[[UIBezierPath bezierPathWithOvalInRect:CGRectMake(5, 5, 12, 12)] fill];
	UIImage *img = UIGraphicsGetImageFromCurrentImageContext();
	UIGraphicsEndImageContext();
	return [img imageWithRenderingMode:UIImageRenderingModeAlwaysOriginal];
}

+ (UIColor *)rightNowColor { return [UIColor colorWithRed:0.46 green:0.49 blue:1 alpha:1]; }
+ (UIColor *)readColor { return [UIColor colorWithRed:0.33 green:0.74 blue:0.92 alpha:1]; }

@end

#pragma mark - App lock

@implementation FGAppLock

static UIView *FGLockCover;

+ (BOOL)enabled { return [[NSUserDefaults standardUserDefaults] boolForKey:@"fg.lock"]; }
+ (void)setEnabled:(BOOL)enabled { [[NSUserDefaults standardUserDefaults] setBool:enabled forKey:@"fg.lock"]; }

+ (void)lockIfNeeded:(UIWindow *)window {
	if (![self enabled] || FGLockCover) return;
	UIView *cover = [[UIView alloc] initWithFrame:window.bounds];
	cover.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
	cover.backgroundColor = [FGTheme background];
	UIButton *unlock = [FGTheme primaryButton:L(@"Unlock")];
	[unlock addTarget:self action:@selector(authenticate) forControlEvents:UIControlEventTouchUpInside];
	[cover addSubview:unlock];
	[NSLayoutConstraint activateConstraints:@[
		[unlock.centerYAnchor constraintEqualToAnchor:cover.centerYAnchor],
		[unlock.leadingAnchor constraintEqualToAnchor:cover.leadingAnchor constant:60],
		[unlock.trailingAnchor constraintEqualToAnchor:cover.trailingAnchor constant:-60],
	]];
	[window addSubview:cover];
	FGLockCover = cover;
	[self authenticate];
}

+ (void)authenticate {
	LAContext *ctx = [LAContext new];
	NSError *err = nil;
	if (![ctx canEvaluatePolicy:LAPolicyDeviceOwnerAuthentication error:&err]) {
		// No passcode on the device: nothing to check against.
		[FGLockCover removeFromSuperview];
		FGLockCover = nil;
		return;
	}
	[ctx evaluatePolicy:LAPolicyDeviceOwnerAuthentication localizedReason:L(@"Unlock Free Grind") reply:^(BOOL success, NSError *error) {
		dispatch_async(dispatch_get_main_queue(), ^{
			if (success) { [FGLockCover removeFromSuperview]; FGLockCover = nil; }
		});
	}];
}

@end

#pragma mark - Checklist

@interface FGChecklistViewController () <UISearchBarDelegate>
@property (nonatomic, strong) NSArray<NSArray *> *options;   // @[value, label]
@property (nonatomic, strong) NSArray<NSArray *> *shown;      // after the search
@property (nonatomic, strong) NSMutableArray *selected;
@property (nonatomic, copy) void (^onChange)(NSArray *);
@end

@implementation FGChecklistViewController

- (instancetype)initWithTitle:(NSString *)title options:(NSArray<NSArray *> *)options selected:(NSArray *)selected onChange:(void (^)(NSArray *))onChange {
	if ((self = [super initWithStyle:UITableViewStyleGrouped])) {
		self.title = title;
		_options = _shown = options;
		_selected = [selected mutableCopy] ?: [NSMutableArray array];
		_onChange = [onChange copy];
		_note = L(@"Nothing selected = no filter.");
	}
	return self;
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.tableView.backgroundColor = [FGTheme background];
	self.tableView.keyboardDismissMode = UIScrollViewKeyboardDismissModeOnDrag;
	self.navigationItem.rightBarButtonItem = [[UIBarButtonItem alloc] initWithTitle:L(@"Clear") style:UIBarButtonItemStylePlain target:self action:@selector(clear)];
	if (self.options.count > 25) {
		UISearchBar *search = [[UISearchBar alloc] initWithFrame:CGRectMake(0, 0, self.view.bounds.size.width, 50)];
		search.barStyle = [FGTheme barStyle];
		search.keyboardAppearance = [FGTheme keyboard];
		search.placeholder = L(@"Search");
		search.delegate = self;
		self.tableView.tableHeaderView = search;
	}
}

- (void)searchBar:(UISearchBar *)searchBar textDidChange:(NSString *)text {
	NSMutableArray *found = [NSMutableArray array];
	for (NSArray *o in self.options) if (!text.length || [L(o[1]) localizedStandardContainsString:text]) [found addObject:o];
	self.shown = found;
	[self.tableView reloadData];
}

- (void)searchBarSearchButtonClicked:(UISearchBar *)searchBar { [searchBar resignFirstResponder]; }

- (void)clear { [self.selected removeAllObjects]; self.onChange(self.selected); [self.tableView reloadData]; }

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return self.shown.count; }

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section { return self.note; }

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
	UITableViewCell *cell = [tableView dequeueReusableCellWithIdentifier:@"o"] ?: [[UITableViewCell alloc] initWithStyle:UITableViewCellStyleDefault reuseIdentifier:@"o"];
	cell.backgroundColor = [FGTheme surface];
	cell.textLabel.textColor = [FGTheme text];
	cell.tintColor = [FGTheme accent];
	NSArray *o = self.shown[indexPath.row];
	cell.textLabel.text = L(o[1]);
	cell.accessoryType = [self.selected containsObject:o[0]] ? UITableViewCellAccessoryCheckmark : UITableViewCellAccessoryNone;
	return cell;
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)indexPath {
	[tableView deselectRowAtIndexPath:indexPath animated:YES];
	id v = self.shown[indexPath.row][0];
	if ([self.selected containsObject:v]) [self.selected removeObject:v];
	else {
		if (self.limit == 1) [self.selected removeAllObjects];
		if (self.limit > 1 && (NSInteger)self.selected.count >= self.limit) return;
		[self.selected addObject:v];
	}
	self.onChange(self.selected);
	[tableView reloadData];
}

@end

#pragma mark - Terminal
// The same commands as Open Grind's command center:
//   #12345           open a profile by its ID
//   ?online=true&…   filter the grid (list values by number or by name)
//   /messages        go to a screen
//   @u09tvw          move to a geohash
// plus !journal: events this app does not know yet.

@interface FGTerminalViewController () <UITableViewDataSource, UITableViewDelegate, UITextFieldDelegate>
@property (nonatomic, strong) UITextField *command;
@property (nonatomic, strong) UITableView *table;
@property (nonatomic, strong) NSArray<NSDictionary *> *rows;   // title, detail, error, run
@end

@implementation FGTerminalViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = L(@"Terminal");
	self.view.backgroundColor = [FGTheme background];
	self.command = [FGTheme field:L(@"Type a command…")];
	self.command.translatesAutoresizingMaskIntoConstraints = NO;
	self.command.font = [UIFont fontWithName:@"Menlo" size:15] ?: [UIFont systemFontOfSize:15];
	self.command.autocorrectionType = UITextAutocorrectionTypeNo;
	self.command.autocapitalizationType = UITextAutocapitalizationTypeNone;
	self.command.smartQuotesType = UITextSmartQuotesTypeNo;
	self.command.keyboardType = UIKeyboardTypeASCIICapable;
	self.command.returnKeyType = UIReturnKeyGo;
	self.command.clearButtonMode = UITextFieldViewModeAlways;
	self.command.delegate = self;
	[self.command addTarget:self action:@selector(changed) forControlEvents:UIControlEventEditingChanged];
	[self.view addSubview:self.command];
	self.table = [[UITableView alloc] initWithFrame:CGRectZero style:UITableViewStylePlain];
	self.table.translatesAutoresizingMaskIntoConstraints = NO;
	self.table.dataSource = self;
	self.table.delegate = self;
	self.table.tableFooterView = [UIView new];
	self.table.keyboardDismissMode = UIScrollViewKeyboardDismissModeOnDrag;
	[self.view addSubview:self.table];
	UILayoutGuide *safe = self.view.safeAreaLayoutGuide;
	[NSLayoutConstraint activateConstraints:@[
		[self.command.topAnchor constraintEqualToAnchor:safe.topAnchor constant:12],
		[self.command.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor constant:14],
		[self.command.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor constant:-14],
		[self.table.topAnchor constraintEqualToAnchor:self.command.bottomAnchor constant:10],
		[self.table.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor],
		[self.table.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor],
		[self.table.bottomAnchor constraintEqualToAnchor:self.view.bottomAnchor],
	]];
	[self changed];
}

- (void)viewDidAppear:(BOOL)animated { [super viewDidAppear:animated]; [self.command becomeFirstResponder]; }

- (NSDictionary *)row:(NSString *)title detail:(nullable NSString *)detail run:(nullable void (^)(void))run {
	return @{@"title": title, @"detail": detail ?: @"", @"run": run ? [run copy] : [NSNull null]};
}

- (void)fill:(NSString *)text { self.command.text = text; [self changed]; [self.command becomeFirstResponder]; }

- (void)changed {
	NSString *q = [self.command.text stringByTrimmingCharactersInSet:[NSCharacterSet whitespaceCharacterSet]] ?: @"";
	__weak typeof(self) me = self;
	if (!q.length) {
		NSMutableArray *rows = [NSMutableArray array];
		for (NSArray *s in @[@[@"#", @"Open a profile by its ID", @"#123456789"], @[@"?", @"Filter the grid", @"?online=true&ageMin=25&position=top"],
			@[@"/", @"Go to a screen", @"/messages"], @[@"@", @"Move to a geohash", @"@u09tvw"]]) {
			[rows addObject:[self row:[NSString stringWithFormat:@"%@   %@", s[0], L(s[1])] detail:s[2] run:^{ [me fill:s[0]]; }]];
		}
		[rows addObject:[self row:[@"!   " stringByAppendingString:L(@"Journal of unknown events")] detail:@"!journal" run:^{ [me fill:@"!journal"]; }]];
		self.rows = rows;
	} else {
		NSString *arg = [q substringFromIndex:1];
		switch ([q characterAtIndex:0]) {
			case '#': self.rows = [self profileRows:arg]; break;
			case '?': self.rows = [self filterRows:arg]; break;
			case '/': self.rows = [self screenRows:arg]; break;
			case '@': self.rows = [self placeRows:arg]; break;
			case '!': self.rows = [self journalRows]; break;
			default:
				// A bare number is an ID too.
				self.rows = [q rangeOfCharacterFromSet:[NSCharacterSet decimalDigitCharacterSet].invertedSet].location == NSNotFound
					? [self profileRows:q] : @[[self row:L(@"Unknown command") detail:@"#  ?  /  @" run:nil]];
		}
	}
	[self.table reloadData];
}

- (NSArray *)profileRows:(NSString *)arg {
	if (!arg.length) return @[[self row:L(@"Type the ID of the profile") detail:@"#123456789" run:nil]];
	if ([arg rangeOfCharacterFromSet:[NSCharacterSet decimalDigitCharacterSet].invertedSet].location != NSNotFound) return @[[self row:L(@"An ID only has digits") detail:nil run:nil]];
	__weak typeof(self) me = self;
	return @[[self row:[NSString stringWithFormat:L(@"Open profile %@"), arg] detail:nil run:^{ [FGActions openProfile:me.navigationController profile:arg]; }]];
}

- (NSArray *)screenRows:(NSString *)arg {
	NSArray *screens = @[@[@"explorer", @"Explorer"], @[@"right-now", @"Right Now"], @[@"interest", @"Interest"], @[@"messages", @"Chats"], @[@"me", @"Me"]];
	NSMutableArray *rows = [NSMutableArray array];
	__weak typeof(self) me = self;
	[screens enumerateObjectsUsingBlock:^(NSArray *s, NSUInteger i, BOOL *stop) {
		if (arg.length && ![s[0] hasPrefix:arg.lowercaseString] && ![L(s[1]).lowercaseString hasPrefix:arg.lowercaseString]) return;
		[rows addObject:[self row:L(s[1]) detail:[@"/" stringByAppendingString:s[0]] run:^{
			UITabBarController *tabs = me.tabBarController;
			[me.navigationController popToRootViewControllerAnimated:NO];
			tabs.selectedIndex = i;
		}]];
	}];
	return rows.count ? rows : @[[self row:L(@"Unknown screen") detail:nil run:nil]];
}

- (NSArray *)placeRows:(NSString *)arg {
	__weak typeof(self) me = self;
	NSMutableArray *rows = [NSMutableArray array];
	NSString *hash = arg.lowercaseString;
	NSCharacterSet *bad = [NSCharacterSet characterSetWithCharactersInString:@"0123456789bcdefghjkmnpqrstuvwxyz"].invertedSet;
	if (hash.length && hash.length <= 12 && [hash rangeOfCharacterFromSet:bad].location == NSNotFound) {
		CLLocationCoordinate2D c = [FGUtil coordinateForGeohash:hash];
		[rows addObject:[self row:[NSString stringWithFormat:L(@"Move to %@"), hash] detail:[NSString stringWithFormat:@"%.4f, %.4f", c.latitude, c.longitude] run:^{
			[[FGLocation shared] setManualLatitude:c.latitude longitude:c.longitude name:hash];
			[me backToGrid];
		}]];
	} else if (hash.length) {
		[rows addObject:[self row:L(@"Not a valid geohash") detail:nil run:nil]];
	}
	NSString *now = [FGLocation shared].geohash;
	if (now.length) {
		[rows addObject:[self row:L(@"Copy my current position") detail:now run:^{
			[UIPasteboard generalPasteboard].string = now;
			[FGUtil alert:me title:L(@"Copied") message:now];
		}]];
	}
	return rows;
}

- (NSArray *)journalRows {
	NSArray *lines = [FGJournal lines];
	if (!lines.count) return @[[self row:L(@"No unknown event so far") detail:nil run:nil]];
	__weak typeof(self) me = self;
	NSMutableArray *rows = [NSMutableArray array];
	[rows addObject:[self row:L(@"Copy everything") detail:nil run:^{
		[UIPasteboard generalPasteboard].string = [lines componentsJoinedByString:@"\n"];
		[FGUtil alert:me title:L(@"Copied") message:nil];
	}]];
	[rows addObject:[self row:L(@"Clear") detail:nil run:^{ [FGJournal clear]; [me changed]; }]];
	for (NSString *l in lines.reverseObjectEnumerator) [rows addObject:[self row:l detail:nil run:nil]];
	return rows;
}

- (void)backToGrid {
	[[NSNotificationCenter defaultCenter] postNotificationName:@"FGGridReload" object:nil];
	[self.navigationController popViewControllerAnimated:YES];
}

#pragma mark Filters

// Key typed -> stored key, with Open Grind's spellings.
- (NSDictionary *)booleanKeys {
	return @{@"onlineonly": @"onlineOnly", @"online": @"onlineOnly", @"favorites": @"favorites", @"favorite": @"favorites", @"fav": @"favorites",
		@"rightnow": @"rightNow", @"right-now": @"rightNow", @"rn": @"rightNow", @"fresh": @"fresh", @"notrecentlychatted": @"notRecentlyChatted",
		@"haventchattedtoday": @"notRecentlyChatted", @"photoonly": @"photoOnly", @"hasphotos": @"photoOnly", @"faceonly": @"faceOnly",
		@"facepics": @"faceOnly", @"face": @"faceOnly", @"hasalbum": @"hasAlbum", @"hasalbums": @"hasAlbum", @"album": @"hasAlbum", @"albums": @"hasAlbum"};
}

- (NSDictionary *)listKeys {
	return @{@"sexualpositions": @"sexualPositions", @"positions": @"sexualPositions", @"position": @"sexualPositions", @"tribes": @"tribes", @"tribe": @"tribes",
		@"bodytypes": @"bodyTypes", @"bodytype": @"bodyTypes", @"body": @"bodyTypes", @"relationshipstatuses": @"relationshipStatuses",
		@"relationshipstatus": @"relationshipStatuses", @"relationship": @"relationshipStatuses", @"nsfwpics": @"nsfwPics", @"nsfw": @"nsfwPics",
		@"lookingfor": @"lookingFor", @"looking": @"lookingFor", @"meetat": @"meetAt", @"meet": @"meetAt", @"sexualhealth": @"sexualHealth", @"health": @"sexualHealth"};
}

// key -> stored min key, max key, min, max, multiplier
- (NSDictionary *)rangeKeys {
	return @{@"age": @[@"ageMin", @"ageMax", @18, @99, @1], @"height": @[@"heightCmMin", @"heightCmMax", @121, @241, @1],
		@"weight": @[@"weightGramsMin", @"weightGramsMax", @41, @272, @1000]};
}

- (NSArray *)filterRows:(NSString *)arg {
	__weak typeof(self) me = self;
	if (!arg.length) return @[[self row:L(@"Type a query") detail:@"?online=true&age=25-40&position=top,versatile" run:nil],
		[self row:L(@"Remove all filters") detail:nil run:^{ [FGFiltersViewController store:@{}]; [me backToGrid]; }]];
	NSMutableDictionary *draft = [NSMutableDictionary dictionary];
	NSMutableArray *rows = [NSMutableArray array];
	NSInteger valid = 0, invalid = 0;
	for (NSString *part in [arg componentsSeparatedByString:@"&"]) {
		if (!part.length) continue;
		NSRange eq = [part rangeOfString:@"="];
		NSString *key = eq.location == NSNotFound ? part : [part substringToIndex:eq.location];
		NSString *value = eq.location == NSNotFound ? @"" : [part substringFromIndex:eq.location + 1];
		value = value.stringByRemovingPercentEncoding ?: value;
		NSString *problem = [self apply:key.lowercaseString value:value to:draft];
		problem ? invalid++ : valid++;
		[rows addObject:[self row:[NSString stringWithFormat:@"%@ %@ = %@", problem ? @"✗" : @"✓", key, value] detail:problem run:nil]];
	}
	if (valid && !invalid) {
		[rows insertObject:[self row:[NSString stringWithFormat:L(@"Apply %ld filter(s)"), (long)valid] detail:nil run:^{
			[FGFiltersViewController store:draft];
			[me backToGrid];
		}] atIndex:0];
	} else if (invalid) {
		[rows insertObject:[self row:L(@"Fix the filters marked ✗ to apply") detail:nil run:nil] atIndex:0];
	}
	return rows;
}

// Returns what is wrong, or nil.
- (nullable NSString *)apply:(NSString *)key value:(NSString *)value to:(NSMutableDictionary *)draft {
	NSString *v = [value stringByTrimmingCharactersInSet:[NSCharacterSet whitespaceCharacterSet]].lowercaseString;
	NSString *boolean = [self booleanKeys][key];
	if (boolean) {
		if ([@[@"true", @"1"] containsObject:v]) draft[boolean] = @YES;
		else if (![@[@"false", @"0"] containsObject:v]) return L(@"Expected true or false");
		return nil;
	}
	for (NSString *name in [self rangeKeys]) {
		NSArray *r = [self rangeKeys][name];
		double lo = [r[2] doubleValue], hi = [r[3] doubleValue], k = [r[4] doubleValue];
		NSArray *ends = nil;
		if ([key isEqualToString:name]) {
			ends = [v componentsSeparatedByString:@"-"];
			if (ends.count != 2) return L(@"Use min-max, e.g. 25-40");
		} else if ([key isEqualToString:[r[0] lowercaseString]]) ends = @[v, @""];
		else if ([key isEqualToString:[r[1] lowercaseString]]) ends = @[@"", v];
		if (!ends) continue;
		BOOL raw = ![key isEqualToString:name] && k > 1;   // weightGramsMin takes grams
		BOOL any = NO;
		for (int i = 0; i < 2; i++) {
			if (![ends[i] length]) continue;
			if ([ends[i] rangeOfCharacterFromSet:[NSCharacterSet decimalDigitCharacterSet].invertedSet].location != NSNotFound) return L(@"Not a number");
			double n = [ends[i] doubleValue] / (raw ? k : 1);
			if (n < lo || n > hi) return [NSString stringWithFormat:L(@"Between %.0f and %.0f"), lo * (raw ? k : 1), hi * (raw ? k : 1)];
			draft[r[i]] = @((NSInteger)llround(n * k));
			any = YES;
		}
		return any ? nil : L(@"No value");
	}
	NSMutableArray *parts = [NSMutableArray array];
	for (NSString *x in [v componentsSeparatedByString:@","]) {
		NSString *t = [x stringByTrimmingCharactersInSet:[NSCharacterSet whitespaceCharacterSet]];
		if (t.length) [parts addObject:t];
	}
	NSString *list = [self listKeys][key];
	if (list) {
		NSArray *options = nil;
		for (NSArray *l in [FGFiltersViewController lists]) if ([l[0] isEqualToString:list]) options = l[2];
		NSMutableArray *ids = [NSMutableArray array];
		for (NSString *t in parts) {
			id found = nil;
			for (NSArray *o in options) {
				if ([[o[0] stringValue] isEqualToString:t] || [[o[1] lowercaseString] isEqualToString:t] || [L(o[1]).lowercaseString isEqualToString:t]) found = o[0];
			}
			if (!found) return [NSString stringWithFormat:L(@"Unknown value: %@"), t];
			[ids addObject:found];
		}
		if (!ids.count) return L(@"No value");
		draft[list] = ids;
		return nil;
	}
	if ([key isEqualToString:@"genders"] || [key isEqualToString:@"gender"]) {
		NSMutableArray *ids = [NSMutableArray array];
		for (NSString *t in parts) {
			if ([t rangeOfCharacterFromSet:[NSCharacterSet decimalDigitCharacterSet].invertedSet].location != NSNotFound) return L(@"Genders take numbers");
			[ids addObject:@(t.integerValue)];
		}
		if (!ids.count) return L(@"No value");
		draft[@"genders"] = ids;
		return nil;
	}
	if ([key isEqualToString:@"tags"] || [key isEqualToString:@"tag"]) {
		if (!parts.count) return L(@"No value");
		draft[@"tags"] = parts;
		return nil;
	}
	return L(@"Unknown filter");
}

#pragma mark Table

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return self.rows.count; }

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)ip {
	UITableViewCell *cell = [tableView dequeueReusableCellWithIdentifier:@"r"] ?: [[UITableViewCell alloc] initWithStyle:UITableViewCellStyleSubtitle reuseIdentifier:@"r"];
	NSDictionary *r = self.rows[ip.row];
	BOOL active = r[@"run"] != [NSNull null];
	cell.backgroundColor = [FGTheme background];
	cell.textLabel.numberOfLines = 0;
	cell.textLabel.text = r[@"title"];
	cell.textLabel.font = [UIFont systemFontOfSize:15];
	cell.textLabel.textColor = active ? [FGTheme text] : [FGTheme muted];
	cell.detailTextLabel.text = r[@"detail"];
	cell.detailTextLabel.font = [UIFont fontWithName:@"Menlo" size:12] ?: [UIFont systemFontOfSize:12];
	cell.detailTextLabel.textColor = [FGTheme muted];
	cell.selectionStyle = active ? UITableViewCellSelectionStyleGray : UITableViewCellSelectionStyleNone;
	return cell;
}

- (void)run:(NSDictionary *)row {
	if (row[@"run"] == [NSNull null]) return;
	((void (^)(void))row[@"run"])();
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)ip {
	[tableView deselectRowAtIndexPath:ip animated:YES];
	[self run:self.rows[ip.row]];
}

- (BOOL)textFieldShouldReturn:(UITextField *)textField {
	if (self.command.text.length) for (NSDictionary *r in self.rows) if (r[@"run"] != [NSNull null]) { [self run:r]; break; }
	return NO;
}

@end

#pragma mark - Private photos (chat media drawer)

@interface FGPrivatePhotosViewController () <UIImagePickerControllerDelegate, UINavigationControllerDelegate>
@property (nonatomic, strong) NSMutableArray<NSDictionary *> *picked;
@property (nonatomic, strong) NSArray *media;
@property (nonatomic) BOOL viewOnce;
@end

@implementation FGPrivatePhotosViewController

- (instancetype)init {
	UICollectionViewFlowLayout *layout = [UICollectionViewFlowLayout new];
	layout.minimumInteritemSpacing = 4;
	layout.minimumLineSpacing = 4;
	layout.sectionInset = UIEdgeInsetsMake(4, 4, 4, 4);
	return [super initWithCollectionViewLayout:layout];
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = self.onPick ? L(@"Send a photo") : L(@"Private photos");
	self.collectionView.backgroundColor = [FGTheme background];
	[self.collectionView registerClass:[UICollectionViewCell class] forCellWithReuseIdentifier:@"c"];
	CGFloat side = floor((self.view.bounds.size.width - 16) / 3);
	((UICollectionViewFlowLayout *)self.collectionViewLayout).itemSize = CGSizeMake(side, side);
	self.picked = [NSMutableArray array];
	if (self.onPick) {
		FGPills *mode = [[FGPills alloc] initWithItems:@[L(@"Photo"), L(@"View once")]];
		mode.selectedSegmentIndex = 0;
		[mode addTarget:self action:@selector(modeChanged:) forControlEvents:UIControlEventValueChanged];
		self.navigationItem.titleView = mode;
	}
	[self load];
}

- (void)modeChanged:(FGPills *)s { self.viewOnce = s.selectedSegmentIndex == 1; }

- (void)refreshPicked {
	self.navigationItem.rightBarButtonItem = self.picked.count
		? [[UIBarButtonItem alloc] initWithTitle:[NSString stringWithFormat:L(@"Send (%lu)"), (unsigned long)self.picked.count] style:UIBarButtonItemStyleDone target:self action:@selector(sendPicked)] : nil;
	[self.collectionView reloadData];
}

- (void)sendPicked {
	self.onPick([self.picked copy], self.viewOnce);
	[self.navigationController popViewControllerAnimated:YES];
}

- (void)load {
	FGJSONBlock loaded = ^(id json, NSInteger s, NSError *e) {
		NSArray *list = [json isKindOfClass:[NSArray class]] ? json : [FGUtil value:json path:@"media"];
		NSMutableArray *images = [NSMutableArray array];
		for (NSDictionary *m in FGDicts(list)) {
			if ([m isKindOfClass:[NSDictionary class]] && ![[FGUtil str:m[@"contentType"]] hasPrefix:@"video"]) [images addObject:m];
		}
		self.media = images;
		if (e) [FGUtil alert:self title:L(@"Could not load your photos") message:e.localizedDescription];
		[self.collectionView reloadData];
	};
	// The whole drawer knows nothing of conversations: from a chat, its own list.
	if (self.conversationId.length) [FGAPI drawerFor:self.conversationId completion:loaded];
	else [FGAPI drawer:loaded];
}

// Item 0 is the "add" tile.
- (NSInteger)collectionView:(UICollectionView *)cv numberOfItemsInSection:(NSInteger)section { return self.media.count + 1; }

- (UICollectionViewCell *)collectionView:(UICollectionView *)cv cellForItemAtIndexPath:(NSIndexPath *)ip {
	UICollectionViewCell *cell = [cv dequeueReusableCellWithReuseIdentifier:@"c" forIndexPath:ip];
	UIImageView *iv = [cell.contentView viewWithTag:7];
	UILabel *plus = [cell.contentView viewWithTag:8];
	if (!iv) {
		iv = [[UIImageView alloc] initWithFrame:cell.contentView.bounds];
		iv.tag = 7;
		iv.contentMode = UIViewContentModeScaleAspectFill;
		iv.clipsToBounds = YES;
		iv.layer.cornerRadius = 8;
		iv.backgroundColor = [FGTheme surface2];
		iv.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
		[cell.contentView addSubview:iv];
		plus = [[UILabel alloc] initWithFrame:cell.contentView.bounds];
		plus.tag = 8;
		plus.textAlignment = NSTextAlignmentCenter;
		plus.numberOfLines = 2;
		plus.textColor = [FGTheme accent];
		plus.font = [UIFont systemFontOfSize:15 weight:UIFontWeightSemibold];
		plus.text = L(@"＋\nAdd");
		plus.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
		[cell.contentView addSubview:plus];
	}
	if (ip.item == 0) {
		iv.image = nil;
		plus.hidden = NO;
	} else {
		plus.hidden = YES;
		[iv fg_setURL:[FGUtil str:self.media[ip.item - 1][@"url"]] placeholder:nil];
	}
	NSUInteger rank = ip.item == 0 ? NSNotFound : [self.picked indexOfObject:self.media[ip.item - 1]];
	UILabel *mark = [cell.contentView viewWithTag:9];
	if (!mark) {
		mark = [[UILabel alloc] initWithFrame:CGRectMake(cell.contentView.bounds.size.width - 30, 6, 24, 24)];
		mark.tag = 9;
		mark.textAlignment = NSTextAlignmentCenter;
		mark.font = [UIFont systemFontOfSize:13 weight:UIFontWeightBold];
		mark.backgroundColor = [FGTheme accent];
		mark.textColor = [FGTheme accentText];
		mark.layer.cornerRadius = 12;
		mark.clipsToBounds = YES;
		[cell.contentView addSubview:mark];
	}
	mark.hidden = rank == NSNotFound;
	mark.text = rank == NSNotFound ? nil : [NSString stringWithFormat:@"%lu", (unsigned long)rank + 1];
	UILabel *sent = [cell.contentView viewWithTag:10];
	if (!sent) {
		sent = [[UILabel alloc] initWithFrame:cell.contentView.bounds];
		sent.tag = 10;
		sent.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
		sent.backgroundColor = [UIColor colorWithWhite:0 alpha:0.5];
		sent.textColor = [UIColor whiteColor];
		sent.textAlignment = NSTextAlignmentCenter;
		sent.font = [UIFont systemFontOfSize:13 weight:UIFontWeightSemibold];
		sent.text = L(@"Sent");
		sent.layer.cornerRadius = 8;
		sent.clipsToBounds = YES;
		[cell.contentView insertSubview:sent belowSubview:mark];
	}
	sent.hidden = ip.item == 0 || !FGFlag(self.media[ip.item - 1][@"used"]);
	return cell;
}

- (void)collectionView:(UICollectionView *)cv didSelectItemAtIndexPath:(NSIndexPath *)ip {
	if (ip.item == 0) {
		UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Add a photo") message:nil preferredStyle:UIAlertControllerStyleActionSheet];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Photo library") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			[FGLibraryPicker presentFrom:self limit:FGMaxPhotos completion:^(NSArray<NSData *> *jpegs) { [self upload:jpegs]; }];
		}]];
		if ([UIImagePickerController isSourceTypeAvailable:UIImagePickerControllerSourceTypeCamera]) {
			[a addAction:[UIAlertAction actionWithTitle:L(@"Camera") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
				[self pick:UIImagePickerControllerSourceTypeCamera];
			}]];
		}
		[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
		[self presentViewController:a animated:YES completion:nil];
		return;
	}
	NSDictionary *m = self.media[ip.item - 1];
	if (self.onPick) {
		if ([self.picked containsObject:m]) [self.picked removeObject:m];
		else if (self.picked.count < FGMaxPhotos) [self.picked addObject:m];
		[self refreshPicked];
		return;
	}
	UIAlertController *a = [UIAlertController alertControllerWithTitle:nil message:nil preferredStyle:UIAlertControllerStyleActionSheet];
	[a addAction:[UIAlertAction actionWithTitle:L(@"View") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
		[self presentViewController:[[FGPhotoViewer alloc] initWithURLs:@[[FGUtil str:m[@"url"]]] index:0 allowSave:YES] animated:YES completion:nil];
	}]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Delete") style:UIAlertActionStyleDestructive handler:^(UIAlertAction *x) {
		[FGAPI deleteFromDrawer:m[@"id"] completion:^(id j, NSInteger s, NSError *e) {
			if (e) [FGUtil alert:self title:L(@"Not deleted") message:e.localizedDescription];
			[self load];
		}];
	}]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[self presentViewController:a animated:YES completion:nil];
}

- (void)pick:(UIImagePickerControllerSourceType)source {
	UIImagePickerController *p = [UIImagePickerController new];
	p.sourceType = source;
	p.delegate = self;
	[self presentViewController:p animated:YES completion:nil];
}

- (void)imagePickerController:(UIImagePickerController *)picker didFinishPickingMediaWithInfo:(NSDictionary *)info {
	[picker dismissViewControllerAnimated:YES completion:nil];
	UIImage *image = info[UIImagePickerControllerOriginalImage];
	if (!image) return;
	CGFloat s = MIN(1, 1600 / MAX(image.size.width, image.size.height));
	CGSize size = CGSizeMake(round(image.size.width * s), round(image.size.height * s));
	UIGraphicsBeginImageContextWithOptions(size, YES, 1);
	[image drawInRect:CGRectMake(0, 0, size.width, size.height)];
	UIImage *scaled = UIGraphicsGetImageFromCurrentImageContext() ?: image;
	UIGraphicsEndImageContext();
	NSData *jpeg = UIImageJPEGRepresentation(scaled, 0.85);
	if (jpeg) [self upload:@[jpeg]];
}

// One after the other, so the photos keep their order.
- (void)upload:(NSArray<NSData *> *)jpegs {
	if (!jpegs.count) { self.navigationItem.prompt = nil; [self load]; return; }
	self.navigationItem.prompt = [NSString stringWithFormat:L(@"Uploading… %lu left"), (unsigned long)jpegs.count];
	[FGAPI uploadChatImage:jpegs.firstObject completion:^(id json, NSInteger st, NSError *e) {
		NSNumber *mediaId = [FGUtil value:json path:@"mediaId"];
		if (e || !mediaId) {
			self.navigationItem.prompt = nil;
			[self load];
			[FGUtil alert:self title:L(@"Upload failed") message:e.localizedDescription];
			return;
		}
		[FGAPI saveToDrawer:mediaId completion:^(id j, NSInteger s2, NSError *e2) {
			[self upload:[jpegs subarrayWithRange:NSMakeRange(1, jpegs.count - 1)]];
		}];
	}];
}

@end

#pragma mark - Hidden profiles

@interface FGHiddenViewController ()
@property (nonatomic, strong) NSMutableArray *ids;
@property (nonatomic, strong) NSMutableDictionary *profiles;
@end

@implementation FGHiddenViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = L(@"Hidden");
	self.tableView.backgroundColor = [FGTheme background];
	self.tableView.rowHeight = 96;
	self.profiles = [NSMutableDictionary dictionary];
	[FGAPI hidden:^(id json, NSInteger s, NSError *e) {
		self.ids = [NSMutableArray array];
		for (NSDictionary *h in FGDicts([FGUtil value:json path:@"hides"])) [self.ids addObject:[FGUtil str:h[@"profileId"]]];
		[self refreshAll];
		[self.tableView reloadData];
		for (NSUInteger i = 0; i < self.ids.count; i += 30) {
			[FGAPI profiles:[self.ids subarrayWithRange:NSMakeRange(i, MIN((NSUInteger)30, self.ids.count - i))] completion:^(id pj, NSInteger ps, NSError *pe) {
				for (NSDictionary *p in FGDicts([FGUtil value:pj path:@"profiles"])) self.profiles[[FGUtil str:p[@"profileId"]]] = p;
				[self.tableView reloadData];
			}];
		}
	}];
}

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return self.ids.count; }

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section {
	return self.ids.count ? L(@"Hidden profiles don't appear in your grid. Swipe left to unhide.") : L(@"No hidden profiles.");
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
	FGRowCell *cell = [FGRowCell dequeue:tableView];
	NSString *pid = self.ids[indexPath.row];
	NSDictionary *p = self.profiles[pid];
	NSString *name = [FGUtil str:p[@"displayName"]];
	cell.title.text = name.length ? name : L(@"Profile");
	NSString *hash = [FGUtil str:FGDicts(p[@"medias"]).firstObject[@"mediaHash"]];
	[cell.picture fg_setURL:hash.length ? [FGUtil thumbURL:hash] : nil placeholder:hash.length ? nil : [FGIcons noPhoto]];
	cell.detail.text = [@"ID " stringByAppendingString:pid];
	cell.accessoryType = UITableViewCellAccessoryDisclosureIndicator;
	return cell;
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)indexPath {
	[tableView deselectRowAtIndexPath:indexPath animated:YES];
	[self.navigationController pushViewController:[[FGProfileViewController alloc] initWithProfileId:self.ids[indexPath.row]] animated:YES];
}

- (NSString *)tableView:(UITableView *)tableView titleForDeleteConfirmationButtonForRowAtIndexPath:(NSIndexPath *)indexPath { return L(@"Unhide"); }

- (void)tableView:(UITableView *)tableView commitEditingStyle:(UITableViewCellEditingStyle)style forRowAtIndexPath:(NSIndexPath *)indexPath {
	NSString *pid = self.ids[indexPath.row];
	[FGAPI hide:pid on:NO completion:^(id j, NSInteger s, NSError *e) {
		if (e) { [FGUtil alert:self title:L(@"Failed") message:e.localizedDescription]; return; }
		[self.ids removeObject:pid];
		[self refreshAll];
		[self.tableView reloadData];
	}];
}

- (void)refreshAll {
	self.navigationItem.rightBarButtonItem = self.ids.count
		? [[UIBarButtonItem alloc] initWithTitle:L(@"Unhide all") style:UIBarButtonItemStylePlain target:self action:@selector(unhideAll)] : nil;
}

- (void)unhideAll {
	[FGActions confirm:[NSString stringWithFormat:L(@"Unhide %lu profile(s)?"), (unsigned long)self.ids.count] message:L(@"They come back in your grid.") button:L(@"Unhide all") from:self action:^{
		[FGAPI unhideAll:^(id j, NSInteger s, NSError *e) {
			if (e) { [FGUtil alert:self title:L(@"Failed") message:e.localizedDescription]; return; }
			[self.ids removeAllObjects];
			[self refreshAll];
			[self.tableView reloadData];
		}];
	}];
}

@end

#pragma mark - Display settings

@implementation FGDisplaySettingsViewController

- (void)pickColor:(NSString *)title color:(UIColor *)color done:(void (^)(UIColor *))done {
	[self.navigationController pushViewController:[[FGColorPickerViewController alloc] initWithTitle:title color:color done:done] animated:YES];
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = L(@"Theme");
	self.tableView.backgroundColor = [FGTheme background];
}

// Sections: the theme, the dark palette's colours, the light palette's, then
// units, grid columns, chat.
- (NSArray<NSString *> *)themes {
	if (@available(iOS 13.0, *)) return @[@"dark", @"light", @"auto"];
	return @[@"dark", @"light"];
}

- (NSArray<NSString *> *)colorRows { return @[@"background", @"accent", @"received", @"reset"]; }

// A round sample of the colour, on a checkerboard so that transparency shows.
- (UIView *)swatch:(UIColor *)color {
	UIView *v = [[UIView alloc] initWithFrame:CGRectMake(0, 0, 30, 30)];
	v.layer.cornerRadius = 15;
	v.layer.masksToBounds = YES;
	v.layer.borderWidth = 1;
	v.layer.borderColor = [FGTheme border].CGColor;
	v.backgroundColor = [UIColor colorWithPatternImage:[FGColorPickerViewController checker]];
	UIView *fill = [[UIView alloc] initWithFrame:v.bounds];
	fill.backgroundColor = color;
	[v addSubview:fill];
	return v;
}

- (NSInteger)numberOfSectionsInTableView:(UITableView *)tableView { return 4; }   // the last: conversations (units, grid columns and chat switches: in Me › Display)

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section {
	switch (section) {
		case 0: return self.themes.count;
		case 1: case 2: return self.colorRows.count - ([FGTheme isCustom:section == 1 ? @"dark" : @"light"] ? 0 : 1);
		case 3: return 1;   // textured background
		default: return 3;
	}
}

- (NSString *)tableView:(UITableView *)tableView titleForHeaderInSection:(NSInteger)section {
	return L((@[@"Theme", @"Dark theme colours", @"Light theme colours", @"Conversations", @"Grid columns", @"Chat"][section]));
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
	UITableViewCell *cell = [[UITableViewCell alloc] initWithStyle:UITableViewCellStyleDefault reuseIdentifier:nil];
	cell.backgroundColor = [FGTheme surface];
	cell.textLabel.textColor = [FGTheme text];
	cell.tintColor = [FGTheme accent];
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	if (indexPath.section == 1 || indexPath.section == 2) {
		NSString *side = indexPath.section == 1 ? @"dark" : @"light";
		NSString *row = self.colorRows[indexPath.row];
		cell.textLabel.text = L((@{@"background": @"Background colour", @"accent": @"Button colour", @"received": @"Received messages", @"reset": @"Reset the colours"}[row]));
		if ([row isEqualToString:@"reset"]) cell.textLabel.textColor = [FGTheme accent];
		else cell.accessoryView = [self swatch:[FGTheme customColor:[NSString stringWithFormat:@"%@.%@", side, row]]];
	} else if (indexPath.section == 0) {
		NSString *mode = self.themes[indexPath.row];
		cell.textLabel.text = L((@{@"dark": @"Dark", @"light": @"Light", @"auto": @"Automatic (like the iPhone)"}[mode]));
		cell.accessoryType = [mode isEqualToString:[FGTheme mode]] ? UITableViewCellAccessoryCheckmark : UITableViewCellAccessoryNone;
	} else if (indexPath.section == 3) {
		cell.textLabel.text = L(@"Textured background");
		UISwitch *s = [UISwitch new];
		s.on = [FGTheme chatPattern];
		s.onTintColor = [FGTheme accent];
		[s addTarget:self action:@selector(patternToggled:) forControlEvents:UIControlEventValueChanged];
		cell.accessoryView = s;
		cell.selectionStyle = UITableViewCellSelectionStyleNone;
	} else if (indexPath.section == 4) {
		NSInteger c = MAX(3, [d integerForKey:@"fg.grid.columns"]);
		cell.textLabel.text = [NSString stringWithFormat:L(@"%ld columns"), (long)indexPath.row + 3];
		cell.accessoryType = c == indexPath.row + 3 ? UITableViewCellAccessoryCheckmark : UITableViewCellAccessoryNone;
	} else {
		cell.textLabel.text = L((@[@"GIF search (GIPHY)", @"Send read receipts", @"Show when I'm typing"][indexPath.row]));
		cell.textLabel.adjustsFontSizeToFitWidth = YES;
		UISwitch *s = [UISwitch new];
		s.tag = indexPath.row;
		s.on = ![d boolForKey:self.chatKeys[indexPath.row]];
		[s addTarget:self action:@selector(chatToggled:) forControlEvents:UIControlEventValueChanged];
		cell.accessoryView = s;
		cell.selectionStyle = UITableViewCellSelectionStyleNone;
	}
	return cell;
}

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section {
	if (section == 0 && self.themes.count > 2) return L(@"Automatic goes from your dark theme to your light theme with the iPhone's setting.");
	if (section == 2) return L(@"The background's transparency lets black show through. Text, cards and borders follow the background: dark text on a light colour, light text on a dark one.");
	if (section == 3) return L(@"Small drawings behind the messages, in the background's colour.");
	return nil;
}

- (void)patternToggled:(UISwitch *)s { [FGTheme setChatPattern:s.on]; }

- (NSArray<NSString *> *)chatKeys { return @[@"fg.giphy.off", @"fg.reads.off"]; }

- (void)chatToggled:(UISwitch *)s { [[NSUserDefaults standardUserDefaults] setBool:!s.on forKey:self.chatKeys[s.tag]]; }

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)indexPath {
	[tableView deselectRowAtIndexPath:indexPath animated:YES];
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	FGAppDelegate *app = (FGAppDelegate *)[UIApplication sharedApplication].delegate;
	if (indexPath.section == 1 || indexPath.section == 2) {
		NSString *side = indexPath.section == 1 ? @"dark" : @"light";
		NSString *row = self.colorRows[indexPath.row];
		if ([row isEqualToString:@"reset"]) {
			for (NSString *k in @[@"background", @"accent", @"received"]) [FGTheme setCustomColor:nil for:[NSString stringWithFormat:@"%@.%@", side, k]];
			if ([FGTheme refresh]) [app themeChanged:YES]; else [tableView reloadData];
			return;
		}
		NSString *key = [NSString stringWithFormat:@"%@.%@", side, row];
		NSString *title = L((@{@"background": @"Background colour", @"accent": @"Button colour", @"received": @"Received messages"}[row]));
		[self pickColor:title color:[FGTheme customColor:key] done:^(UIColor *color) {
			[FGTheme setCustomColor:color for:key];
			// The other palette's colour, not on screen now: the list shows it.
			if ([FGTheme refresh]) [app themeChanged:YES]; else [self.tableView reloadData];
		}];
		return;
	}
	if (indexPath.section == 0) {
		[FGTheme setMode:self.themes[indexPath.row]];
		if ([FGTheme refresh]) { [app themeChanged:YES]; return; }
	}
	else if (indexPath.section == 3) return;   // the switch does it
	else if (indexPath.section == 4) [d setInteger:indexPath.row + 3 forKey:@"fg.grid.columns"];
	[tableView reloadData];
}

@end

#pragma mark - Colour picker

// All the colours in one picture (the same as on Android): the hue from left to right; from
// white at the top, through the full colour in the middle, to black at the bottom.
@interface FGSpectrum : UIControl
@property (nonatomic) CGFloat hue, saturation, brightness;
@end

@implementation FGSpectrum

- (instancetype)initWithFrame:(CGRect)frame {
	if ((self = [super initWithFrame:frame])) {
		self.backgroundColor = [UIColor clearColor];
		self.contentMode = UIViewContentModeRedraw;
		self.layer.cornerRadius = 12;
		self.layer.masksToBounds = YES;
		self.isAccessibilityElement = YES;
		self.accessibilityLabel = L(@"Spectrum");
	}
	return self;
}

- (void)gradient:(NSArray<UIColor *> *)colors places:(const CGFloat *)places to:(CGPoint)end {
	NSMutableArray *cg = [NSMutableArray array];
	for (UIColor *c in colors) [cg addObject:(__bridge id)c.CGColor];
	CGColorSpaceRef space = CGColorSpaceCreateDeviceRGB();
	CGGradientRef g = CGGradientCreateWithColors(space, (__bridge CFArrayRef)cg, places);
	CGContextDrawLinearGradient(UIGraphicsGetCurrentContext(), g, CGPointZero, end, 0);
	CGGradientRelease(g);
	CGColorSpaceRelease(space);
}

- (void)drawRect:(CGRect)rect {
	CGFloat w = self.bounds.size.width, h = self.bounds.size.height;
	NSMutableArray *hues = [NSMutableArray array];
	for (int i = 0; i <= 6; i++) [hues addObject:[UIColor colorWithHue:i / 6.0 saturation:1 brightness:1 alpha:1]];
	[self gradient:hues places:NULL to:CGPointMake(w, 0)];
	CGFloat places[4] = {0, 0.5, 0.5, 1};
	[self gradient:@[[UIColor colorWithRed:1 green:1 blue:1 alpha:1], [UIColor colorWithRed:1 green:1 blue:1 alpha:0], [UIColor colorWithRed:0 green:0 blue:0 alpha:0], [UIColor colorWithRed:0 green:0 blue:0 alpha:1]]
		places:places to:CGPointMake(0, h)];
	// Where the colour is: exact on the edges of the colour solid, the nearest otherwise.
	CGFloat y = self.brightness >= 0.999 ? self.saturation * 0.5 : 0.5 + (1 - self.brightness) * 0.5;
	CGPoint p = CGPointMake(MIN(w - 10, MAX(10, self.hue * w)), MIN(h - 10, MAX(10, y * h)));
	UIBezierPath *ring = [UIBezierPath bezierPathWithOvalInRect:CGRectMake(p.x - 8, p.y - 8, 16, 16)];
	ring.lineWidth = 4;
	[[UIColor colorWithWhite:0 alpha:0.4] setStroke];
	[ring stroke];
	ring.lineWidth = 2;
	[[UIColor whiteColor] setStroke];
	[ring stroke];
}

- (void)take:(UITouch *)touch {
	CGPoint p = [touch locationInView:self];
	CGFloat x = MIN(1, MAX(0, p.x / MAX(1, self.bounds.size.width))), y = MIN(1, MAX(0, p.y / MAX(1, self.bounds.size.height)));
	self.hue = MIN(0.999, x);
	self.saturation = y < 0.5 ? y * 2 : 1;
	self.brightness = y < 0.5 ? 1 : 1 - (y - 0.5) * 2;
	[self setNeedsDisplay];
	[self sendActionsForControlEvents:UIControlEventValueChanged];
}

- (BOOL)beginTrackingWithTouch:(UITouch *)touch withEvent:(UIEvent *)event { [self take:touch]; return YES; }
- (BOOL)continueTrackingWithTouch:(UITouch *)touch withEvent:(UIEvent *)event { [self take:touch]; return YES; }
// The page around must not scroll while a colour is looked for.
- (BOOL)gestureRecognizerShouldBegin:(UIGestureRecognizer *)g { return ![g isKindOfClass:[UIPanGestureRecognizer class]]; }

@end

@interface FGColorPickerViewController () <UITextFieldDelegate>
@property (nonatomic, copy) void (^done)(UIColor *color);
@property (nonatomic) CGFloat hue, saturation, brightness, alpha;
@property (nonatomic, strong) UIView *preview;
@property (nonatomic, strong) UIStackView *stack;
@property (nonatomic, strong) FGSpectrum *spectrum;
@property (nonatomic, strong) NSArray<UISlider *> *sliders;
@property (nonatomic, strong) NSArray<UILabel *> *values;
@property (nonatomic, strong) UITextField *hex;
@end

@implementation FGColorPickerViewController

- (instancetype)initWithTitle:(NSString *)title color:(UIColor *)color done:(void (^)(UIColor *))done {
	if ((self = [super init])) {
		self.title = title;
		_done = [done copy];
		CGFloat h = 0, s = 0, b = 0, a = 1;
		if (![color getHue:&h saturation:&s brightness:&b alpha:&a]) { CGFloat w = 0; [color getWhite:&w alpha:&a]; b = w; }
		_hue = h; _saturation = s; _brightness = b; _alpha = a;
	}
	return self;
}

- (UIColor *)color { return [UIColor colorWithHue:self.hue saturation:self.saturation brightness:self.brightness alpha:self.alpha]; }

// Grey and white squares, seen through a transparent colour.
+ (UIImage *)checker {
	static UIImage *image;
	if (!image) {
		UIGraphicsBeginImageContextWithOptions(CGSizeMake(16, 16), YES, 0);
		[[UIColor colorWithWhite:0.92 alpha:1] setFill]; UIRectFill(CGRectMake(0, 0, 16, 16));
		[[UIColor colorWithWhite:0.7 alpha:1] setFill]; UIRectFill(CGRectMake(0, 0, 8, 8)); UIRectFill(CGRectMake(8, 8, 8, 8));
		image = UIGraphicsGetImageFromCurrentImageContext();
		UIGraphicsEndImageContext();
	}
	return image;
}

// The slider track drawn as the colours it goes through.
- (UIImage *)track:(NSArray<UIColor *> *)colors {
	CGSize size = CGSizeMake(240, 6);
	UIGraphicsBeginImageContextWithOptions(size, NO, 0);
	CGContextRef ctx = UIGraphicsGetCurrentContext();
	[[UIBezierPath bezierPathWithRoundedRect:CGRectMake(0, 0, size.width, size.height) cornerRadius:3] addClip];
	[[UIColor colorWithPatternImage:[FGColorPickerViewController checker]] setFill];
	UIRectFill(CGRectMake(0, 0, size.width, size.height));
	NSMutableArray *cg = [NSMutableArray array];
	for (UIColor *c in colors) [cg addObject:(__bridge id)c.CGColor];
	CGColorSpaceRef space = CGColorSpaceCreateDeviceRGB();
	CGGradientRef gradient = CGGradientCreateWithColors(space, (__bridge CFArrayRef)cg, NULL);
	CGContextDrawLinearGradient(ctx, gradient, CGPointZero, CGPointMake(size.width, 0), 0);
	CGGradientRelease(gradient);
	CGColorSpaceRelease(space);
	UIImage *image = [UIGraphicsGetImageFromCurrentImageContext() resizableImageWithCapInsets:UIEdgeInsetsMake(0, 3, 0, 3) resizingMode:UIImageResizingModeStretch];
	UIGraphicsEndImageContext();
	return image;
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.view.backgroundColor = [FGTheme background];
	self.navigationItem.rightBarButtonItem = [[UIBarButtonItem alloc] initWithTitle:L(@"Done") style:UIBarButtonItemStyleDone target:self action:@selector(finish)];

	UIScrollView *scroll = [UIScrollView new];
	scroll.translatesAutoresizingMaskIntoConstraints = NO;
	scroll.alwaysBounceVertical = YES;
	scroll.keyboardDismissMode = UIScrollViewKeyboardDismissModeOnDrag;
	[self.view addSubview:scroll];
	self.stack = [UIStackView new];
	self.stack.axis = UILayoutConstraintAxisVertical;
	self.stack.spacing = 14;
	self.stack.translatesAutoresizingMaskIntoConstraints = NO;
	[scroll addSubview:self.stack];
	[NSLayoutConstraint activateConstraints:@[
		[scroll.topAnchor constraintEqualToAnchor:self.view.topAnchor], [scroll.bottomAnchor constraintEqualToAnchor:self.view.bottomAnchor],
		[scroll.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor], [scroll.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor],
		[self.stack.topAnchor constraintEqualToAnchor:scroll.topAnchor constant:16], [self.stack.bottomAnchor constraintEqualToAnchor:scroll.bottomAnchor constant:-24],
		[self.stack.leadingAnchor constraintEqualToAnchor:scroll.leadingAnchor constant:16], [self.stack.widthAnchor constraintEqualToAnchor:scroll.widthAnchor constant:-32]]];

	// The sample: the colour on a checkerboard, with a button-like text on it.
	UIView *frame = [UIView new];
	frame.backgroundColor = [UIColor colorWithPatternImage:[FGColorPickerViewController checker]];
	frame.layer.cornerRadius = 14;
	frame.layer.masksToBounds = YES;
	frame.layer.borderWidth = 1;
	frame.layer.borderColor = [FGTheme border].CGColor;
	[frame.heightAnchor constraintEqualToConstant:90].active = YES;
	self.preview = [UIView new];
	self.preview.translatesAutoresizingMaskIntoConstraints = NO;
	[frame addSubview:self.preview];
	[NSLayoutConstraint activateConstraints:@[[self.preview.topAnchor constraintEqualToAnchor:frame.topAnchor], [self.preview.bottomAnchor constraintEqualToAnchor:frame.bottomAnchor],
		[self.preview.leadingAnchor constraintEqualToAnchor:frame.leadingAnchor], [self.preview.trailingAnchor constraintEqualToAnchor:frame.trailingAnchor]]];
	[self.stack addArrangedSubview:frame];

	// Any colour under the finger, then refined with the sliders.
	self.spectrum = [[FGSpectrum alloc] initWithFrame:CGRectZero];
	[self.spectrum.heightAnchor constraintEqualToConstant:170].active = YES;
	[self.spectrum addTarget:self action:@selector(pointed) forControlEvents:UIControlEventValueChanged];
	[self.stack addArrangedSubview:self.spectrum];

	// Ready-made colours.
	NSArray<NSNumber *> *presets = @[@0xffcc01, @0xff7400, @0xff3b30, @0xff2d92, @0xaf52de, @0x5856d6, @0x007aff, @0x32ade6, @0x34c759, @0x00c7be,
		@0x0f131a, @0x1c1c1e, @0x2c2c2e, @0x3a3a3c, @0x8e8e93, @0xd1d1d6, @0xf5f7fa, @0xffffff, @0x1a2a3a, @0x2a1a2e];
	UIStackView *grid = [UIStackView new];
	grid.axis = UILayoutConstraintAxisVertical;
	grid.spacing = 10;
	for (NSUInteger row = 0; row < presets.count / 10; row++) {
		UIStackView *line = [UIStackView new];
		line.distribution = UIStackViewDistributionFillEqually;
		line.spacing = 8;
		for (NSUInteger i = row * 10; i < row * 10 + 10; i++) {
			uint32_t v = presets[i].unsignedIntValue;
			UIButton *b = [UIButton buttonWithType:UIButtonTypeCustom];
			b.backgroundColor = [UIColor colorWithRed:((v >> 16) & 0xFF) / 255.0 green:((v >> 8) & 0xFF) / 255.0 blue:(v & 0xFF) / 255.0 alpha:1];
			b.layer.cornerRadius = 6;
			b.layer.borderWidth = 1;
			b.layer.borderColor = [FGTheme border].CGColor;
			b.tag = v;
			[b.heightAnchor constraintEqualToAnchor:b.widthAnchor].active = YES;
			[b addTarget:self action:@selector(preset:) forControlEvents:UIControlEventTouchUpInside];
			[line addArrangedSubview:b];
		}
		[grid addArrangedSubview:line];
	}
	[self.stack addArrangedSubview:grid];

	NSMutableArray *sliders = [NSMutableArray array], *values = [NSMutableArray array];
	for (NSString *name in @[@"Hue", @"Saturation", @"Intensity", @"Opacity"]) {
		UILabel *l = [FGTheme label:15 weight:UIFontWeightMedium color:[FGTheme text]];
		l.text = L(name);
		UILabel *v = [FGTheme label:15 weight:UIFontWeightRegular color:[FGTheme muted]];
		v.textAlignment = NSTextAlignmentRight;
		v.font = [UIFont monospacedDigitSystemFontOfSize:15 weight:UIFontWeightRegular];
		UIStackView *head = [[UIStackView alloc] initWithArrangedSubviews:@[l, v]];
		UISlider *s = [UISlider new];
		s.tag = sliders.count;
		[s addTarget:self action:@selector(slid:) forControlEvents:UIControlEventValueChanged];
		UIStackView *group = [[UIStackView alloc] initWithArrangedSubviews:@[head, s]];
		group.axis = UILayoutConstraintAxisVertical;
		group.spacing = 4;
		[self.stack addArrangedSubview:group];
		[sliders addObject:s];
		[values addObject:v];
	}
	self.sliders = sliders;
	self.values = values;

	UILabel *hexLabel = [FGTheme label:15 weight:UIFontWeightMedium color:[FGTheme text]];
	hexLabel.text = L(@"Code (hex)");
	self.hex = [FGTheme field:@"#RRGGBB"];
	self.hex.delegate = self;
	self.hex.returnKeyType = UIReturnKeyDone;
	self.hex.font = [UIFont monospacedDigitSystemFontOfSize:16 weight:UIFontWeightRegular];
	[self.hex addTarget:self action:@selector(typed) forControlEvents:UIControlEventEditingChanged];
	UIStackView *hexGroup = [[UIStackView alloc] initWithArrangedSubviews:@[hexLabel, self.hex]];
	hexGroup.axis = UILayoutConstraintAxisVertical;
	hexGroup.spacing = 6;
	[self.stack addArrangedSubview:hexGroup];
	UILabel *help = [FGTheme label:13 weight:UIFontWeightRegular color:[FGTheme muted]];
	[help fg_justify];
	help.text = L(@"Intensity goes from black to the full colour. Opacity is how much the colour covers what is behind it: for a background, black; lower, it gets darker.");
	[self.stack addArrangedSubview:help];
	[self update:YES];
}

- (NSString *)hexText {
	CGFloat r = 0, g = 0, b = 0, a = 1;
	[self.color getRed:&r green:&g blue:&b alpha:&a];
	NSString *t = [NSString stringWithFormat:@"#%02X%02X%02X", (int)lround(r * 255), (int)lround(g * 255), (int)lround(b * 255)];
	return a < 0.999 ? [t stringByAppendingFormat:@"%02X", (int)lround(a * 255)] : t;
}

- (void)update:(BOOL)hexToo {
	UIColor *c = self.color;
	self.preview.backgroundColor = c;
	self.spectrum.hue = self.hue; self.spectrum.saturation = self.saturation; self.spectrum.brightness = self.brightness;
	[self.spectrum setNeedsDisplay];
	CGFloat v[4] = {self.hue, self.saturation, self.brightness, self.alpha};
	for (NSUInteger i = 0; i < 4; i++) {
		self.sliders[i].value = v[i];
		self.values[i].text = i == 0 ? [NSString stringWithFormat:@"%.0f°", self.hue * 360] : [NSString stringWithFormat:@"%.0f %%", v[i] * 100];
	}
	NSMutableArray *hues = [NSMutableArray array];
	for (int i = 0; i <= 6; i++) [hues addObject:[UIColor colorWithHue:i / 6.0 saturation:MAX(self.saturation, 0.6) brightness:MAX(self.brightness, 0.6) alpha:1]];
	NSArray *tracks = @[hues,
		@[[UIColor colorWithHue:self.hue saturation:0 brightness:self.brightness alpha:1], [UIColor colorWithHue:self.hue saturation:1 brightness:self.brightness alpha:1]],
		@[[UIColor blackColor], [UIColor colorWithHue:self.hue saturation:self.saturation brightness:1 alpha:1]],
		@[[UIColor colorWithHue:self.hue saturation:self.saturation brightness:self.brightness alpha:0], [UIColor colorWithHue:self.hue saturation:self.saturation brightness:self.brightness alpha:1]]];
	for (NSUInteger i = 0; i < 4; i++) {
		UIImage *t = [self track:tracks[i]];
		[self.sliders[i] setMinimumTrackImage:t forState:UIControlStateNormal];
		[self.sliders[i] setMaximumTrackImage:t forState:UIControlStateNormal];
	}
	if (hexToo) self.hex.text = self.hexText;
}

- (void)pointed {
	if (self.spectrum.saturation > 0.01) self.hue = self.spectrum.hue;   // white keeps the hue
	self.saturation = self.spectrum.saturation; self.brightness = self.spectrum.brightness;
	[self update:YES];
}

- (void)slid:(UISlider *)s {
	if (s.tag == 0) self.hue = s.value;
	else if (s.tag == 1) self.saturation = s.value;
	else if (s.tag == 2) self.brightness = s.value;
	else self.alpha = s.value;
	[self update:YES];
}

- (void)preset:(UIButton *)b {
	CGFloat a = self.alpha, h = 0, s = 0, v = 0, x = 0;
	[b.backgroundColor getHue:&h saturation:&s brightness:&v alpha:&x];
	if (s > 0.01) self.hue = h;   // a grey keeps the hue the sliders had
	self.saturation = s; self.brightness = v; self.alpha = a;
	[self update:YES];
}

// #RGB, #RRGGBB or #RRGGBBAA.
- (void)typed {
	NSString *t = [[self.hex.text stringByReplacingOccurrencesOfString:@"#" withString:@""] stringByTrimmingCharactersInSet:[NSCharacterSet whitespaceCharacterSet]];
	if (t.length == 3) t = [NSString stringWithFormat:@"%C%C%C%C%C%C", [t characterAtIndex:0], [t characterAtIndex:0], [t characterAtIndex:1], [t characterAtIndex:1], [t characterAtIndex:2], [t characterAtIndex:2]];
	unsigned int v = 0;
	NSScanner *scan = [NSScanner scannerWithString:t];
	if ((t.length != 6 && t.length != 8) || ![scan scanHexInt:&v] || !scan.isAtEnd) return;
	CGFloat a = self.alpha;
	if (t.length == 8) { a = (v & 0xFF) / 255.0; v >>= 8; }
	UIColor *c = [UIColor colorWithRed:((v >> 16) & 0xFF) / 255.0 green:((v >> 8) & 0xFF) / 255.0 blue:(v & 0xFF) / 255.0 alpha:1];
	CGFloat h = 0, s = 0, b = 0, x = 0;
	[c getHue:&h saturation:&s brightness:&b alpha:&x];
	if (s > 0.01) self.hue = h;
	self.saturation = s; self.brightness = b; self.alpha = a;
	[self update:NO];
}

- (BOOL)textFieldShouldReturn:(UITextField *)textField { [textField resignFirstResponder]; return NO; }

- (void)finish {
	[self.view endEditing:YES];
	UIColor *c = self.color;
	[self.navigationController popViewControllerAnimated:NO];
	self.done(c);
}

@end
