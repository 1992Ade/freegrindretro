#import "FG.h"

#pragma mark - Grid cell

@interface FGProfileCell : UICollectionViewCell
@property (nonatomic, strong) UIImageView *photo;
@property (nonatomic, strong) CAGradientLayer *shade;
@property (nonatomic, strong) UILabel *name;
@property (nonatomic, strong) UILabel *meta;        // last seen and distance, above the name
@property (nonatomic, strong) UIView *dot;
@property (nonatomic, strong) UILabel *badge;
@property (nonatomic, strong) UIImageView *mark;    // Right Now
@property (nonatomic, strong) UIImageView *star;    // favorite, top left before the splash
@property (nonatomic, strong) UIImageView *plane;   // travelling: instead of the dot
@end

@implementation FGProfileCell

- (instancetype)initWithFrame:(CGRect)frame {
	if ((self = [super initWithFrame:frame])) {
		self.contentView.backgroundColor = [FGTheme surface2];
		self.contentView.layer.cornerRadius = 6;
		self.contentView.clipsToBounds = YES;
		_photo = [UIImageView new];
		_photo.contentMode = UIViewContentModeScaleAspectFill;
		_photo.clipsToBounds = YES;
		[self.contentView addSubview:_photo];
		_shade = [CAGradientLayer layer];
		_shade.colors = @[(id)[UIColor clearColor].CGColor, (id)[[UIColor blackColor] colorWithAlphaComponent:0.8].CGColor];
		[self.contentView.layer addSublayer:_shade];
		_dot = [UIView new];
		_dot.layer.cornerRadius = 4;
		_dot.backgroundColor = [FGTheme online];
		[self.contentView addSubview:_dot];
		_meta = [UILabel new];
		_meta.textColor = [UIColor colorWithWhite:1 alpha:0.85];
		_meta.adjustsFontSizeToFitWidth = YES;
		_meta.minimumScaleFactor = 0.75;
		[self.contentView addSubview:_meta];
		_name = [UILabel new];
		_name.textColor = [UIColor whiteColor];
		[self.contentView addSubview:_name];
		_badge = [UILabel new];
		_badge.backgroundColor = [FGTheme accent];
		_badge.textColor = [FGTheme accentText];
		_badge.font = [UIFont systemFontOfSize:11 weight:UIFontWeightBold];
		_badge.textAlignment = NSTextAlignmentCenter;
		_badge.layer.cornerRadius = 9;
		_badge.clipsToBounds = YES;
		[self.contentView addSubview:_badge];
		_star = [[UIImageView alloc] initWithImage:[FGIcons star:YES]];
		_star.contentMode = UIViewContentModeScaleAspectFit;
		_star.layer.shadowColor = [UIColor blackColor].CGColor;
		_star.layer.shadowOpacity = 0.6;
		_star.layer.shadowRadius = 1.5;
		_star.layer.shadowOffset = CGSizeZero;
		[self.contentView addSubview:_star];
		_mark = [[UIImageView alloc] initWithImage:[FGIcons jet:[FGIcons rightNowColor]]];
		_mark.contentMode = UIViewContentModeScaleAspectFit;
		[self.contentView addSubview:_mark];
		_plane = [UIImageView new];
		_plane.contentMode = UIViewContentModeScaleAspectFit;
		[self.contentView addSubview:_plane];
	}
	return self;
}

- (void)layoutSubviews {
	[super layoutSubviews];
	CGFloat w = self.contentView.bounds.size.width, h = self.contentView.bounds.size.height;
	BOOL small = w < 80;
	CGFloat pad = small ? 4 : 6, line = small ? 13 : 16;
	self.photo.frame = self.contentView.bounds;
	[CATransaction begin];
	[CATransaction setDisableActions:YES];
	self.shade.frame = CGRectMake(0, h * 0.5, w, h * 0.5);
	[CATransaction commit];
	self.name.font = [UIFont systemFontOfSize:small ? 10 : 12 weight:UIFontWeightSemibold];
	self.meta.font = [UIFont systemFontOfSize:small ? 9 : 11];
	CGFloat bottom = h - 4;
	if (self.name.text.length) {
		self.name.frame = CGRectMake(pad, bottom - line, w - 2 * pad, line);
		bottom -= line;
	} else self.name.frame = CGRectZero;
	CGFloat x = pad;
	if (!self.dot.hidden) {
		self.dot.frame = CGRectMake(pad, bottom - line / 2 - 4, 8, 8);
		x += 11;
	} else if (!self.plane.hidden) {
		self.plane.frame = CGRectMake(pad - 1, bottom - line / 2 - 6, 12, 12);
		x += 13;
	}
	self.meta.frame = CGRectMake(x, bottom - line, w - x - pad, line);
	CGFloat bw = MAX(18, [self.badge sizeThatFits:CGSizeMake(60, 18)].width + 8);
	self.badge.frame = CGRectMake(w - bw - 4, 4, bw, 18);
	CGFloat icon = small ? 14 : 18, left = 4;
	if (!self.star.hidden) { self.star.frame = CGRectMake(left, 4, icon, icon); left += icon + 2; }
	self.mark.frame = CGRectMake(left, 4, icon, icon);
}

- (void)configure:(NSDictionary *)p {
	NSString *hash = [FGUtil str:p[@"primaryMediaHash"]];
	NSString *url = [FGUtil str:p[@"primaryImageUrl"]];
	if (!url.length && hash.length) url = [FGUtil thumbURL:hash];
	[self.photo fg_setURL:url placeholder:url.length ? nil : [FGIcons noPhoto]];
	self.name.text = [FGUtil str:p[@"displayName"]];
	BOOL online = [FGUtil isOnline:p[@"onlineUntil"]];
	BOOL visiting = FGFlag(p[@"isVisiting"]);
	self.dot.hidden = !online || visiting;
	self.plane.hidden = !visiting;
	if (visiting) self.plane.image = [FGPeople planeOnline:online];
	NSMutableArray *meta = [NSMutableArray array];
	if (!online && FGDbl(p[@"lastOnline"]) > 0) [meta addObject:[FGUtil agoText:p[@"lastOnline"]]];
	NSString *distance = [FGUtil distanceText:p[@"distanceMeters"]];
	if (distance.length) [meta addObject:distance];
	self.meta.text = [meta componentsJoinedByString:@" · "];
	self.mark.hidden = ![FGPeople rightNowIn:p].boolValue;
	// The grid says it ("isFavorite", older "favorite"); a star set since then counts too.
	NSNumber *known = [FGPeople knownFavorite:[FGUtil str:p[@"profileId"]]];   // changed on a profile since the grid loaded
	self.star.hidden = !(known ? known.boolValue : FGFlag(p[@"isFavorite"]) || FGFlag(p[@"favorite"]));
	[self setNeedsLayout];
	NSInteger unread = (NSInteger)FGInt(p[@"unreadCount"]);
	self.badge.hidden = unread == 0;
	self.badge.text = [NSString stringWithFormat:@"%ld", (long)unread];
	[self setNeedsLayout];
}

@end

#pragma mark - Grid

@interface FGGridViewController () <UICollectionViewDataSource, UICollectionViewDelegateFlowLayout>
@property (nonatomic, strong) UICollectionView *grid;
@property (nonatomic, strong) NSMutableArray<NSDictionary *> *profiles;
@property (nonatomic) NSInteger nextPage;
@property (nonatomic) BOOL reloadAfter;   // filters changed while a page was loading
@property (nonatomic) BOOL loading;
@property (nonatomic) NSInteger pagesLoaded;      // pages in the grid, asked again by a quiet refresh
@property (nonatomic) BOOL quiet;                 // a quiet refresh on its way
@property (nonatomic) NSInteger walked;           // +[FGAPI foreignCascades] when the pages were last asked from the first one
@property (nonatomic) NSInteger generation;       // goes up at each reload: a quiet refresh from before is dropped
@property (nonatomic) CFAbsoluteTime refreshedAt; // the grid's last full answer
@property (nonatomic, copy, nullable) void (^pendingSwap)(void);   // a refreshed list waiting for the grid to stop
@property (nonatomic, strong) UILabel *empty;
@property (nonatomic) BOOL topShown;
@property (nonatomic, strong) UIButton *pinButton, *topButton, *slidersButton;
@end

@implementation FGGridViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.view.backgroundColor = [FGTheme background];
	self.profiles = [NSMutableArray array];

	UICollectionViewFlowLayout *layout = [UICollectionViewFlowLayout new];
	layout.minimumInteritemSpacing = 2;
	layout.minimumLineSpacing = 2;
	self.grid = [[UICollectionView alloc] initWithFrame:self.view.bounds collectionViewLayout:layout];
	self.grid.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
	self.grid.backgroundColor = [FGTheme background];
	self.grid.dataSource = self;
	self.grid.delegate = self;
	self.grid.alwaysBounceVertical = YES;
	self.grid.contentInset = UIEdgeInsetsMake(2, 2, 2, 2);
	[self.grid registerClass:[FGProfileCell class] forCellWithReuseIdentifier:@"p"];
	UIRefreshControl *refresh = [UIRefreshControl new];
	[refresh addTarget:self action:@selector(reload) forControlEvents:UIControlEventValueChanged];
	self.grid.refreshControl = refresh;
	[self.view addSubview:self.grid];
	// One tap opens the profile, two taps the conversation.
	UITapGestureRecognizer *twice = [[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(doubleTapped:)];
	twice.numberOfTapsRequired = 2;
	twice.delaysTouchesBegan = YES;
	[self.grid addGestureRecognizer:twice];
	[[NSNotificationCenter defaultCenter] addObserver:self selector:@selector(startOver) name:@"FGGridReload" object:nil];

	self.empty = [FGTheme label:15 weight:UIFontWeightRegular color:[FGTheme muted]];
	self.empty.numberOfLines = 0;
	self.empty.textAlignment = NSTextAlignmentCenter;
	self.empty.hidden = YES;
	[self.view addSubview:self.empty];
	[NSLayoutConstraint activateConstraints:@[
		[self.empty.centerYAnchor constraintEqualToAnchor:self.view.centerYAnchor],
		[self.empty.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor constant:30],
		[self.empty.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor constant:-30],
	]];

	// Top bar: location pin on the left, quick filters in the middle,
	// terminal and full filters on the right.
	[self refreshLeft];
	UIButton *terminal = [FGBar button:@"terminal" label:L(@"Terminal") target:self action:@selector(terminal)];
	self.slidersButton = [FGBar button:@"sliders" label:L(@"Filters") target:self action:@selector(filters)];
	self.navigationItem.rightBarButtonItem = [FGBar right:@[terminal, self.slidersButton]];
	[self buildQuickFilters];
	[[FGLocation shared] refresh:^(NSString *geohash) { [self reload]; }];
}

