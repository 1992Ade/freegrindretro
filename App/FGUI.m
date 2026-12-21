#import "FG.h"
#import <LocalAuthentication/LocalAuthentication.h>

#pragma mark - Icons (drawn in code, original designs)

@implementation FGIcons

+ (UIImage *)draw:(CGSize)size template:(BOOL)tmpl block:(void (^)(void))block {
	UIGraphicsBeginImageContextWithOptions(size, NO, 0);
	block();
	UIImage *img = UIGraphicsGetImageFromCurrentImageContext();
	UIGraphicsEndImageContext();
	return tmpl ? [img imageWithRenderingMode:UIImageRenderingModeAlwaysTemplate] : [img imageWithRenderingMode:UIImageRenderingModeAlwaysOriginal];
}

+ (UIImage *)pin {
	return [self draw:CGSizeMake(22, 24) template:YES block:^{
		[[UIColor blackColor] setFill];
		UIBezierPath *p = [UIBezierPath bezierPath];
		[p moveToPoint:CGPointMake(11, 23)];
		[p addCurveToPoint:CGPointMake(3, 9) controlPoint1:CGPointMake(7, 18) controlPoint2:CGPointMake(3, 13)];
		[p addArcWithCenter:CGPointMake(11, 9) radius:8 startAngle:M_PI endAngle:0 clockwise:YES];
		[p addCurveToPoint:CGPointMake(11, 23) controlPoint1:CGPointMake(19, 13) controlPoint2:CGPointMake(15, 18)];
		[p closePath];
		[p appendPath:[[UIBezierPath bezierPathWithOvalInRect:CGRectMake(8, 6, 6, 6)] bezierPathByReversingPath]];
		[p fill];
	}];
}

+ (UIImage *)sliders {
	return [self draw:CGSizeMake(24, 22) template:YES block:^{
		[[UIColor blackColor] set];
		CGFloat ys[3] = {4, 11, 18}, xs[3] = {15, 7, 12};
		for (int i = 0; i < 3; i++) {
			UIBezierPath *l = [UIBezierPath bezierPath];
			[l moveToPoint:CGPointMake(2, ys[i])]; [l addLineToPoint:CGPointMake(22, ys[i])];
			l.lineWidth = 2; l.lineCapStyle = kCGLineCapRound; [l stroke];
			[[UIBezierPath bezierPathWithOvalInRect:CGRectMake(xs[i] - 3, ys[i] - 3, 6, 6)] fill];
		}
	}];
}

+ (UIImage *)terminal {
	return [self draw:CGSizeMake(24, 22) template:YES block:^{
		[[UIColor blackColor] set];
		UIBezierPath *box = [UIBezierPath bezierPathWithRoundedRect:CGRectMake(1.5, 2.5, 21, 17) cornerRadius:3];
		box.lineWidth = 2; [box stroke];
		UIBezierPath *p = [UIBezierPath bezierPath];
		[p moveToPoint:CGPointMake(6, 8)]; [p addLineToPoint:CGPointMake(10, 11)]; [p addLineToPoint:CGPointMake(6, 14)];
		[p moveToPoint:CGPointMake(12, 15)]; [p addLineToPoint:CGPointMake(18, 15)];
		p.lineWidth = 2; p.lineCapStyle = kCGLineCapRound; p.lineJoinStyle = kCGLineJoinRound; [p stroke];
	}];
}

+ (UIImage *)star:(BOOL)filled {
	return [self draw:CGSizeMake(22, 22) template:NO block:^{
		UIBezierPath *p = [UIBezierPath bezierPath];
		for (int i = 0; i < 10; i++) {
			CGFloat r = i % 2 ? 4.5 : 10, a = -M_PI_2 + i * M_PI / 5;
			CGPoint pt = CGPointMake(11 + r * cos(a), 11.5 + r * sin(a));
			i ? [p addLineToPoint:pt] : [p moveToPoint:pt];
		}
		[p closePath];
		if (filled) { [[FGTheme accent] setFill]; [p fill]; }
		else { [[FGTheme muted] setStroke]; p.lineWidth = 1.5; [p stroke]; }
	}];
}

+ (UIImage *)dot:(UIColor *)color {
	return [self draw:CGSizeMake(22, 22) template:NO block:^{
		[color setFill];
		[[UIBezierPath bezierPathWithOvalInRect:CGRectMake(5, 5, 12, 12)] fill];
	}];
}

+ (UIColor *)rightNowColor { return [UIColor colorWithRed:0.46 green:0.49 blue:1 alpha:1]; }
+ (UIColor *)readColor { return [UIColor colorWithRed:0.33 green:0.74 blue:0.92 alpha:1]; }

+ (UIImage *)stroked:(CGSize)size width:(CGFloat)width color:(nullable UIColor *)color path:(void (^)(UIBezierPath *p))build {
	return [self draw:size template:color == nil block:^{
		[(color ?: [UIColor blackColor]) set];
		UIBezierPath *p = [UIBezierPath bezierPath];
		build(p);
		p.lineWidth = width;
		p.lineCapStyle = kCGLineCapRound;
		p.lineJoinStyle = kCGLineJoinRound;
		[p stroke];
	}];
}

+ (UIImage *)up {
	return [self stroked:CGSizeMake(22, 22) width:2.2 color:nil path:^(UIBezierPath *p) {
		[p moveToPoint:CGPointMake(3, 2.5)]; [p addLineToPoint:CGPointMake(19, 2.5)];
		[p moveToPoint:CGPointMake(11, 20)]; [p addLineToPoint:CGPointMake(11, 7)];
		[p moveToPoint:CGPointMake(5, 13)]; [p addLineToPoint:CGPointMake(11, 7)]; [p addLineToPoint:CGPointMake(17, 13)];
	}];
}

+ (UIImage *)bubble {
	return [self stroked:CGSizeMake(24, 22) width:2 color:nil path:^(UIBezierPath *p) {
		[p appendPath:[UIBezierPath bezierPathWithRoundedRect:CGRectMake(2, 2, 20, 14) cornerRadius:5]];
		[p moveToPoint:CGPointMake(7, 16)]; [p addLineToPoint:CGPointMake(6, 20.5)]; [p addLineToPoint:CGPointMake(12, 16)];
	}];
}

+ (UIImage *)person {
	return [self stroked:CGSizeMake(22, 22) width:2 color:nil path:^(UIBezierPath *p) {
		[p appendPath:[UIBezierPath bezierPathWithOvalInRect:CGRectMake(7, 2, 8, 8)]];
		[p moveToPoint:CGPointMake(3, 20)];
		[p addCurveToPoint:CGPointMake(19, 20) controlPoint1:CGPointMake(4, 11) controlPoint2:CGPointMake(18, 11)];
	}];
}

+ (void)cross:(UIBezierPath *)p { [p moveToPoint:CGPointMake(3, 3)]; [p addLineToPoint:CGPointMake(21, 21)]; }

+ (UIImage *)pushpin:(BOOL)crossed {
	return [self stroked:CGSizeMake(24, 24) width:2 color:nil path:^(UIBezierPath *p) {
		[p moveToPoint:CGPointMake(8, 3)]; [p addLineToPoint:CGPointMake(16, 3)];
		[p moveToPoint:CGPointMake(9, 3)]; [p addLineToPoint:CGPointMake(9, 9)]; [p addLineToPoint:CGPointMake(6, 14)];
		[p addLineToPoint:CGPointMake(18, 14)]; [p addLineToPoint:CGPointMake(15, 9)]; [p addLineToPoint:CGPointMake(15, 3)];
		[p moveToPoint:CGPointMake(12, 14)]; [p addLineToPoint:CGPointMake(12, 21)];
		if (crossed) [self cross:p];
	}];
}

+ (UIImage *)bell:(BOOL)crossed {
	return [self stroked:CGSizeMake(24, 24) width:2 color:nil path:^(UIBezierPath *p) {
		[p moveToPoint:CGPointMake(4, 17)]; [p addLineToPoint:CGPointMake(20, 17)];
		[p moveToPoint:CGPointMake(6, 17)]; [p addLineToPoint:CGPointMake(6, 10)];
		[p addArcWithCenter:CGPointMake(12, 10) radius:6 startAngle:M_PI endAngle:0 clockwise:YES];
		[p addLineToPoint:CGPointMake(18, 17)];
		[p moveToPoint:CGPointMake(10, 20.5)]; [p addLineToPoint:CGPointMake(14, 20.5)];
		if (crossed) [self cross:p];
	}];
}