- (void)refreshLeft {
	if (!self.pinButton) {
		self.pinButton = [FGBar button:@"pin" label:L(@"Location") target:self action:@selector(location)];
		self.topButton = [FGBar button:@"up" label:L(@"Back to top") target:self action:@selector(scrollToTop)];
		self.navigationItem.leftBarButtonItem = [FGBar left:@[self.pinButton, self.topButton]];
	}
	self.pinButton.tintColor = [FGLocation shared].manual ? [FGTheme accent] : [FGTheme text];
	// Always there, so that nothing in the bar changes size: grey until the grid is scrolled.
	self.topButton.tintColor = self.topShown ? [FGTheme accent] : [FGTheme muted];
	self.topButton.userInteractionEnabled = self.topShown;
}

- (void)scrollViewDidScroll:(UIScrollView *)scrollView {
	BOOL down = scrollView.contentOffset.y > scrollView.bounds.size.height * 0.8;
	if (down == self.topShown) return;
	self.topShown = down;
	[self refreshLeft];
}

- (void)scrollToTop {
	[self.grid setContentOffset:CGPointMake(0, -self.grid.adjustedContentInset.top) animated:YES];
}

- (void)startOver {
	[self refreshLeft];
	[self refreshQuickFilters];
	[self.grid setContentOffset:CGPointMake(0, -self.grid.adjustedContentInset.top) animated:NO];
	[self reload];
}

- (void)doubleTapped:(UITapGestureRecognizer *)g {
	NSIndexPath *ip = [self.grid indexPathForItemAtPoint:[g locationInView:self.grid]];
	if (!ip || ip.item >= (NSInteger)self.profiles.count) return;
	NSDictionary *p = self.profiles[ip.item];
	[FGActions openChat:self.navigationController profile:[FGUtil str:p[@"profileId"]] name:[FGUtil str:p[@"displayName"]]];
}

- (void)location {
	FGLocationViewController *vc = [FGLocationViewController new];
	__weak typeof(self) weakSelf = self;
	vc.onChange = ^{ [weakSelf reload]; };
	[self.navigationController pushViewController:vc animated:YES];
}

- (void)viewWillAppear:(BOOL)animated {
	[super viewWillAppear:animated];
	// Yellow pin = moved to a chosen place.
	[self refreshLeft];
	[self refreshQuickFilters];
	if (self.grid.indexPathsForVisibleItems.count) [self.grid reloadItemsAtIndexPaths:self.grid.indexPathsForVisibleItems];   // stars changed on a profile
}

// A refreshed list is swapped in only once the grid stands still.
- (void)scrollViewDidEndDragging:(UIScrollView *)scrollView willDecelerate:(BOOL)decelerate { if (!decelerate) [self runPendingSwap]; }
- (void)scrollViewDidEndDecelerating:(UIScrollView *)scrollView { [self runPendingSwap]; }
- (void)runPendingSwap {
	void (^swap)(void) = self.pendingSwap;
	self.pendingSwap = nil;
	if (swap) swap();
}

// Runs the change and puts back on screen the profile that was at the top, at the same height.
- (void)keepingPlace:(void (^)(void))change {
	NSIndexPath *first = [[self.grid.indexPathsForVisibleItems sortedArrayUsingSelector:@selector(compare:)] firstObject];
	NSString *pid = first && first.item < (NSInteger)self.profiles.count ? [FGUtil str:self.profiles[first.item][@"profileId"]] : nil;
	CGFloat delta = first ? [self.grid layoutAttributesForItemAtIndexPath:first].frame.origin.y - self.grid.contentOffset.y : 0;
	change();
	[self.grid reloadData];
	if (!pid) return;
	NSInteger at = NSNotFound;
	for (NSInteger i = 0; i < (NSInteger)self.profiles.count; i++) if ([[FGUtil str:self.profiles[i][@"profileId"]] isEqualToString:pid]) { at = i; break; }
	if (at == NSNotFound) at = MIN(first.item, (NSInteger)self.profiles.count - 1);
	if (at < 0) return;
	[self.grid layoutIfNeeded];
	CGFloat y = [self.grid layoutAttributesForItemAtIndexPath:[NSIndexPath indexPathForItem:at inSection:0]].frame.origin.y - delta;
	CGFloat top = -self.grid.adjustedContentInset.top;
	CGFloat bottom = MAX(top, self.grid.contentSize.height - self.grid.bounds.size.height + self.grid.adjustedContentInset.bottom);
	self.grid.contentOffset = CGPointMake(0, MIN(MAX(y, top), bottom));
}

// Called when scrolling down has loaded a new batch, at most every 2 minutes: the pages already in
// the grid are asked again in the background, then the list is swapped under the same profile at the
// top of the screen, once the grid stands still. Online dots, distances and newcomers stay current
// without the grid going back to the top.
- (void)quietRefresh { [self quietRefresh:NO]; }

// resync: asked again on the way to the next batch, because another grid query came in between.
- (void)quietRefresh:(BOOL)resync {
	if (self.loading || self.quiet || !self.profiles.count) return;
	NSInteger stamp = [FGAPI foreignCascades];
	NSInteger pages = MAX(1, self.pagesLoaded), asked = self.generation, before = self.profiles.count;
	NSDictionary *filters = [FGFiltersViewController currentFilters];
	NSMutableArray *fresh = [NSMutableArray array];
	NSMutableSet *seen = [NSMutableSet set];
	self.quiet = YES;
	__weak typeof(self) weakSelf = self;
	__block void (^page)(NSInteger);
	void (^step)(NSInteger) = ^(NSInteger n) {
		[FGAPI cascadePage:n filters:filters completion:^(id json, NSInteger status, NSError *error) {
			typeof(self) me = weakSelf;
			// A reload, more pages or an error meanwhile: this refresh is dropped, the grid stays as it is.
			// Could not be asked again: the grid carries on as it is rather than asking forever.
			if (!me || asked != me.generation || me.loading || (NSInteger)me.profiles.count != before || error) { me.quiet = NO; if (resync) me.walked = stamp; page = nil; return; }
			[me addItems:json into:fresh seen:seen];
			id next = [FGUtil value:json path:@"nextPage"];
			NSInteger nextPage = [next isKindOfClass:[NSNumber class]] ? FGInt(next) : 0;
			if (n < pages && nextPage > 0) { page(n + 1); return; }
			me.quiet = NO;
			me.walked = stamp;
			page = nil;
			if (!fresh.count) return;
			me.refreshedAt = CFAbsoluteTimeGetCurrent();
			void (^swap)(void) = ^{
				typeof(self) me2 = weakSelf;
				// Still the same grid (no reload, no new batch meanwhile): swapped in place.
				if (!me2 || asked != me2.generation || me2.loading || (NSInteger)me2.profiles.count != before) return;
				[me2 keepingPlace:^{
					[me2.profiles setArray:fresh];
					me2.nextPage = nextPage;
					me2.pagesLoaded = n;
				}];
				// Asked again on the way to the next batch: it follows now.
				if (resync && me2.nextPage > 0 && [me2 nearBottom]) [me2 loadMore:NO];
			};
			if (me.grid.isDragging || me.grid.isDecelerating) me.pendingSwap = swap; else swap();
		}];
	};
	page = step;
	page(1);
}

// The profiles of one answer, nobody twice (people move between two pages).
- (void)addItems:(id)json into:(NSMutableArray *)into seen:(NSMutableSet *)there {
	NSMutableArray *batch = [NSMutableArray array];
	for (NSDictionary *item in FGDicts([FGUtil value:json path:@"items"])) {
		NSString *type = item[@"type"];
		NSDictionary *data = item[@"data"];
		if (![data isKindOfClass:[NSDictionary class]]) continue;
		if ([type isEqualToString:@"sponsored_profile_v1"]) data = data[@"alternativeProfile"];
		if (![data isKindOfClass:[NSDictionary class]] || !data[@"profileId"]) continue;
		NSString *pid = [FGUtil str:data[@"profileId"]];
		if ([there containsObject:pid ?: @""]) continue;
		[there addObject:pid ?: @""];
		[batch addObject:data];
		[FGPeople learn:@[data]];   // so a star changed later on a profile shows here
	}
	[into addObjectsFromArray:[self sortedByDistance:batch]];
}

// Each loaded batch ordered nearest first, like Open Grind: the already-shown profiles above are
// left alone (no jump), and a profile that hides its distance keeps the place Grindr gave it — it
// takes the distance of the nearest profile after it, so it does not rise to the top.
- (NSArray *)sortedByDistance:(NSArray<NSDictionary *> *)batch {
	NSInteger n = batch.count;
	NSMutableArray<NSNumber *> *dist = [NSMutableArray arrayWithCapacity:n];
	for (NSInteger i = 0; i < n; i++) [dist addObject:@0];
	double nearestAfter = DBL_MAX;
	for (NSInteger i = n - 1; i >= 0; i--) {
		double d = batch[i][@"distanceMeters"] ? FGDbl(batch[i][@"distanceMeters"]) : nearestAfter;
		nearestAfter = MIN(nearestAfter, d);
		dist[i] = @(d);
	}
	NSMutableArray<NSNumber *> *order = [NSMutableArray arrayWithCapacity:n];
	for (NSInteger i = 0; i < n; i++) [order addObject:@(i)];
	[order sortUsingComparator:^NSComparisonResult(NSNumber *a, NSNumber *b) {
		double da = dist[a.integerValue].doubleValue, db = dist[b.integerValue].doubleValue;
		return da < db ? NSOrderedAscending : da > db ? NSOrderedDescending : NSOrderedSame;
	}];
	NSMutableArray *sorted = [NSMutableArray arrayWithCapacity:n];
	for (NSNumber *i in order) [sorted addObject:batch[i.integerValue]];
	return sorted;
}

// Quick filters: favorites (star), online (green dot), Right Now (splash), roles.
- (NSArray *)quickKeys { return @[@"favorites", @"onlineOnly", @"rightNow", @"sexualPositions"]; }

- (void)buildQuickFilters {
	UIStackView *bar = [UIStackView new];
	bar.spacing = 6;
	// Narrow screens (iPhone 5s, SE) share the bar with five buttons.
	// Two buttons on each side: the four filters keep the middle, always the same size.
	CGFloat screen = [UIScreen mainScreen].bounds.size.width, chip = screen <= 320 ? 30 : screen <= 375 ? 36 : 42;
	bar.frame = CGRectMake(0, 0, self.quickKeys.count * chip + 6 * (self.quickKeys.count - 1), 32);
	for (NSUInteger i = 0; i < self.quickKeys.count; i++) {
		UIButton *b = [UIButton buttonWithType:UIButtonTypeCustom];
		b.tag = 100 + i;
		b.layer.cornerRadius = 15;
		b.layer.borderWidth = 1;
		[b.widthAnchor constraintEqualToConstant:chip].active = YES;
		[b.heightAnchor constraintEqualToConstant:30].active = YES;
		[b addTarget:self action:@selector(quickTapped:) forControlEvents:UIControlEventTouchUpInside];
		[bar addArrangedSubview:b];
	}
	self.navigationItem.titleView = bar;
	[self refreshQuickFilters];
}

- (void)refreshQuickFilters {
	NSDictionary *f = [FGFiltersViewController stored];
	// Grey while nothing is filtered behind that button (the quick filters show their own state).
	NSMutableArray *others = [[FGFiltersViewController active:f].allKeys mutableCopy];
	[others removeObjectsInArray:self.quickKeys];
	self.slidersButton.tintColor = others.count ? [FGTheme accent] : [FGTheme muted];
	UIView *bar = self.navigationItem.titleView;
	for (NSUInteger i = 0; i < self.quickKeys.count; i++) {
		UIButton *b = [bar viewWithTag:100 + i];
		id value = f[self.quickKeys[i]];
		BOOL on = [value isKindOfClass:[NSArray class]] ? [value count] > 0 : [value boolValue];
		UIImage *icon = i == 0 ? [FGIcons star:on] : i == 1 ? [FGIcons dot:on ? [FGTheme online] : [FGTheme muted]]
			: i == 2 ? [FGIcons jet:on ? [FGIcons rightNowColor] : [FGTheme muted]] : [FGIcons named:@"roles" color:on ? [FGTheme accent] : [FGTheme muted]];
		b.accessibilityLabel = i == 3 ? L(@"Position") : nil;
		[b setImage:icon forState:UIControlStateNormal];
		// Always a bubble: grey when off, accent-outlined when on (same look as the inbox chips).
		b.backgroundColor = [FGTheme surface2];
		b.layer.borderColor = (on ? [FGTheme accent] : [FGTheme border]).CGColor;
	}
}

- (void)quickTapped:(UIButton *)b {
	NSString *key = self.quickKeys[b.tag - 100];
	NSMutableDictionary *f = [FGFiltersViewController stored];
	if ([key isEqualToString:@"sexualPositions"]) {   // a list, like in Right Now
		FGChecklistViewController *c = [[FGChecklistViewController alloc] initWithTitle:L(@"Position") options:[FGFiltersViewController lists].firstObject[2]
			selected:[f[key] isKindOfClass:[NSArray class]] ? f[key] : @[] onChange:^(NSArray *chosen) {
			NSMutableDictionary *n = [FGFiltersViewController stored];
			n[key] = [chosen copy];
			[FGFiltersViewController store:n];
		}];
		[self.navigationController pushViewController:c animated:YES];
		return;
	}
	f[key] = @(![f[key] boolValue]);
	[FGFiltersViewController store:f];
	[self refreshQuickFilters];
	[self reload];
}

- (void)terminal {
	[self.navigationController pushViewController:[FGTerminalViewController new] animated:YES];
}

- (void)filters {
	FGFiltersViewController *f = [[FGFiltersViewController alloc] initWithStyle:UITableViewStyleGrouped];
	__weak typeof(self) weakSelf = self;
	f.onChange = ^{ [weakSelf reload]; };
	[self.navigationController pushViewController:f animated:YES];
}

- (void)reload {
	if (self.loading) { self.reloadAfter = YES; return; }
	self.generation++;
	self.nextPage = 1;
	[self loadMore:YES];
}

- (BOOL)nearBottom {
	NSInteger last = -1;
	for (NSIndexPath *ip in self.grid.indexPathsForVisibleItems) last = MAX(last, ip.item);
	return last > (NSInteger)self.profiles.count - 9;
}

- (void)loadMore:(BOOL)reset {
	if (self.loading || self.nextPage <= 0) { [self.grid.refreshControl endRefreshing]; return; }
	if (!reset) {
		if (self.quiet) return;   // the pages are being asked again: the next batch follows them
		// Another grid query came in between (a distant profile being unlocked): the pages shown are
		// asked again from the first one, then the next batch follows, so it continues this grid.
		if (self.walked != [FGAPI foreignCascades]) { [self quietRefresh:YES]; return; }
	} else self.walked = [FGAPI foreignCascades];
	self.loading = YES;
	NSInteger pageAsked = self.nextPage;
	[FGAPI cascadePage:self.nextPage filters:[FGFiltersViewController currentFilters] completion:^(id json, NSInteger status, NSError *error) {
		self.loading = NO;
		if (self.reloadAfter) { self.reloadAfter = NO; [self reload]; return; }
		[self.grid.refreshControl endRefreshing];
		if (error) {
			if (reset) { self.empty.text = error.localizedDescription; self.empty.hidden = NO; }
			return;
		}
		if (reset) { [self.profiles removeAllObjects]; self.pagesLoaded = 0; self.refreshedAt = CFAbsoluteTimeGetCurrent(); self.pendingSwap = nil; }
		// People move between two pages: nobody twice in the grid.
		NSMutableSet *there = [NSMutableSet set];
		for (NSDictionary *p in self.profiles) [there addObject:[FGUtil str:p[@"profileId"]] ?: @""];
		[self addItems:json into:self.profiles seen:there];
		self.pagesLoaded++;
		id next = [FGUtil value:json path:@"nextPage"];
		self.nextPage = [next isKindOfClass:[NSNumber class]] ? FGInt(next) : 0;
		// In the journal, so that a grid ending early can be told apart: where it ended and with how many.
		if (self.nextPage <= 0 && pageAsked > 1) [FGJournal record:@"explorer.end" payload:@{@"page": @(pageAsked), @"items": @(FGDicts([FGUtil value:json path:@"items"]).count), @"profiles": @(self.profiles.count)}];
		self.empty.text = L(@"Nobody around with these filters.");
		self.empty.hidden = self.profiles.count > 0;
		[self.grid reloadData];
		// A new batch reached by scrolling down: the grid is brought up to date, at most every 2 minutes.
		if (!reset && CFAbsoluteTimeGetCurrent() - self.refreshedAt > 120) [self quietRefresh];
	}];
}

- (NSInteger)collectionView:(UICollectionView *)collectionView numberOfItemsInSection:(NSInteger)section {
	return self.profiles.count;
}

- (UICollectionViewCell *)collectionView:(UICollectionView *)collectionView cellForItemAtIndexPath:(NSIndexPath *)indexPath {
	FGProfileCell *cell = [collectionView dequeueReusableCellWithReuseIdentifier:@"p" forIndexPath:indexPath];
	[cell configure:self.profiles[indexPath.item]];
	if (indexPath.item > (NSInteger)self.profiles.count - 9) [self loadMore:NO];
	return cell;
}

- (CGSize)collectionView:(UICollectionView *)collectionView layout:(UICollectionViewLayout *)layout sizeForItemAtIndexPath:(NSIndexPath *)indexPath {
	NSInteger columns = MAX(3, [[NSUserDefaults standardUserDefaults] integerForKey:@"fg.grid.columns"]);
	CGFloat width = collectionView.bounds.size.width - 4;
	CGFloat side = floor((width - 2 * (columns - 1)) / columns);
	return CGSizeMake(side, side);
}

- (void)collectionView:(UICollectionView *)collectionView didSelectItemAtIndexPath:(NSIndexPath *)indexPath {
	NSString *pid = [FGUtil str:self.profiles[indexPath.item][@"profileId"]];
	// The neighbours of the grid are a swipe away.
	[self.navigationController pushViewController:[FGProfilePager openerFor:pid among:self.profiles] animated:YES];
}

@end

#pragma mark - Filters (stored locally, sent as cascade query parameters)

@interface FGFiltersViewController ()
@end

@implementation FGFiltersViewController

+ (NSMutableDictionary *)stored {
	return [[[NSUserDefaults standardUserDefaults] dictionaryForKey:@"fg.filters"] mutableCopy] ?: [NSMutableDictionary dictionary];
}

+ (void)store:(NSDictionary *)filters {
	[[NSUserDefaults standardUserDefaults] setObject:filters forKey:@"fg.filters"];
}

+ (NSDictionary *)currentFilters {
	// Same rules as open-grind's buildCascadeQuery: booleans only when on, lists only when
	// non-empty (comma-joined by FGQuery), ranges sent with both ends filled from the bounds,
	// and only when they narrow the full range.
	NSDictionary *f = [self stored];
	NSMutableDictionary *q = [NSMutableDictionary dictionary];
	for (NSArray *t in [self toggles]) if ([f[t[0]] boolValue]) q[t[0]] = (__bridge id)kCFBooleanTrue;
	NSMutableArray *listKeys = [NSMutableArray arrayWithObjects:@"genders", @"tags", nil];
	for (NSArray *l in [self lists]) [listKeys addObject:l[0]];
	for (NSString *k in listKeys) { id v = f[k]; if ([v isKindOfClass:[NSArray class]] && [v count]) q[k] = v; }
	NSArray *bounds = @[@[@"age", @18, @99], @[@"heightCm", @121, @241], @[@"weightGrams", @40823, @272156]];
	for (NSArray *b in bounds) {
		NSString *minKey = [b[0] stringByAppendingString:@"Min"], *maxKey = [b[0] stringByAppendingString:@"Max"];
		double lo = [b[1] doubleValue], hi = [b[2] doubleValue];
		double mn = [f[minKey] doubleValue] > 0 ? MAX(lo, MIN(hi, [f[minKey] doubleValue])) : lo;
		double mx = [f[maxKey] doubleValue] > 0 ? MAX(lo, MIN(hi, [f[maxKey] doubleValue])) : hi;
		if (mn > mx) { double t = mn; mn = mx; mx = t; }
		if (mn == lo && mx == hi) continue;
		q[minKey] = @((long long)llround(mn)); q[maxKey] = @((long long)llround(mx));
	}
	return q;
}

+ (NSArray *)toggles {
	return @[@[@"favorites", @"Favorites"], @[@"onlineOnly", @"Online now"], @[@"rightNow", @"Right Now"],
		@[@"photoOnly", @"With photos"], @[@"faceOnly", @"Face photos"], @[@"hasAlbum", @"Has albums"],
		@[@"notRecentlyChatted", @"Haven't chatted today"], @[@"fresh", @"New faces"]];
}

// key, title, options (@[value, label])
+ (NSArray *)lists {
	return @[
		@[@"sexualPositions", @"Position", @[@[@1, @"Top"], @[@5, @"Vers top"], @[@3, @"Versatile"], @[@4, @"Vers bottom"], @[@2, @"Bottom"], @[@6, @"Side"], @[@-1, @"Not specified"]]],
		@[@"tribes", @"Tribes", @[@[@1, @"Bear"], @[@2, @"Clean-cut"], @[@3, @"Daddy"], @[@4, @"Discreet"], @[@5, @"Geek"], @[@6, @"Jock"], @[@7, @"Leather"], @[@8, @"Otter"], @[@9, @"Poz"], @[@10, @"Rugged"], @[@11, @"Trans"], @[@12, @"Twink"], @[@13, @"Sober"]]],
		@[@"bodyTypes", @"Body type", @[@[@1, @"Toned"], @[@2, @"Average"], @[@3, @"Large"], @[@4, @"Muscular"], @[@5, @"Slim"], @[@6, @"Stocky"]]],
		@[@"lookingFor", @"Looking for", @[@[@2, @"Chat"], @[@3, @"Dates"], @[@4, @"Friends"], @[@5, @"Networking"], @[@6, @"Relationship"], @[@7, @"Hookups"]]],
		@[@"meetAt", @"Meet at", @[@[@1, @"My place"], @[@2, @"Your place"], @[@3, @"Bar"], @[@4, @"Coffee shop"], @[@5, @"Restaurant"]]],
		@[@"nsfwPics", @"Accepts NSFW pics", @[@[@1, @"Never"], @[@2, @"Not at first"], @[@3, @"Yes please"]]],
		@[@"relationshipStatuses", @"Relationship status", @[@[@1, @"Single"], @[@2, @"Dating"], @[@3, @"Exclusive"], @[@4, @"Committed"], @[@5, @"Partnered"], @[@6, @"Engaged"], @[@7, @"Married"], @[@8, @"Open relationship"]]],
		@[@"sexualHealth", @"Health practices", @[@[@1, @"Condoms"], @[@2, @"DoxyPEP"], @[@3, @"PrEP"], @[@4, @"HIV undetectable"], @[@5, @"Prefer to discuss"]]],
	];
}