+ (UIImage *)trash {
	return [self stroked:CGSizeMake(24, 24) width:2 color:nil path:^(UIBezierPath *p) {
		[p moveToPoint:CGPointMake(4, 6)]; [p addLineToPoint:CGPointMake(20, 6)];
		[p moveToPoint:CGPointMake(9, 6)]; [p addLineToPoint:CGPointMake(9, 3)]; [p addLineToPoint:CGPointMake(15, 3)]; [p addLineToPoint:CGPointMake(15, 6)];
		[p moveToPoint:CGPointMake(6, 6)]; [p addLineToPoint:CGPointMake(7, 21)]; [p addLineToPoint:CGPointMake(17, 21)]; [p addLineToPoint:CGPointMake(18, 6)];
		[p moveToPoint:CGPointMake(10, 10)]; [p addLineToPoint:CGPointMake(10, 17)];
		[p moveToPoint:CGPointMake(14, 10)]; [p addLineToPoint:CGPointMake(14, 17)];
	}];
}

+ (UIImage *)envelope:(UIColor *)color {
	return [self stroked:CGSizeMake(22, 22) width:1.8 color:color path:^(UIBezierPath *p) {
		[p appendPath:[UIBezierPath bezierPathWithRoundedRect:CGRectMake(2, 4.5, 18, 13) cornerRadius:2.5]];
		[p moveToPoint:CGPointMake(3, 6.5)]; [p addLineToPoint:CGPointMake(11, 12)]; [p addLineToPoint:CGPointMake(19, 6.5)];
	}];
}

+ (UIImage *)checks:(UIColor *)color {
	return [self stroked:CGSizeMake(24, 22) width:2 color:color path:^(UIBezierPath *p) {
		[p moveToPoint:CGPointMake(2, 12)]; [p addLineToPoint:CGPointMake(6.5, 16.5)]; [p addLineToPoint:CGPointMake(15.5, 6)];
		[p moveToPoint:CGPointMake(10.5, 15)]; [p addLineToPoint:CGPointMake(12, 16.5)]; [p addLineToPoint:CGPointMake(21.5, 6)];
	}];
}

+ (UIImage *)house:(UIColor *)color {
	return [self stroked:CGSizeMake(22, 22) width:1.8 color:color path:^(UIBezierPath *p) {
		[p moveToPoint:CGPointMake(2, 11)]; [p addLineToPoint:CGPointMake(11, 3)]; [p addLineToPoint:CGPointMake(20, 11)];
		[p moveToPoint:CGPointMake(5, 9)]; [p addLineToPoint:CGPointMake(5, 19)]; [p addLineToPoint:CGPointMake(17, 19)]; [p addLineToPoint:CGPointMake(17, 9)];
	}];
}

+ (UIImage *)slidersColored:(UIColor *)color {
	UIImage *mask = [self sliders];
	return [self draw:mask.size template:NO block:^{
		[color setFill];
		CGRect r = CGRectMake(0, 0, mask.size.width, mask.size.height);
		UIRectFill(r);
		[mask drawInRect:r blendMode:kCGBlendModeDestinationIn alpha:1];
	}];
}

// Crossed-out eye, for a photo hidden until it is tapped.
+ (UIImage *)hiddenPhoto {
	return [self draw:CGSizeMake(64, 64) template:NO block:^{
		[[FGTheme muted] setStroke];
		UIBezierPath *p = [UIBezierPath bezierPath];
		[p moveToPoint:CGPointMake(16, 32)];
		[p addQuadCurveToPoint:CGPointMake(48, 32) controlPoint:CGPointMake(32, 14)];
		[p addQuadCurveToPoint:CGPointMake(16, 32) controlPoint:CGPointMake(32, 50)];
		[p appendPath:[UIBezierPath bezierPathWithOvalInRect:CGRectMake(27, 27, 10, 10)]];
		[p moveToPoint:CGPointMake(18, 46)]; [p addLineToPoint:CGPointMake(46, 18)];
		p.lineWidth = 2.5; p.lineCapStyle = kCGLineCapRound; [p stroke];
	}];
}