// title, key of the lower end, key of the upper end, the two ends of the line (the
// limits of Grindr's own search), what one step is worth in the stored value.
+ (NSArray<NSArray *> *)ranges {
	return @[@[@"Age", @"ageMin", @"ageMax", @18, @99, @1], @[@"Height", @"heightCmMin", @"heightCmMax", @121, @241, @1], @[@"Weight", @"weightGramsMin", @"weightGramsMax", @41, @272, @1000]];
}

+ (NSString *)show:(NSString *)title value:(NSInteger)v {
	BOOL imperial = [[NSUserDefaults standardUserDefaults] boolForKey:@"fg.imperial"];
	if ([title isEqualToString:@"Height"]) {
		NSInteger inches = (NSInteger)lround(v / 2.54);
		return imperial ? [NSString stringWithFormat:@"%ld'%ld\"", (long)inches / 12, (long)inches % 12] : [NSString stringWithFormat:@"%ld cm", (long)v];
	}
	if ([title isEqualToString:@"Weight"]) return imperial ? [NSString stringWithFormat:@"%.0f lb", v * 2.20462] : [NSString stringWithFormat:@"%ld kg", (long)v];
	return [NSString stringWithFormat:@"%ld", (long)v];
}

// Only what filters something: a choice switched off then on again is the same choice.
+ (NSDictionary *)active:(NSDictionary *)f {
	NSMutableDictionary *d = [NSMutableDictionary dictionary];
	for (NSString *k in f) if ([f[k] isKindOfClass:[NSArray class]] ? [f[k] count] > 0 : [f[k] doubleValue] > 0) d[k] = f[k];
	return d;
}

// The choice kept with "+", brought back with the heart.
- (NSString *)savedKey { return self.inbox ? @"fg.inbox.filters.saved" : @"fg.filters.saved"; }
- (nullable NSDictionary *)saved { return [[NSUserDefaults standardUserDefaults] dictionaryForKey:self.savedKey]; }

// The same screen serves the grid (sent to Grindr) and Messages (applied here).
- (NSMutableDictionary *)filters {
	return self.inbox ? [[[NSUserDefaults standardUserDefaults] dictionaryForKey:@"fg.inbox.filters"] mutableCopy] ?: [NSMutableDictionary dictionary]
		: [FGFiltersViewController stored];
}

- (void)keep:(NSDictionary *)filters {
	if (self.inbox) [[NSUserDefaults standardUserDefaults] setObject:filters forKey:@"fg.inbox.filters"];
	else [FGFiltersViewController store:filters];
}

- (NSArray *)switches {
	return self.inbox ? @[@[@"unreadOnly", @"Unread"], @[@"favoritesOnly", @"Favorites"], @[@"onlineNowOnly", @"Online now"], @[@"rightNowOnly", @"Right Now"],
		@[@"readByThem", @"Read by the other person"], @[@"photoOnly", @"With photos"]] : [FGFiltersViewController toggles];
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = L(@"Filters");
	self.tableView.backgroundColor = [FGTheme background];
	self.tableView.rowHeight = UITableViewAutomaticDimension;
	self.tableView.estimatedRowHeight = 50;
	[self refreshBar];
	// Genders and tags come from Grindr.
	[FGProfileFields prepare:^{ [self.tableView reloadData]; }];
}

// Clear everything, keep this choice, bring back the choice kept.
- (void)refreshBar {
	NSDictionary *saved = self.saved;
	BOOL same = saved && [saved isEqualToDictionary:[FGFiltersViewController active:[self filters]]];
	UIButton *clear = [FGBar button:@"close" label:L(@"Remove all filters") target:self action:@selector(reset)];
	UIButton *keep = [FGBar button:@"plus" label:L(@"Save these filters") target:self action:@selector(save)];
	UIButton *heart = [FGBar button:same ? @"heart-on" : @"heart" label:L(@"My saved filters") target:self action:@selector(restore)];
	heart.tintColor = saved ? [FGTheme accent] : [FGTheme muted];
	self.navigationItem.rightBarButtonItem = [FGBar right:@[clear, keep, heart]];
}

- (void)changed:(NSDictionary *)filters { [self keep:filters]; [self refreshBar]; }

- (void)reset { [self changed:@{}]; [self.tableView reloadData]; }

- (void)save {
	NSDictionary *now = [FGFiltersViewController active:[self filters]];
	if (!now.count) { [FGUtil alert:self title:L(@"Nothing to save") message:L(@"Choose some filters first.")]; return; }
	void (^go)(void) = ^{
		[[NSUserDefaults standardUserDefaults] setObject:now forKey:self.savedKey];
		[self refreshBar];
	};
	if (!self.saved) { go(); [FGUtil alert:self title:L(@"Filters saved. The heart brings them back.") message:nil]; }
	else [FGActions confirm:L(@"Replace the saved filters?") message:nil button:L(@"Replace") from:self action:go];
}

- (void)restore {
	if (!self.saved) { [FGUtil alert:self title:L(@"No saved filters") message:L(@"Choose your filters, then + keeps them. The heart brings them back.")]; return; }
	[self changed:self.saved];
	[self.tableView reloadData];
}

// Gender and tags (names given by Grindr), then the fixed lists: key, title, options.
- (NSArray<NSArray *> *)choices {
	return [@[@[@"genders", @"Gender", [FGProfileFields optionsFor:@"genders"]], @[@"tags", @"Tags", [FGProfileFields optionsFor:@"profileTags"]]]
		arrayByAddingObjectsFromArray:[FGFiltersViewController lists]];
}

- (void)viewWillAppear:(BOOL)animated { [super viewWillAppear:animated]; [self refreshBar]; [self.tableView reloadData]; }

- (void)viewWillDisappear:(BOOL)animated {
	[super viewWillDisappear:animated];
	if (self.isMovingFromParentViewController && self.onChange) self.onChange();
}

- (NSInteger)numberOfSectionsInTableView:(UITableView *)tableView { return 3; }

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section {
	if (section == 0) return self.switches.count;
	if (section == 1) return [FGFiltersViewController ranges].count + (self.inbox ? 1 : 0);   // Messages: the distance first
	return self.choices.count;
}

- (NSString *)tableView:(UITableView *)tableView titleForHeaderInSection:(NSInteger)section {
	return L((@[@"Show", @"Age, height, weight", @"Details"][section]));
}

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section {
	if (section == 2 && self.inbox) return L(@"Grindr does not sort conversations by these details: the app reads each profile once a day, so the list fills up little by little. Reading a profile this way is not a visit.");
	return section == 2 ? L(@"Grindr may reserve some filters to subscribers and ignore them for free accounts.") : nil;
}

- (NSString *)summary:(NSArray *)selected options:(NSArray *)options {
	if (!selected.count) return L(@"Any");
	NSMutableArray *names = [NSMutableArray array];
	for (NSArray *o in options) if ([selected containsObject:o[0]]) [names addObject:L(o[1])];
	return names.count > 2 || !names.count ? [NSString stringWithFormat:L(@"%lu selected"), (unsigned long)MAX(names.count, selected.count)] : [names componentsJoinedByString:@", "];
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
	UITableViewCell *cell = [[UITableViewCell alloc] initWithStyle:UITableViewCellStyleValue1 reuseIdentifier:nil];
	cell.textLabel.textColor = [FGTheme text];
	cell.detailTextLabel.textColor = [FGTheme muted];
	cell.backgroundColor = [FGTheme surface];
	NSDictionary *f = [self filters];
	if (indexPath.section == 0) {
		NSArray *t = self.switches[indexPath.row];
		// The same coloured signs as in the grid: star, green dot, splash.
		NSString *key = t[0], *sign = [key hasPrefix:@"favorites"] ? @"star-on" : [key hasPrefix:@"rightNow"] ? @"splash" : nil;
		UIFont *font = [UIFont systemFontOfSize:17];
		NSMutableAttributedString *title = [NSMutableAttributedString new];
		if (sign) [title appendAttributedString:[FGIcons text:sign color:[sign isEqualToString:@"splash"] ? [FGIcons rightNowColor] : [UIColor colorWithRed:1 green:0.8 blue:0.004 alpha:1] font:font]];
		if ([key hasPrefix:@"online"]) [title appendAttributedString:[[NSAttributedString alloc] initWithString:@"●" attributes:@{NSFontAttributeName: font, NSForegroundColorAttributeName: [FGTheme online]}]];
		[title appendAttributedString:[[NSAttributedString alloc] initWithString:[title.length ? @"  " : @"" stringByAppendingString:L(t[1])]
			attributes:@{NSFontAttributeName: font, NSForegroundColorAttributeName: [FGTheme text]}]];
		cell.textLabel.attributedText = title;
		UISwitch *sw = [UISwitch new];
		sw.on = [f[key] boolValue];
		sw.tag = indexPath.row;
		[sw addTarget:self action:@selector(toggled:) forControlEvents:UIControlEventValueChanged];
		cell.accessoryView = sw;
		cell.selectionStyle = UITableViewCellSelectionStyleNone;
	} else if (indexPath.section == 1) {
		NSInteger i = indexPath.row - (self.inbox ? 1 : 0);
		if (i < 0) {
			cell.textLabel.text = L(@"Maximum distance");
			cell.detailTextLabel.text = [f[@"distance"] doubleValue] > 0 ? [FGUtil distanceText:f[@"distance"]] : L(@"Any");
			cell.accessoryType = UITableViewCellAccessoryDisclosureIndicator;
			return cell;
		}
		NSArray *r = [FGFiltersViewController ranges][i];
		double unit = [r[5] doubleValue];
		FGRangeView *range = [[FGRangeView alloc] initWithTitle:L(r[0]) min:[r[3] integerValue] max:[r[4] integerValue]
			from:(NSInteger)lround([f[r[1]] doubleValue] / unit) to:(NSInteger)lround([f[r[2]] doubleValue] / unit) show:^NSString *(NSInteger v) { return [FGFiltersViewController show:r[0] value:v]; }];
		__weak typeof(self) me = self;
		range.onDone = ^(NSInteger from, NSInteger to) {
			NSMutableDictionary *n = [me filters];
			n[r[1]] = from ? @(from * (NSInteger)unit) : nil;
			n[r[2]] = to ? @(to * (NSInteger)unit) : nil;
			[me changed:n];
		};
		range.translatesAutoresizingMaskIntoConstraints = NO;
		[cell.contentView addSubview:range];
		[NSLayoutConstraint activateConstraints:@[[range.topAnchor constraintEqualToAnchor:cell.contentView.topAnchor constant:11], [range.bottomAnchor constraintEqualToAnchor:cell.contentView.bottomAnchor constant:-9],
			[range.leadingAnchor constraintEqualToAnchor:cell.contentView.layoutMarginsGuide.leadingAnchor], [range.trailingAnchor constraintEqualToAnchor:cell.contentView.layoutMarginsGuide.trailingAnchor]]];
		cell.selectionStyle = UITableViewCellSelectionStyleNone;
	} else {
		NSArray *l = self.choices[indexPath.row];
		cell.textLabel.text = L(l[1]);
		cell.detailTextLabel.text = [self summary:f[l[0]] options:l[2]];
		cell.accessoryType = UITableViewCellAccessoryDisclosureIndicator;
	}
	return cell;
}

- (void)pickDistance {
	BOOL miles = [[NSUserDefaults standardUserDefaults] boolForKey:@"fg.imperial"];
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Maximum distance") message:nil preferredStyle:UIAlertControllerStyleActionSheet];
	void (^set)(NSNumber *) = ^(NSNumber *meters) {
		NSMutableDictionary *f = [self filters];
		f[@"distance"] = meters;
		[self changed:f];
		[self.tableView reloadData];
	};
	for (NSNumber *step in @[@0.5, @1, @2, @3, @5, @10, @20, @30, @50]) {
		[a addAction:[UIAlertAction actionWithTitle:[NSString stringWithFormat:@"%@ %@", step, miles ? @"mi" : @"km"] style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			set(@(step.doubleValue * (miles ? 1609.344 : 1000)));
		}]];
	}
	[a addAction:[UIAlertAction actionWithTitle:L(@"Any") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { set(nil); }]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[FGActions present:a from:self];
}

- (void)toggled:(UISwitch *)sw {
	NSMutableDictionary *f = [self filters];
	f[self.switches[sw.tag][0]] = @(sw.on);
	[self changed:f];
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)indexPath {
	[tableView deselectRowAtIndexPath:indexPath animated:YES];
	if (indexPath.section == 0) return;
	if (indexPath.section == 1) { if (self.inbox && indexPath.row == 0) [self pickDistance]; return; }
	NSArray *l = self.choices[indexPath.row];
	NSString *key = l[0], *title = L(l[1]);
	NSArray *options = l[2];
	if (!options.count) { [FGProfileFields prepare:^{ [tableView reloadData]; }]; return; }   // not there yet
	FGChecklistViewController *c = [[FGChecklistViewController alloc] initWithTitle:title options:options
		selected:[self filters][key] onChange:^(NSArray *selected) {
		NSMutableDictionary *f = [self filters];
		f[key] = selected ?: @[];
		[self keep:f];
	}];
	[self.navigationController pushViewController:c animated:YES];
}

@end

#pragma mark - Profile

@interface FGProfileViewController () <UIScrollViewDelegate>
@property (nonatomic, strong) UIView *barBack;
@property (nonatomic, strong) UIStackView *bar;
@property (nonatomic, copy) NSString *profileId;
@property (nonatomic, strong) NSDictionary *profile;
@property (nonatomic, strong) UIScrollView *scroll;
@property (nonatomic, strong) UIScrollView *photos;
@property (nonatomic, strong) UIPageControl *pager;
@property (nonatomic, strong) UIStackView *stack;
@property (nonatomic, strong) NSArray<NSString *> *hashes;
@property (nonatomic, strong) NSArray *albums;
@property (nonatomic) BOOL favorite;
@property (nonatomic) BOOL isMe;
@property (nonatomic, strong, nullable) NSDictionary *note;   // {notes, phoneNumber}
@property (nonatomic, strong) NSArray<UIButton *> *tapButtons;
@property (nonatomic, strong, nullable) NSDictionary *rightNowPost;
@property (nonatomic, strong, nullable) NSDictionary *seed;      // what the grid knows: shown at once
@property (nonatomic, strong, nullable) UIImageView *seedPhoto;
@property (nonatomic, weak, nullable) FGProfilePager *pager_;    // swiped between neighbours
@property (nonatomic) BOOL failed, seen;
@end

@interface FGProfilePager () <UIPageViewControllerDataSource, UIPageViewControllerDelegate>
@property (nonatomic, strong) UIPageViewController *pages;
@property (nonatomic, strong) NSArray<NSDictionary *> *people;   // the grid, in its order
@property (nonatomic) NSInteger index;
@property (nonatomic, strong) NSMutableDictionary<NSNumber *, FGProfileViewController *> *made;
- (BOOL)shows:(FGProfileViewController *)vc;
- (void)sync:(FGProfileViewController *)vc;
@end

@implementation FGProfileViewController

- (instancetype)initWithProfileId:(NSString *)profileId {
	if ((self = [super init])) {
		_profileId = [profileId copy];
		self.hidesBottomBarWhenPushed = YES;   // the star, the taps and the message take the place of the tabs
	}
	return self;
}

// On its own, or the page now shown of the pager.
- (BOOL)current { return !self.pager_ || [self.pager_ shows:self]; }

- (void)setTitle:(NSString *)title { [super setTitle:title]; [self.pager_ sync:self]; }

- (void)showMenu:(BOOL)on {
	self.navigationItem.rightBarButtonItem = on ? [[UIBarButtonItem alloc] initWithTitle:@"•••" style:UIBarButtonItemStylePlain target:self action:@selector(more)] : nil;
	[self.pager_ sync:self];
}