// Right Now: a splash of three drops.
+ (UIImage *)jet:(UIColor *)color {
	return [self draw:CGSizeMake(24, 24) template:color == nil block:^{
		[(color ?: [UIColor blackColor]) setFill];
		CGContextRef c = UIGraphicsGetCurrentContext();
		CGFloat drops[3][4] = {{16.37, 7.63, 1.05, -2.356}, {5.65, 6.6, 0.66, -3.019}, {17.4, 18.35, 0.66, -1.693}};   // centre x, y, scale, tilt
		for (int i = 0; i < 3; i++) {
			CGContextSaveGState(c);
			CGContextTranslateCTM(c, drops[i][0], drops[i][1]);
			CGContextRotateCTM(c, drops[i][3]);
			CGContextScaleCTM(c, drops[i][2], drops[i][2]);
			UIBezierPath *p = [UIBezierPath bezierPath];
			[p moveToPoint:CGPointMake(0, -14)];
			[p addCurveToPoint:CGPointMake(4.4, 0) controlPoint1:CGPointMake(1.2, -9) controlPoint2:CGPointMake(4.4, -4)];
			[p addArcWithCenter:CGPointZero radius:4.4 startAngle:0 endAngle:M_PI clockwise:YES];
			[p addCurveToPoint:CGPointMake(0, -14) controlPoint1:CGPointMake(-4.4, -4) controlPoint2:CGPointMake(-1.2, -9)];
			[p closePath];
			[p fill];
			CGContextRestoreGState(c);
		}
	}];
}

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

@interface FGChecklistViewController ()
@property (nonatomic, strong) NSArray<NSArray *> *options;   // @[value, label]
@property (nonatomic, strong) NSMutableArray *selected;
@property (nonatomic, copy) void (^onChange)(NSArray *);
@end

@implementation FGChecklistViewController

- (instancetype)initWithTitle:(NSString *)title options:(NSArray<NSArray *> *)options selected:(NSArray *)selected onChange:(void (^)(NSArray *))onChange {
	if ((self = [super initWithStyle:UITableViewStyleGrouped])) {
		self.title = title;
		_options = options;
		_selected = [selected mutableCopy] ?: [NSMutableArray array];
		_onChange = [onChange copy];
	}
	return self;
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.tableView.backgroundColor = [FGTheme background];
	self.navigationItem.rightBarButtonItem = [[UIBarButtonItem alloc] initWithTitle:L(@"Clear") style:UIBarButtonItemStylePlain target:self action:@selector(clear)];
}

- (void)clear { [self.selected removeAllObjects]; self.onChange(self.selected); [self.tableView reloadData]; }

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return self.options.count; }

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section {
	return L(@"Nothing selected = no filter.");
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
	UITableViewCell *cell = [[UITableViewCell alloc] initWithStyle:UITableViewCellStyleDefault reuseIdentifier:nil];
	cell.backgroundColor = [FGTheme surface];
	cell.textLabel.textColor = [FGTheme text];
	cell.tintColor = [FGTheme accent];
	NSArray *o = self.options[indexPath.row];
	cell.textLabel.text = L(o[1]);
	cell.accessoryType = [self.selected containsObject:o[0]] ? UITableViewCellAccessoryCheckmark : UITableViewCellAccessoryNone;
	return cell;
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)indexPath {
	[tableView deselectRowAtIndexPath:indexPath animated:YES];
	id v = self.options[indexPath.row][0];
	if ([self.selected containsObject:v]) [self.selected removeObject:v]; else [self.selected addObject:v];
	self.onChange(self.selected);
	[tableView reloadRowsAtIndexPaths:@[indexPath] withRowAnimation:UITableViewRowAnimationNone];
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
		UISegmentedControl *mode = [[UISegmentedControl alloc] initWithItems:@[L(@"Photo"), L(@"View once")]];
		mode.selectedSegmentIndex = 0;
		[mode addTarget:self action:@selector(modeChanged:) forControlEvents:UIControlEventValueChanged];
		self.navigationItem.titleView = mode;
	}
	[self load];
}