// The picture and the name already in the grid, until the profile itself is there.
- (void)showSeed {
	NSDictionary *d = self.seed;
	if (!d) return;
	self.title = [FGUtil str:d[@"displayName"]];
	self.favorite = FGFlag(d[@"isFavorite"]) || FGFlag(d[@"favorite"]);
	NSString *hash = [FGUtil str:d[@"primaryMediaHash"]], *url = [FGUtil str:d[@"primaryImageUrl"]];
	if (!url.length && hash.length) url = [FGUtil thumbURL:hash];
	CGFloat w = self.photos.bounds.size.width;
	self.seedPhoto = [[UIImageView alloc] initWithFrame:CGRectMake(0, 0, w, w)];
	self.seedPhoto.contentMode = UIViewContentModeScaleAspectFill;
	self.seedPhoto.clipsToBounds = YES;
	[self.seedPhoto fg_setURL:url placeholder:url.length ? nil : [FGIcons noPhoto]];
	[self.photos addSubview:self.seedPhoto];
	UILabel *name = [self line:self.title ?: @"" size:24 color:[FGTheme text]];
	name.font = [UIFont systemFontOfSize:24 weight:UIFontWeightBold];
	[self.stack addArrangedSubview:name];
	CGRect f = self.stack.frame;
	f.size.height = 32;
	self.stack.frame = f;
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.view.backgroundColor = [FGTheme background];
	self.isMe = [self.profileId isEqualToString:[FGCore shared].profileId];
	[self showMenu:YES];

	self.scroll = [[UIScrollView alloc] initWithFrame:self.view.bounds];
	self.scroll.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
	[self.view addSubview:self.scroll];

	CGFloat w = self.view.bounds.size.width;
	self.photos = [[UIScrollView alloc] initWithFrame:CGRectMake(0, 0, w, w)];
	self.photos.pagingEnabled = YES;
	self.photos.bounces = NO;   // at the last photo, the swipe goes on to the next profile
	self.photos.showsHorizontalScrollIndicator = NO;
	self.photos.delegate = self;
	self.photos.backgroundColor = [FGTheme surface2];
	[self.photos addGestureRecognizer:[[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(openPhotos)]];
	[self.scroll addSubview:self.photos];
	self.pager = [[UIPageControl alloc] initWithFrame:CGRectMake(0, w - 28, w, 20)];
	self.pager.currentPageIndicatorTintColor = [FGTheme accent];
	self.pager.hidesForSinglePage = YES;
	[self.scroll addSubview:self.pager];

	self.stack = [UIStackView new];
	self.stack.axis = UILayoutConstraintAxisVertical;
	self.stack.spacing = 10;
	self.stack.frame = CGRectMake(16, w + 14, w - 32, 10);
	[self.scroll addSubview:self.stack];

	self.barBack = [UIView new];
	self.barBack.translatesAutoresizingMaskIntoConstraints = NO;
	self.barBack.backgroundColor = [FGTheme surface];
	self.barBack.hidden = YES;   // until the profile is there
	UIView *edge = [UIView new];
	edge.translatesAutoresizingMaskIntoConstraints = NO;
	edge.backgroundColor = [FGTheme border];
	self.bar = [UIStackView new];
	self.bar.translatesAutoresizingMaskIntoConstraints = NO;
	[self.barBack addSubview:edge];
	[self.barBack addSubview:self.bar];
	[self.view addSubview:self.barBack];
	[NSLayoutConstraint activateConstraints:@[
		[self.barBack.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor], [self.barBack.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor],
		[self.barBack.bottomAnchor constraintEqualToAnchor:self.view.bottomAnchor],
		[edge.topAnchor constraintEqualToAnchor:self.barBack.topAnchor], [edge.leadingAnchor constraintEqualToAnchor:self.barBack.leadingAnchor],
		[edge.trailingAnchor constraintEqualToAnchor:self.barBack.trailingAnchor], [edge.heightAnchor constraintEqualToConstant:0.5],
		[self.bar.topAnchor constraintEqualToAnchor:self.barBack.topAnchor constant:8], [self.bar.bottomAnchor constraintEqualToAnchor:self.view.safeAreaLayoutGuide.bottomAnchor constant:-8],
		[self.bar.leadingAnchor constraintEqualToAnchor:self.barBack.leadingAnchor constant:16], [self.bar.trailingAnchor constraintEqualToAnchor:self.barBack.trailingAnchor constant:-16]]];

	[self showSeed];
	[self showActions];
	if (self.startBlocked) { self.seen = YES; [self showBlocked]; }   // no visit recorded; Unblock loads it
	else [self load];
	if (!self.isMe) {
		[[NSNotificationCenter defaultCenter] addObserver:self selector:@selector(paintTaps) name:FGSentTapsChangedNotification object:nil];
	}
}

- (void)viewWillAppear:(BOOL)animated {
	[super viewWillAppear:animated];
	if (self.isMe && self.profile) [self load];   // back from editing
}

// A neighbour is made ready before being shown: the visit, the taps, the post and
// the albums are for the one really looked at.
- (void)viewDidAppear:(BOOL)animated {
	[super viewDidAppear:animated];
	if (self.failed) { self.failed = NO; [self load]; }
	if (self.seen || self.isMe) return;
	self.seen = YES;
	[FGAPI recordView:self.profileId];
	[FGSentTaps refresh];
	[self loadMore];
}

- (void)load {
	[FGAPI profile:self.profileId completion:^(id json, NSInteger status, NSError *error) {
		NSDictionary *p = FGDicts([FGUtil value:json path:@"profiles"]).firstObject;
		if ((error || ![p isKindOfClass:[NSDictionary class]]) && !self.current) { self.failed = YES; return; }   // asked again when shown
		if (error || ![p isKindOfClass:[NSDictionary class]]) {
			[FGUtil alert:self title:L(@"Profile unavailable") message:error.localizedDescription];
			return;
		}
		NSString *name = [FGUtil str:p[@"displayName"]];
		if ([name isEqualToString:@"4"]) { [self showBlocked]; return; }   // blocked (Open Grind's convention)
		if ([name isEqualToString:@"3"]) { if (self.current) [FGUtil alert:self title:L(@"Profile unavailable") message:nil]; else self.failed = YES; return; }
		self.profile = p;
		self.favorite = FGFlag(p[@"isFavorite"]);
		if ([p isKindOfClass:[NSDictionary class]]) [FGPeople learn:@[p]];
		if (self.favorite) [self loadNote];
		[self render];
	}];
	[FGProfileFields prepare:^{ if (self.profile) [self render]; }];   // names of genders, pronouns and tags
	if (self.seen) [self loadMore];   // again, after an unblock
}

- (void)loadMore {
	if (self.isMe) return;
	[FGAPI rightNowPostOf:self.profileId completion:^(id json, NSInteger status, NSError *error) {
		NSDictionary *post = [json isKindOfClass:[NSDictionary class]] && [json[@"post"] isKindOfClass:[NSDictionary class]] ? json[@"post"] : nil;
		if (FGFlag(post[@"hidden"])) post = nil;
		self.rightNowPost = post;
		if (self.profile && post) [self render];
	}];
	[FGAPI sharedAlbumsOf:self.profileId completion:^(id json, NSInteger status, NSError *error) {
		NSArray *albums = [FGUtil value:json path:@"albums"];
		self.albums = FGDicts(albums);
		if (self.profile) [self render];
	}];
}

- (UILabel *)line:(NSString *)text size:(CGFloat)size color:(UIColor *)color {
	UILabel *l = [UILabel new];
	l.text = text;
	l.font = [UIFont systemFontOfSize:size];
	l.textColor = color;
	[l fg_justify];
	return l;
}

- (void)render {
	NSDictionary *p = self.profile;
	self.title = [FGUtil str:p[@"displayName"]];
	NSMutableArray *hashes = [NSMutableArray array];
	for (NSDictionary *m in FGDicts(p[@"medias"])) {
		NSString *h = [FGUtil str:m[@"mediaHash"]];
		if (h.length) [hashes addObject:h];
	}
	self.hashes = hashes;
	for (UIView *v in self.photos.subviews) [v removeFromSuperview];
	CGFloat w = self.photos.bounds.size.width;
	for (NSUInteger i = 0; i < hashes.count; i++) {
		UIImageView *iv = [[UIImageView alloc] initWithFrame:CGRectMake(i * w, 0, w, w)];
		iv.contentMode = UIViewContentModeScaleAspectFill;
		iv.clipsToBounds = YES;
		[iv fg_setURL:[FGUtil fullURL:hashes[i]] placeholder:i == 0 ? self.seedPhoto.image : nil];   // no blank between the two
		[self.photos addSubview:iv];
	}
	if (!hashes.count) {
		UIImageView *none = [[UIImageView alloc] initWithFrame:CGRectMake(0, 0, w, w)];
		none.contentMode = UIViewContentModeScaleAspectFill;
		none.image = [FGIcons noPhoto];
		[self.photos addSubview:none];
	}
	self.photos.contentSize = CGSizeMake(MAX(1, hashes.count) * w, w);
	self.pager.numberOfPages = hashes.count;

	for (UIView *v in self.stack.arrangedSubviews) [v removeFromSuperview];

	NSMutableArray *head = [NSMutableArray array];
	NSString *name = [FGUtil str:p[@"displayName"]];
	if (name.length) [head addObject:name];
	if (p[@"age"] && p[@"age"] != [NSNull null]) [head addObject:[FGUtil str:p[@"age"]]];
	UILabel *title = [self line:[head componentsJoinedByString:@", "] size:24 color:[FGTheme text]];
	if (self.isMe) title.text = [title.text stringByAppendingString:L(@"  (you)")];
	title.font = [UIFont systemFontOfSize:24 weight:UIFontWeightBold];
	if (self.favorite && !self.isMe) {
		// Favorites have a private note, kept by Grindr, next to the age.
		UIButton *note = [UIButton buttonWithType:UIButtonTypeSystem];
		[note setImage:[FGIcons named:@"note"] forState:UIControlStateNormal];
		NSString *text = [FGUtil str:self.note[@"notes"]];
		if (!text.length) text = [FGUtil str:self.note[@"phoneNumber"]];
		[note setTitle:[@" " stringByAppendingString:text.length ? [text stringByReplacingOccurrencesOfString:@"\n" withString:@" "] : L(@"Note")] forState:UIControlStateNormal];
		note.titleLabel.font = [UIFont systemFontOfSize:14];
		note.titleLabel.lineBreakMode = NSLineBreakByTruncatingTail;
		note.contentHorizontalAlignment = UIControlContentHorizontalAlignmentRight;   // at the end of the line
		note.accessibilityLabel = L(@"Private note");
		[note addTarget:self action:@selector(editNote) forControlEvents:UIControlEventTouchUpInside];
		[title setContentCompressionResistancePriority:UILayoutPriorityRequired forAxis:UILayoutConstraintAxisHorizontal];
		[title setContentHuggingPriority:UILayoutPriorityRequired forAxis:UILayoutConstraintAxisHorizontal];
		[note setContentCompressionResistancePriority:UILayoutPriorityDefaultLow forAxis:UILayoutConstraintAxisHorizontal];
		title.numberOfLines = 1;
		title.adjustsFontSizeToFitWidth = YES;
		UIStackView *row = [[UIStackView alloc] initWithArrangedSubviews:@[title, note]];
		row.spacing = 12;
		row.alignment = UIStackViewAlignmentCenter;
		[title.widthAnchor constraintLessThanOrEqualToAnchor:row.widthAnchor multiplier:0.72].active = YES;
		[self.stack addArrangedSubview:row];
	} else [self.stack addArrangedSubview:title];

	// Right under the name, the physical summary Grindr's official app also shows:
	// Position · Height · Weight. Each is omitted if the profile does not have it.
	NSMutableArray *stats = [NSMutableArray array];
	NSString *pos = [FGProfileFields textOf:p[@"sexualPosition"] key:@"sexualPosition"];
	if (pos.length) [stats addObject:L(pos)];
	double cm = FGDbl(p[@"height"]), kg = FGDbl(p[@"weight"]) / 1000;
	BOOL imperial = [[NSUserDefaults standardUserDefaults] boolForKey:@"fg.imperial"];
	if (cm > 0) {
		NSInteger inches = (NSInteger)round(cm / 2.54);
		[stats addObject:imperial ? [NSString stringWithFormat:@"%ld'%ld\"", (long)inches / 12, (long)inches % 12] : [NSString stringWithFormat:@"%.0f cm", cm]];
	}
	if (kg > 0) [stats addObject:imperial ? [NSString stringWithFormat:@"%.0f lb", kg * 2.20462] : [NSString stringWithFormat:@"%.0f kg", kg]];
	if (stats.count) [self.stack addArrangedSubview:[self line:[stats componentsJoinedByString:@" · "] size:14 color:[FGTheme muted]]];

	NSMutableArray *meta = [NSMutableArray array];
	if ([FGUtil isOnline:p[@"onlineUntil"]]) [meta addObject:L(@"Online")];
	else {
		// "seen" on a profile, "lastOnline" in the grid: the latest of the two.
		double seen = MAX(FGDbl(p[@"seen"]), MAX(FGDbl(p[@"lastOnline"]), FGDbl(p[@"lastSeen"])));
		if (seen > 0) [meta addObject:[NSString stringWithFormat:L(@"Seen %@ ago"), [FGUtil agoText:@(seen)]]];
	}
	NSString *dist = [FGUtil distanceText:p[@"distance"]];
	if (dist.length) [meta addObject:dist];
	if (FGFlag(p[@"isVisiting"])) [meta addObject:L(@"Travelling")];
	if (FGFlag(p[@"isNew"])) [meta addObject:L(@"Joined recently")];   // Grindr's own sign of a new account
	if (meta.count) {
		UILabel *state = [self line:[meta componentsJoinedByString:@" · "] size:14 color:[FGTheme muted]];
		if (FGFlag(p[@"isVisiting"])) {
			BOOL online = [FGUtil isOnline:p[@"onlineUntil"]];
			NSMutableAttributedString *t = [[NSMutableAttributedString alloc] initWithAttributedString:
				[FGIcons text:@"plane" color:online ? [FGTheme online] : [UIColor colorWithWhite:0.65 alpha:1] font:state.font]];
			[t appendAttributedString:[[NSAttributedString alloc] initWithString:[@" " stringByAppendingString:state.text]
				attributes:@{NSFontAttributeName: state.font, NSForegroundColorAttributeName: [FGTheme muted]}]];
			state.attributedText = t;
		}
		[self.stack addArrangedSubview:state];
	}
	if (self.rightNowPost) [self.stack addArrangedSubview:[self rightNowCard:self.rightNowPost]];
	[self showActions];

	NSString *about = [FGUtil str:p[@"aboutMe"]];
	if (about.length) [self.stack addArrangedSubview:[self line:about size:15 color:[FGTheme text]]];

	NSMutableArray *facts = [NSMutableArray array];
	if ([FGPeople rightNowIn:p].boolValue) [facts addObject:L(@"Right Now active")];
	for (NSString *f in facts) [self.stack addArrangedSubview:[self line:f size:14 color:[FGTheme muted]]];

	NSString *section = nil;
	for (NSArray<NSString *> *line in [FGProfileFields linesFor:p]) {
		if (![line[0] isEqualToString:section]) {
			section = line[0];
			UILabel *h = [self line:L(section) size:17 color:[FGTheme text]];
			h.font = [UIFont systemFontOfSize:17 weight:UIFontWeightSemibold];
			[self.stack addArrangedSubview:h];
		}
		NSMutableAttributedString *t = [[NSMutableAttributedString alloc] initWithString:[L(line[1]) stringByAppendingString:@"  "]
			attributes:@{NSFontAttributeName: [UIFont systemFontOfSize:14], NSForegroundColorAttributeName: [FGTheme muted]}];
		[t appendAttributedString:[[NSAttributedString alloc] initWithString:line[2] attributes:@{NSFontAttributeName: [UIFont systemFontOfSize:14], NSForegroundColorAttributeName: [FGTheme text]}]];
		UILabel *l = [self line:@"" size:14 color:[FGTheme text]];
		l.attributedText = t;
		[self.stack addArrangedSubview:l];
	}

	if (self.albums.count) {
		UILabel *h = [self line:L(@"Albums shared with you") size:17 color:[FGTheme text]];
		h.font = [UIFont systemFontOfSize:17 weight:UIFontWeightSemibold];
		[self.stack addArrangedSubview:h];
		NSInteger i = 0;
		for (NSDictionary *album in FGDicts(self.albums)) {
			NSString *label = [FGUtil str:album[@"albumName"]];
			if (!label.length) label = L(@"Album");
			NSInteger count = FGAlbumCount(album[@"contentCount"]);
			if (count) label = [label stringByAppendingFormat:@" (%ld)", (long)count];
			UIButton *b = [FGTheme secondaryButton:label];
			b.tag = i++;
			[b addTarget:self action:@selector(openAlbum:) forControlEvents:UIControlEventTouchUpInside];
			[self.stack addArrangedSubview:b];
		}
	}

	NSDate *created = [FGPeople createdEstimate:[FGUtil str:p[@"profileId"]]];
	if (created) {
		NSDateFormatter *df = [NSDateFormatter new];
		df.locale = [NSLocale localeWithLocaleIdentifier:[FGLanguage code]];
		df.dateFormat = [NSDateFormatter dateFormatFromTemplate:@"MMMMy" options:0 locale:df.locale];
		[self.stack addArrangedSubview:[self line:[NSString stringWithFormat:L(@"Account created around %@ (estimate)"), [df stringFromDate:created]] size:13 color:[FGTheme muted]]];
	}

	CGSize fit = [self.stack systemLayoutSizeFittingSize:CGSizeMake(self.stack.bounds.size.width, UILayoutFittingCompressedSize.height)
		withHorizontalFittingPriority:UILayoutPriorityRequired verticalFittingPriority:UILayoutPriorityFittingSizeLevel];
	CGRect f = self.stack.frame;
	f.size.height = fit.height;
	self.stack.frame = f;
	self.scroll.contentSize = CGSizeMake(self.view.bounds.size.width, CGRectGetMaxY(f) + 30);
}

// Fixed at the bottom of the screen, whatever is scrolled above: star, taps and
// message; on my own profile, editing and photos.
- (void)showActions {
	for (UIView *v in self.bar.arrangedSubviews) [v removeFromSuperview];
	UIStackView *actions = self.bar;
	actions.axis = UILayoutConstraintAxisHorizontal;
	actions.distribution = UIStackViewDistributionFill;
	actions.spacing = 8;
	if (self.isMe) {
		// My own profile, as others see it: edit instead of chat/tap/block.
		UIButton *edit = [FGTheme primaryButton:L(@"Edit profile")];
		[edit addTarget:self action:@selector(editMine) forControlEvents:UIControlEventTouchUpInside];
		UIButton *photos = [FGTheme secondaryButton:L(@"My photos")];
		[photos addTarget:self action:@selector(myPhotos) forControlEvents:UIControlEventTouchUpInside];
		[actions addArrangedSubview:edit];
		[actions addArrangedSubview:photos];
		[photos.widthAnchor constraintEqualToAnchor:edit.widthAnchor].active = YES;
	}
	// Favourite (round) on the left, the three taps in one pill with thin
	// separators, Message on the right with the send arrow of the chat.
	if (!self.isMe) {
		UIButton *fav = [FGTheme secondaryButton:@""];
		[fav setImage:[FGIcons star:self.favorite] forState:UIControlStateNormal];
		fav.accessibilityLabel = L(@"Favorite");
		fav.layer.cornerRadius = 24;
		[fav.widthAnchor constraintEqualToConstant:48].active = YES;
		[fav addTarget:self action:@selector(toggleFavorite:) forControlEvents:UIControlEventTouchUpInside];

		UIStackView *taps = [UIStackView new];
		taps.translatesAutoresizingMaskIntoConstraints = NO;
		taps.backgroundColor = [FGTheme surface2];
		taps.alignment = UIStackViewAlignmentCenter;
		UIView *pill = [UIView new];
		pill.translatesAutoresizingMaskIntoConstraints = NO;
		pill.backgroundColor = [FGTheme surface2];
		pill.layer.cornerRadius = 24;
		pill.layer.borderWidth = 1;
		pill.layer.borderColor = [FGTheme border].CGColor;
		pill.clipsToBounds = YES;
		[pill addSubview:taps];
		NSArray *emoji = @[@"👋", @"🔥", @"😈"], *kinds = @[L(@"Friendly"), L(@"Hot"), L(@"Looking")];
		NSMutableArray *buttons = [NSMutableArray array];
		for (NSUInteger i = 0; i < emoji.count; i++) {
			if (i) {
				UIView *line = [UIView new];
				line.translatesAutoresizingMaskIntoConstraints = NO;
				line.backgroundColor = [FGTheme border];
				[line.widthAnchor constraintEqualToConstant:1].active = YES;
				[line.heightAnchor constraintEqualToConstant:24].active = YES;
				[taps addArrangedSubview:line];
			}
			UIButton *b = [UIButton buttonWithType:UIButtonTypeSystem];
			b.translatesAutoresizingMaskIntoConstraints = NO;
			[b setTitle:emoji[i] forState:UIControlStateNormal];
			b.titleLabel.font = [UIFont systemFontOfSize:22];
			b.accessibilityLabel = [NSString stringWithFormat:@"%@ : %@", L(@"Tap"), kinds[i]];
			b.tag = i;
			[b addTarget:self action:@selector(sendTap:) forControlEvents:UIControlEventTouchUpInside];
			[b.heightAnchor constraintEqualToConstant:48].active = YES;
			[taps addArrangedSubview:b];
			// Same width as the first, now that both are in the same view.
			if (buttons.count) [b.widthAnchor constraintEqualToAnchor:[buttons[0] widthAnchor]].active = YES;
			[buttons addObject:b];
		}
		self.tapButtons = buttons;
		[self paintTaps];
		[NSLayoutConstraint activateConstraints:@[[taps.topAnchor constraintEqualToAnchor:pill.topAnchor], [taps.bottomAnchor constraintEqualToAnchor:pill.bottomAnchor],
			[taps.leadingAnchor constraintEqualToAnchor:pill.leadingAnchor], [taps.trailingAnchor constraintEqualToAnchor:pill.trailingAnchor],
			[pill.heightAnchor constraintEqualToConstant:48]]];

		UIButton *chat = [FGTheme primaryButton:@""];
		[chat setImage:[FGIcons named:@"send"] forState:UIControlStateNormal];
		chat.tintColor = [FGTheme accentFillText];
		chat.accessibilityLabel = L(@"Message");
		chat.layer.cornerRadius = 24;
		[chat.widthAnchor constraintEqualToConstant:84].active = YES;
		[chat addTarget:self action:@selector(chat) forControlEvents:UIControlEventTouchUpInside];

		actions.spacing = 10;
		[actions addArrangedSubview:fav];
		[actions addArrangedSubview:pill];
		[actions addArrangedSubview:chat];
	}
	self.barBack.hidden = NO;
}

- (void)viewDidLayoutSubviews {
	[super viewDidLayoutSubviews];
	CGFloat bottom = self.barBack.hidden ? 0 : self.view.bounds.size.height - self.view.safeAreaInsets.bottom - CGRectGetMinY(self.barBack.frame);
	UIEdgeInsets i = self.scroll.contentInset;
	if (fabs(i.bottom - bottom) < 0.5) return;
	i.bottom = bottom;
	self.scroll.contentInset = i;
	self.scroll.scrollIndicatorInsets = i;
}

- (void)scrollViewDidScroll:(UIScrollView *)scrollView {
	if (scrollView == self.photos) self.pager.currentPage = (NSInteger)round(scrollView.contentOffset.x / MAX(1, scrollView.bounds.size.width));
}

- (void)openPhotos {
	if (!self.hashes.count) return;
	NSMutableArray *urls = [NSMutableArray array];
	for (NSString *h in self.hashes) [urls addObject:[FGUtil fullURL:h]];
	// Public profile photos: saving allowed (Free Grind feature).
	FGPhotoViewer *viewer = [[FGPhotoViewer alloc] initWithURLs:urls index:self.pager.currentPage allowSave:YES];
	[self presentViewController:viewer animated:YES completion:nil];
}

- (void)copyId {
	[UIPasteboard generalPasteboard].string = self.profileId;
	[FGUtil alert:self title:L(@"ID copied") message:self.profileId];
}

// Blocked page (like Open Grind): the profile is replaced by an Unblock
// button; Back leaves it.
- (void)showBlocked {
	for (UIView *v in self.stack.arrangedSubviews) [v removeFromSuperview];
	for (UIView *v in self.photos.subviews) [v removeFromSuperview];
	self.pager.numberOfPages = 0;
	[self showMenu:NO];
	self.barBack.hidden = YES;
	UILabel *t = [self line:L(@"Blocked") size:22 color:[FGTheme text]];
	t.font = [UIFont systemFontOfSize:22 weight:UIFontWeightBold];
	[self.stack addArrangedSubview:t];
	[self.stack addArrangedSubview:[self line:L(@"You won't see each other anymore. Go back to leave, or unblock.") size:15 color:[FGTheme muted]]];
	UIButton *unblock = [FGTheme secondaryButton:L(@"Unblock")];
	[unblock addTarget:self action:@selector(unblock) forControlEvents:UIControlEventTouchUpInside];
	[self.stack addArrangedSubview:unblock];
	CGRect f = self.stack.frame;
	f.size.height = 160;
	self.stack.frame = f;
}

- (void)unblock {
	[FGAPI block:self.profileId on:NO completion:^(id json, NSInteger s, NSError *e) {
		if (e) { [FGUtil alert:self title:L(@"Unblock failed") message:e.localizedDescription]; return; }
		[self showMenu:YES];
		[self load];
	}];
}

- (void)editMine {
	[self.navigationController pushViewController:[[FGEditProfileViewController alloc] initWithStyle:UITableViewStyleGrouped] animated:YES];
}

- (void)myPhotos {
	[self.navigationController pushViewController:[[FGMyPhotosViewController alloc] initWithCollectionViewLayout:[UICollectionViewFlowLayout new]] animated:YES];
}

- (void)openAlbum:(UIButton *)b {
	NSDictionary *album = self.albums[b.tag];
	FGAlbumViewController *vc = [[FGAlbumViewController alloc] initWithAlbumId:[FGUtil str:album[@"albumId"]] title:[FGUtil str:album[@"albumName"]] mine:NO];
	vc.ownerId = self.profileId;
	vc.ownerName = [FGUtil str:self.profile[@"displayName"]];
	[self.navigationController pushViewController:vc animated:YES];
}

- (void)chat { [FGActions openChat:self.navigationController profile:self.profileId name:[FGUtil str:self.profile[@"displayName"]]]; }

// The Right Now post on the profile: its text, whether they can host, how long ago.
- (UIView *)rightNowCard:(NSDictionary *)post {
	UIView *card = [UIView new];
	card.backgroundColor = [FGTheme surface2];
	card.layer.cornerRadius = 12;
	card.layer.borderWidth = 1;
	card.layer.borderColor = [FGTheme accent].CGColor;
	UIStackView *v = [UIStackView new];
	v.axis = UILayoutConstraintAxisVertical;
	v.spacing = 4;
	v.translatesAutoresizingMaskIntoConstraints = NO;
	[card addSubview:v];
	[NSLayoutConstraint activateConstraints:@[
		[v.topAnchor constraintEqualToAnchor:card.topAnchor constant:10], [v.bottomAnchor constraintEqualToAnchor:card.bottomAnchor constant:-10],
		[v.leadingAnchor constraintEqualToAnchor:card.leadingAnchor constant:12], [v.trailingAnchor constraintEqualToAnchor:card.trailingAnchor constant:-12]]];
	NSMutableArray *meta = [NSMutableArray arrayWithObject:L(@"Right Now")];
	if (FGFlag(post[@"hosting"])) [meta addObject:L(@"Can host")];
	NSString *ago = [FGUtil agoText:post[@"posted"]];
	if (ago.length) [meta addObject:ago];
	UILabel *head = [self line:[meta componentsJoinedByString:@" · "] size:13 color:[FGTheme accent]];
	head.font = [UIFont boldSystemFontOfSize:13];
	[v addArrangedSubview:head];
	NSString *text = [FGUtil str:post[@"text"]];
	if (text.length) [v addArrangedSubview:[self line:text size:15 color:[FGTheme text]]];
	return card;
}

// The tap I sent stays lit until Grindr lets me tap again (24 hours), as in Grindr.
- (void)paintTaps {
	NSInteger sent = [FGSentTaps typeTo:self.profileId];
	for (UIButton *b in self.tapButtons) {
		BOOL lit = sent == b.tag;
		b.backgroundColor = lit ? [[FGTheme accent] colorWithAlphaComponent:0.35] : [UIColor clearColor];
		b.alpha = sent < 0 || lit ? 1 : 0.4;
		b.accessibilityTraits = lit ? UIAccessibilityTraitButton | UIAccessibilityTraitSelected : UIAccessibilityTraitButton;
	}
}

// Grindr answers 425 while the last tap is less than 24 hours old: say when, no error.
- (BOOL)explainTapWait {
	NSDate *until = [FGSentTaps expiryTo:self.profileId];
	if (!until) return NO;
	NSDateFormatter *f = [NSDateFormatter new];
	f.dateStyle = [[NSCalendar currentCalendar] isDateInToday:until] ? NSDateFormatterNoStyle : NSDateFormatterShortStyle;
	f.timeStyle = NSDateFormatterShortStyle;
	f.doesRelativeDateFormatting = YES;
	[FGUtil alert:self title:L(@"Tap already sent")
		message:[NSString stringWithFormat:L(@"Grindr allows one tap per person every 24 hours. You can tap again from %@."), [f stringFromDate:until]]];
	return YES;
}

- (void)sendTapType:(NSInteger)type button:(nullable UIButton *)b {
	if ([self explainTapWait]) return;
	b.enabled = NO;
	[FGAPI sendTap:self.profileId type:type completion:^(id json, NSInteger s, NSError *e) {
		b.enabled = YES;
		if (s == 425) {
			// Sent from elsewhere (Grindr, another device): light it now, then ask Grindr which one.
			[FGSentTaps sent:type to:self.profileId];
			[FGSentTaps refresh];
			[self explainTapWait];
			return;
		}
		if (e) { [FGUtil alert:self title:L(@"Tap failed") message:e.localizedDescription]; return; }
		[FGSentTaps sent:type to:self.profileId];
		[FGUtil alert:self title:FGFlag(json[@"isMutual"]) ? L(@"It's mutual!") : L(@"Tap sent") message:nil];
	}];
}

// One of the three taps, sent at once as in Grindr.
- (void)sendTap:(UIButton *)b { [self sendTapType:b.tag button:b]; }

- (void)tap {
	if ([self explainTapWait]) return;
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Send a tap") message:nil preferredStyle:UIAlertControllerStyleActionSheet];
	NSArray *types = @[L(@"Friendly"), L(@"Hot"), L(@"Looking")];
	for (NSUInteger i = 0; i < types.count; i++) {
		[a addAction:[UIAlertAction actionWithTitle:types[i] style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			[self sendTapType:(NSInteger)i button:nil];
		}]];
	}
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[self presentViewController:a animated:YES completion:nil];
}

- (void)toggleFavorite:(UIButton *)b {
	BOOL on = !self.favorite;
	[FGAPI favorite:self.profileId on:on completion:^(id json, NSInteger s, NSError *e) {
		if (e) { [FGUtil alert:self title:L(@"Could not update favorites") message:e.localizedDescription]; return; }
		self.favorite = on;
		[FGPeople setFavorite:on of:self.profileId];
		[self render];
		if (on) [self loadNote];
	}];
}

- (void)more {
	UIAlertController *a = [UIAlertController alertControllerWithTitle:nil message:nil preferredStyle:UIAlertControllerStyleActionSheet];
	[a addAction:[UIAlertAction actionWithTitle:[NSString stringWithFormat:L(@"Copy ID %@"), self.profileId] style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { [self copyId]; }]];
	if (!self.isMe) {
		[a addAction:[UIAlertAction actionWithTitle:L(@"Hide from my grid") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { [FGActions hide:self.profileId name:[FGUtil str:self.profile[@"displayName"]] from:self]; }]];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Block") style:UIAlertActionStyleDestructive handler:^(UIAlertAction *x) {
			[FGActions block:self.profileId name:[FGUtil str:self.profile[@"displayName"]] from:self done:^{ [self showBlocked]; }];
		}]];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Report") style:UIAlertActionStyleDestructive handler:^(UIAlertAction *x) { [FGActions report:self.profileId name:[FGUtil str:self.profile[@"displayName"]] from:self inChat:NO]; }]];
	}
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[FGActions present:a from:self];
}