- (void)modeChanged:(UISegmentedControl *)s { self.viewOnce = s.selectedSegmentIndex == 1; }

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
	[FGAPI drawer:^(id json, NSInteger s, NSError *e) {
		NSArray *list = [json isKindOfClass:[NSArray class]] ? json : [FGUtil value:json path:@"media"];
		NSMutableArray *images = [NSMutableArray array];
		for (NSDictionary *m in FGDicts(list)) {
			if ([m isKindOfClass:[NSDictionary class]] && ![[FGUtil str:m[@"contentType"]] hasPrefix:@"video"]) [images addObject:m];
		}
		self.media = images;
		if (e) [FGUtil alert:self title:L(@"Could not load your photos") message:e.localizedDescription];
		[self.collectionView reloadData];
	}];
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
	self.tableView.rowHeight = 60;
	self.profiles = [NSMutableDictionary dictionary];
	[FGAPI hidden:^(id json, NSInteger s, NSError *e) {
		self.ids = [NSMutableArray array];
		for (NSDictionary *h in FGDicts([FGUtil value:json path:@"hides"])) [self.ids addObject:[FGUtil str:h[@"profileId"]]];
		[self.tableView reloadData];
		[FGAPI profiles:self.ids completion:^(id pj, NSInteger ps, NSError *pe) {
			for (NSDictionary *p in FGDicts([FGUtil value:pj path:@"profiles"])) self.profiles[[FGUtil str:p[@"profileId"]]] = p;
			[self.tableView reloadData];
		}];
	}];
}

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return self.ids.count; }

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section {
	return self.ids.count ? L(@"Hidden profiles don't appear in your grid. Swipe left to unhide.") : L(@"No hidden profiles.");
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
	UITableViewCell *cell = [[UITableViewCell alloc] initWithStyle:UITableViewCellStyleSubtitle reuseIdentifier:nil];
	cell.backgroundColor = [FGTheme surface];
	cell.textLabel.textColor = [FGTheme text];
	cell.detailTextLabel.textColor = [FGTheme muted];
	NSString *pid = self.ids[indexPath.row];
	NSDictionary *p = self.profiles[pid];
	NSString *name = [FGUtil str:p[@"displayName"]];
	cell.textLabel.text = name.length ? name : L(@"Profile");
	cell.detailTextLabel.text = [@"ID " stringByAppendingString:pid];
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
		[self.tableView reloadData];
	}];
}

@end

#pragma mark - Display settings

@implementation FGDisplaySettingsViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = L(@"Display");
	self.tableView.backgroundColor = [FGTheme background];
}

- (NSInteger)numberOfSectionsInTableView:(UITableView *)tableView { return 3; }

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return section == 1 ? 3 : section == 0 ? 2 : 3; }

- (NSString *)tableView:(UITableView *)tableView titleForHeaderInSection:(NSInteger)section {
	return L((@[@"Units", @"Grid columns", @"Chat"][section]));
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
	UITableViewCell *cell = [[UITableViewCell alloc] initWithStyle:UITableViewCellStyleDefault reuseIdentifier:nil];
	cell.backgroundColor = [FGTheme surface];
	cell.textLabel.textColor = [FGTheme text];
	cell.tintColor = [FGTheme accent];
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	if (indexPath.section == 0) {
		BOOL imperial = [d boolForKey:@"fg.imperial"];
		cell.textLabel.text = indexPath.row == 0 ? L(@"Metric (km, cm, kg)") : L(@"Imperial (mi, ft, lb)");
		cell.accessoryType = (indexPath.row == 1) == imperial ? UITableViewCellAccessoryCheckmark : UITableViewCellAccessoryNone;
	} else if (indexPath.section == 1) {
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
	return section == 2 ? L(@"GIF search off: the button is hidden and the app never contacts GIPHY.") : nil;
}

- (NSArray<NSString *> *)chatKeys { return @[@"fg.giphy.off", @"fg.reads.off", @"fg.typing.off"]; }

- (void)chatToggled:(UISwitch *)s { [[NSUserDefaults standardUserDefaults] setBool:!s.on forKey:self.chatKeys[s.tag]]; }

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)indexPath {
	[tableView deselectRowAtIndexPath:indexPath animated:YES];
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	if (indexPath.section == 0) [d setBool:indexPath.row == 1 forKey:@"fg.imperial"];
	else if (indexPath.section == 1) [d setInteger:indexPath.row + 3 forKey:@"fg.grid.columns"];
	[tableView reloadData];
}

@end