- (void)loadNote {
	[FGAPI note:self.profileId completion:^(NSDictionary *note, NSError *e) {
		if (e || (!note && !self.note)) return;
		self.note = note;
		if (self.profile && self.favorite) [self render];
	}];
}

- (void)editNote {
	FGNoteViewController *vc = [[FGNoteViewController alloc] initWithProfileId:self.profileId name:[FGUtil str:self.profile[@"displayName"]]];
	__weak typeof(self) me = self;
	vc.onSaved = ^(NSDictionary *note) { me.note = note; if (me.profile) [me render]; };
	[self.navigationController pushViewController:vc animated:YES];
}

@end

#pragma mark - Neighbouring profiles, a swipe away

// The pages follow the finger; the two neighbours are ready before the swipe, so
// that nothing flashes between two profiles.
@implementation FGProfilePager

+ (UIViewController *)openerFor:(NSString *)profileId among:(NSArray<NSDictionary *> *)people {
	NSMutableArray *others = [NSMutableArray array];
	NSInteger at = -1;
	for (NSDictionary *d in people) {
		NSString *pid = [FGUtil str:d[@"profileId"]];
		if (!pid.length || [pid isEqualToString:[FGCore shared].profileId]) continue;
		if (at < 0 && [pid isEqualToString:profileId]) at = others.count;
		[others addObject:d];
	}
	if (at < 0) return [[FGProfileViewController alloc] initWithProfileId:profileId];
	FGProfilePager *p = [FGProfilePager new];
	p.people = others;
	p.index = at;
	p.made = [NSMutableDictionary dictionary];
	p.hidesBottomBarWhenPushed = YES;
	return p;
}

- (nullable FGProfileViewController *)page:(NSInteger)i {
	if (i < 0 || i >= (NSInteger)self.people.count) return nil;
	FGProfileViewController *vc = self.made[@(i)];
	if (vc) return vc;
	vc = [[FGProfileViewController alloc] initWithProfileId:[FGUtil str:self.people[i][@"profileId"]]];
	vc.seed = self.people[i];
	vc.pager_ = self;
	self.made[@(i)] = vc;
	return vc;
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.view.backgroundColor = [FGTheme background];
	self.pages = [[UIPageViewController alloc] initWithTransitionStyle:UIPageViewControllerTransitionStyleScroll
		navigationOrientation:UIPageViewControllerNavigationOrientationHorizontal options:@{UIPageViewControllerOptionInterPageSpacingKey: @12}];
	self.pages.dataSource = self;
	self.pages.delegate = self;
	[self addChildViewController:self.pages];
	self.pages.view.frame = self.view.bounds;
	self.pages.view.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
	[self.view addSubview:self.pages.view];
	[self.pages didMoveToParentViewController:self];
	FGProfileViewController *first = [self page:self.index];
	[self.pages setViewControllers:@[first] direction:UIPageViewControllerNavigationDirectionForward animated:NO completion:nil];
	[self sync:first];
	// From the left edge, the gesture still goes back to the grid.
	UIGestureRecognizer *back = self.navigationController.interactivePopGestureRecognizer;
	if (back) for (UIView *v in self.pages.view.subviews) if ([v isKindOfClass:[UIScrollView class]]) [((UIScrollView *)v).panGestureRecognizer requireGestureRecognizerToFail:back];
}

- (void)viewDidAppear:(BOOL)animated { [super viewDidAppear:animated]; [self prepare]; }

// The two neighbours made ready, the far ones let go.
- (void)prepare {
	for (NSNumber *k in self.made.allKeys) if (labs(k.integerValue - self.index) > 2) [self.made removeObjectForKey:k];
	for (NSNumber *d in @[@1, @-1]) [[self page:self.index + d.integerValue] loadViewIfNeeded];
}

- (BOOL)shows:(FGProfileViewController *)vc { return self.made[@(self.index)] == vc; }

- (nullable FGProfileViewController *)shownPage { return self.made[@(self.index)]; }

// The title and the menu are those of the page shown.
- (void)sync:(FGProfileViewController *)vc {
	if (![self shows:vc]) return;
	self.title = vc.title;
	self.navigationItem.rightBarButtonItem = vc.navigationItem.rightBarButtonItem;
}

- (NSInteger)indexOf:(UIViewController *)vc {
	for (NSNumber *k in self.made) if (self.made[k] == vc) return k.integerValue;
	return self.index;
}
- (UIViewController *)pageViewController:(UIPageViewController *)p viewControllerBeforeViewController:(UIViewController *)vc { return [self page:[self indexOf:vc] - 1]; }
- (UIViewController *)pageViewController:(UIPageViewController *)p viewControllerAfterViewController:(UIViewController *)vc { return [self page:[self indexOf:vc] + 1]; }

- (void)pageViewController:(UIPageViewController *)p didFinishAnimating:(BOOL)finished previousViewControllers:(NSArray<UIViewController *> *)previous transitionCompleted:(BOOL)completed {
	if (!completed) return;
	FGProfileViewController *now = (FGProfileViewController *)p.viewControllers.firstObject;
	self.index = [self indexOf:now];
	[self sync:now];
	[self prepare];
}

@end
