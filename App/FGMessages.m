#import "FG.h"

// Messages tab: the inbox (table) and the albums shared with me (grid).

#pragma mark - Container

@interface FGMessagesViewController ()
@property (nonatomic, strong, nullable) UIView *actionBar;   // selection mode: in place of the tabs
@property (nonatomic, strong) FGPills *segment;
@property (nonatomic, strong) FGInboxViewController *inbox;
@property (nonatomic, strong) FGSharedAlbumsViewController *albums;
@property (nonatomic, strong) UILabel *countLabel;
@property (nonatomic, strong) UILabel *pickedLabel;
@property (nonatomic, copy) NSString *inboxCount;
@property (nonatomic, copy) NSString *albumsCount;
@end

@implementation FGMessagesViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.view.backgroundColor = [FGTheme background];
	self.inbox = [[FGInboxViewController alloc] initWithStyle:UITableViewStylePlain];
	self.albums = [[FGSharedAlbumsViewController alloc] initWithCollectionViewLayout:[UICollectionViewFlowLayout new]];
	for (UIViewController *vc in @[self.albums, self.inbox]) {
		[self addChildViewController:vc];
		vc.view.frame = self.view.bounds;
		vc.view.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
		[self.view addSubview:vc.view];
		[vc didMoveToParentViewController:self];
	}
	self.segment = [[FGPills alloc] initWithItems:@[L(@"Messages"), L(@"Albums")]];
	self.segment.selectedSegmentIndex = 0;
	[self.segment addTarget:self action:@selector(switched) forControlEvents:UIControlEventValueChanged];
	self.navigationItem.titleView = self.segment;
	// Selection: a round "…" as in iOS apps; "Done" while selecting.
	UIBarButtonItem *select = [[UIBarButtonItem alloc] initWithImage:[FGIcons named:@"dots-v"] style:UIBarButtonItemStylePlain target:self action:@selector(select)];
	select.accessibilityLabel = L(@"Select");
	self.countLabel = [FGTheme label:15 weight:UIFontWeightRegular color:[FGTheme muted]];
	self.countLabel.translatesAutoresizingMaskIntoConstraints = YES;
	self.pickedLabel = [FGTheme label:15 weight:UIFontWeightSemibold color:[FGTheme accent]];
	self.pickedLabel.translatesAutoresizingMaskIntoConstraints = YES;
	self.navigationItem.leftBarButtonItems = @[select, [[UIBarButtonItem alloc] initWithCustomView:self.pickedLabel]];
	// Top of the list, or its end (older conversations load on the way).
	// The two arrows side by side, close together, so the title keeps its room.
	UIButton *(^arrow)(UIImage *, SEL, NSString *) = ^(UIImage *image, SEL action, NSString *label) {
		UIButton *b = [UIButton buttonWithType:UIButtonTypeSystem];
		[b setImage:image forState:UIControlStateNormal];
		b.frame = CGRectMake(0, 0, 28, 36);
		b.accessibilityLabel = label;
		[b addTarget:self action:action forControlEvents:UIControlEventTouchUpInside];
		return b;
	};
	UIView *arrows = [[UIView alloc] initWithFrame:CGRectMake(0, 0, 58, 36)];
	UIButton *top = arrow([FGIcons up], @selector(toTop), L(@"Back to top"));
	UIButton *end = arrow([FGIcons named:@"down"], @selector(toEnd), L(@"To the oldest"));
	end.frame = CGRectMake(30, 0, 28, 36);
	[arrows addSubview:top];
	[arrows addSubview:end];
	self.navigationItem.rightBarButtonItems = @[[[UIBarButtonItem alloc] initWithCustomView:self.countLabel], [[UIBarButtonItem alloc] initWithCustomView:arrows]];
	__weak typeof(self) me = self;
	self.inbox.onCount = ^(NSUInteger shown, BOOL more) { me.inboxCount = [NSString stringWithFormat:more ? @"%lu+" : @"%lu", (unsigned long)shown]; [me showCount]; };
	self.albums.onCount = ^(NSUInteger shown, BOOL more) { me.albumsCount = [NSString stringWithFormat:@"%lu", (unsigned long)shown]; [me showCount]; };
	self.inbox.onPicked = ^(NSUInteger n) { [me showPicked:n]; };
	self.albums.onPicked = ^(NSUInteger n) { [me showPicked:n]; };
	[self switched];
}

- (BOOL)showsAlbums { return self.segment.selectedSegmentIndex == 1; }

- (UIScrollView *)list { return self.showsAlbums ? self.albums.collectionView : self.inbox.tableView; }

- (void)toTop {
	UIScrollView *l = self.list;
	[l setContentOffset:CGPointMake(0, -l.adjustedContentInset.top) animated:YES];
}

- (void)toEnd {
	UIScrollView *l = self.list;
	CGFloat bottom = l.contentSize.height - l.bounds.size.height + l.adjustedContentInset.bottom;
	[l setContentOffset:CGPointMake(0, MAX(-l.adjustedContentInset.top, bottom)) animated:YES];
}

// How many are ticked, next to "Done" while selecting.
- (void)showPicked:(NSUInteger)n {
	self.pickedLabel.text = self.isEditing ? [NSString stringWithFormat:@"%lu", (unsigned long)n] : @"";
	[self.pickedLabel sizeToFit];
}

// How many conversations (or albums) the chosen filters show; "+" while more pages remain.
- (void)showCount {
	self.countLabel.text = (self.showsAlbums ? self.albumsCount : self.inboxCount) ?: @"";
	[self.countLabel sizeToFit];
}

- (void)switched {
	if (self.isEditing) [self select];
	self.inbox.view.hidden = self.showsAlbums;
	self.albums.view.hidden = !self.showsAlbums;
	[self showCount];
	if (self.showsAlbums) [[NSNotificationCenter defaultCenter] postNotificationName:FGAlbumsChangedNotification object:nil];
}

// Selection mode of the visible list; its actions go in the bottom bar.
- (void)select {
	BOOL on = !self.isEditing;
	[super setEditing:on animated:YES];
	if (on ? self.showsAlbums : self.albums.isEditing) [self.albums toggleSelect];
	if (on ? !self.showsAlbums : self.inbox.selecting) [self.inbox toggleSelect];
	UIBarButtonItem *button = self.navigationItem.leftBarButtonItems.firstObject;
	button.image = on ? nil : [FGIcons named:@"dots-v"];
	button.title = on ? L(@"Done") : nil;
	button.style = on ? UIBarButtonItemStyleDone : UIBarButtonItemStylePlain;
	[self showPicked:0];
	[self showActionBar:on];
}

// The actions of the selection take the exact place of the tabs, down to the
// bottom edge. (The navigation bar's own toolbar stays above the place of the
// tabs even once these are hidden.)
- (void)showActionBar:(BOOL)on {
	[self.actionBar removeFromSuperview];
	self.actionBar = nil;
	UITabBarController *tabs = self.tabBarController;
	if (!on || !tabs) return;
	UIView *back = [UIView new];
	back.translatesAutoresizingMaskIntoConstraints = NO;
	back.backgroundColor = [FGTheme surface];
	UIView *line = [UIView new];
	line.translatesAutoresizingMaskIntoConstraints = NO;
	line.backgroundColor = [FGTheme border];
	UIToolbar *bar = [[UIToolbar alloc] initWithFrame:CGRectMake(0, 0, tabs.view.bounds.size.width, 49)];
	bar.translatesAutoresizingMaskIntoConstraints = NO;
	bar.barStyle = [FGTheme barStyle];
	[bar setBackgroundImage:[UIImage new] forToolbarPosition:UIBarPositionAny barMetrics:UIBarMetricsDefault];
	[bar setShadowImage:[UIImage new] forToolbarPosition:UIBarPositionAny];
	bar.tintColor = [FGTheme accent];
	bar.items = self.toolbarItems;
	[back addSubview:bar];
	[back addSubview:line];
	[tabs.view addSubview:back];
	[NSLayoutConstraint activateConstraints:@[
		[back.topAnchor constraintEqualToAnchor:tabs.tabBar.topAnchor], [back.bottomAnchor constraintEqualToAnchor:tabs.view.bottomAnchor],
		[back.leadingAnchor constraintEqualToAnchor:tabs.view.leadingAnchor], [back.trailingAnchor constraintEqualToAnchor:tabs.view.trailingAnchor],
		[line.topAnchor constraintEqualToAnchor:back.topAnchor], [line.leadingAnchor constraintEqualToAnchor:back.leadingAnchor],
		[line.trailingAnchor constraintEqualToAnchor:back.trailingAnchor], [line.heightAnchor constraintEqualToConstant:1 / [UIScreen mainScreen].scale],
		[bar.leadingAnchor constraintEqualToAnchor:back.leadingAnchor], [bar.trailingAnchor constraintEqualToAnchor:back.trailingAnchor],
		[bar.topAnchor constraintEqualToAnchor:back.topAnchor], [bar.bottomAnchor constraintEqualToAnchor:tabs.view.safeAreaLayoutGuide.bottomAnchor],
	]];
	self.actionBar = back;
}

- (void)viewWillDisappear:(BOOL)animated {
	[super viewWillDisappear:animated];
	if (self.isEditing) [self select];
}

@end

#pragma mark - Has the other person read my last message?
// The inbox does not say it. The conversation does (lastReadTimestamp), so it
// is asked once per conversation whose last message is mine, two at a time,
// and kept until that conversation changes.

@interface FGReadStates : NSObject
@property (nonatomic, strong) NSMutableDictionary<NSString *, NSDictionary *> *known;   // id -> {activity, read, at}
@property (nonatomic, strong) NSMutableArray<NSDictionary *> *queue;
@property (nonatomic) NSInteger running;
@property (nonatomic, copy) void (^onChange)(void);
@end

@implementation FGReadStates

- (instancetype)init {
	if ((self = [super init])) { _known = [NSMutableDictionary dictionary]; _queue = [NSMutableArray array]; }
	return self;
}

+ (BOOL)lastIsMine:(NSDictionary *)d {
	NSDictionary *p = d[@"preview"];
	return [p isKindOfClass:[NSDictionary class]] && [[FGUtil str:p[@"senderId"]] isEqualToString:[FGCore shared].profileId];
}

// YES, NO, or nil when not known yet (a check is then queued).
- (NSNumber *)read:(NSDictionary *)d {
	if (![FGReadStates lastIsMine:d]) return @NO;
	NSString *cid = [FGUtil str:d[@"conversationId"]];
	double activity = FGDbl(d[@"lastActivityTimestamp"]);
	NSDictionary *k = self.known[cid];
	if (k && FGDbl(k[@"activity"]) == activity) {
		if (FGFlag(k[@"read"]) || FGFlag(k[@"closed"]) || CFAbsoluteTimeGetCurrent() - FGDbl(k[@"at"]) < 120) return k[@"read"];
	}
	for (NSDictionary *q in self.queue) if ([q[@"id"] isEqualToString:cid]) return k ? k[@"read"] : nil;
	[self.queue addObject:@{@"id": cid, @"activity": @(activity)}];
	[self next];
	return k && FGDbl(k[@"activity"]) == activity ? k[@"read"] : nil;
}

- (void)next {
	while (self.running < 2) {
		NSDictionary *job = nil;
		for (NSDictionary *q in self.queue) if (!q[@"started"]) { job = q; break; }
		if (!job) return;
		NSMutableDictionary *started = [job mutableCopy];
		started[@"started"] = @YES;
		self.queue[[self.queue indexOfObjectIdenticalTo:job]] = started;
		self.running++;
		[FGAPI messages:job[@"id"] pageKey:nil completion:^(id json, NSInteger status, NSError *error) {
			self.running--;
			[self.queue removeObjectIdenticalTo:started];
			BOOL read = !error && FGDbl([FGUtil value:json path:@"lastReadTimestamp"]) >= FGDbl(job[@"activity"]);
			self.known[job[@"id"]] = @{@"activity": job[@"activity"], @"read": @(read), @"at": @(CFAbsoluteTimeGetCurrent()), @"closed": @(status == 403)};   // 403: not asked again
			if (self.onChange) self.onChange();
			[self next];
		}];
	}
}

- (void)markRead:(NSString *)cid upTo:(double)timestamp {
	NSDictionary *k = self.known[cid];
	if (!k || FGDbl(k[@"activity"]) > timestamp) return;
	self.known[cid] = @{@"activity": k[@"activity"], @"read": @YES, @"at": @(CFAbsoluteTimeGetCurrent())};
	if (self.onChange) self.onChange();
}

@end

#pragma mark - Details of the people in the inbox
// For the filters on age, body, tribes…: the inbox does not carry them. One
// request per profile, three at a time, kept for a day.

@interface FGProfileDetails : NSObject
@property (nonatomic, strong) NSMutableDictionary<NSString *, NSDictionary *> *known;
@property (nonatomic, strong) NSMutableArray<NSString *> *waiting;
@property (nonatomic) NSInteger running;
@property (nonatomic, copy) void (^onChange)(void);
@end

@implementation FGProfileDetails

+ (NSArray *)keys { return @[@"age", @"height", @"weight", @"genders", @"profileTags", @"grindrTribes", @"bodyType", @"lookingFor", @"meetAt", @"nsfw", @"relationshipStatus", @"sexualHealth", @"sexualPosition"]; }

+ (NSString *)path {
	return [NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, YES).firstObject stringByAppendingPathComponent:@"fg-profiles.json"];
}

- (instancetype)init {
	if ((self = [super init])) {
		_waiting = [NSMutableArray array];
		_known = [NSMutableDictionary dictionary];
		NSDictionary *saved = [FGUtil parseJSON:[NSString stringWithContentsOfFile:[FGProfileDetails path] encoding:NSUTF8StringEncoding error:nil] ?: @"{}"];
		double limit = [[NSDate date] timeIntervalSince1970] - 86400;
		if ([saved isKindOfClass:[NSDictionary class]]) [saved enumerateKeysAndObjectsUsingBlock:^(NSString *k, NSDictionary *v, BOOL *stop) {
			if ([v isKindOfClass:[NSDictionary class]] && FGDbl(v[@"at"]) > limit && v[@"v2"]) self->_known[k] = v;   // v2: with the tags
		}];
	}
	return self;
}

- (nullable NSDictionary *)of:(NSString *)profileId {
	if (!profileId.length) return nil;
	NSDictionary *d = self.known[profileId];
	if (!d && ![self.waiting containsObject:profileId]) { [self.waiting addObject:profileId]; [self next]; }
	return d;
}

- (void)forgetWaiting { if (self.waiting.count > (NSUInteger)self.running) [self.waiting removeObjectsInRange:NSMakeRange(self.running, self.waiting.count - self.running)]; }

- (void)next {
	while (self.running < 3 && self.waiting.count > (NSUInteger)self.running) {
		NSString *pid = self.waiting[self.running];
		self.running++;
		[FGAPI profile:pid completion:^(id json, NSInteger status, NSError *error) {
			self.running--;
			[self.waiting removeObject:pid];
			NSDictionary *p = FGDicts([FGUtil value:json path:@"profiles"]).firstObject;
			NSMutableDictionary *kept = [@{@"at": @([[NSDate date] timeIntervalSince1970]), @"v2": @YES} mutableCopy];
			for (NSString *k in [FGProfileDetails keys]) if (p[k] && p[k] != [NSNull null]) kept[k] = p[k];
			// A profile that can't be read is not asked again and again.
			self.known[pid] = kept;
			if (self.onChange) self.onChange();
			[NSObject cancelPreviousPerformRequestsWithTarget:self selector:@selector(save) object:nil];
			[self performSelector:@selector(save) withObject:nil afterDelay:3];
			[self next];
		}];
	}
}

- (void)save { [[FGUtil jsonString:self.known] writeToFile:[FGProfileDetails path] atomically:YES encoding:NSUTF8StringEncoding error:nil]; }

@end

#pragma mark - Inbox

@interface FGInboxViewController ()
@property (nonatomic, strong) NSMutableArray<NSDictionary *> *all;       // as loaded
@property (nonatomic, strong) NSArray<NSDictionary *> *entries;          // after the filters done here
@property (nonatomic) NSInteger nextPage;
@property (nonatomic) NSInteger pages;
@property (nonatomic) BOOL loading;
@property (nonatomic) BOOL again;
@property (nonatomic) BOOL softWaiting;   // an update that waits for the selection to end
@property (nonatomic, strong) FGChipBar *bar;
@property (nonatomic, strong) FGReadStates *reads;
@property (nonatomic, strong) FGProfileDetails *details;
@property (nonatomic, readwrite) BOOL selecting;   // a swiped row also counts as "editing" for the table
// While the list is frozen (scrolled down, a filter, the oldest first or a selection), what came in waits here.
@property (nonatomic, strong) NSMutableArray<NSDictionary *> *pendingNew;    // conversations not in the list yet
@property (nonatomic, strong) NSMutableSet<NSString *> *pendingMoved;        // in the list, with a new message
@property (nonatomic) NSInteger untickedByArrival;                           // ticked, then a message came: unticked
@property (nonatomic, strong) NSMutableDictionary<NSString *, NSNumber *> *tickedAt;   // conversationId → lastActivityTimestamp when ticked
@property (nonatomic, strong) UIButton *banner;
@property (nonatomic, copy, nullable) NSString *dismissedBanner;   // swiped away: back only with something new
@property (nonatomic, copy) NSString *filtersShown;   // the filters the rows were chosen with
@property (nonatomic, strong) NSMutableSet<NSString *> *justMoved;   // went up in this update: never the anchor
@end

@implementation FGInboxViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.all = [NSMutableArray array];
	self.entries = @[];
	self.pendingNew = [NSMutableArray array];
	self.pendingMoved = [NSMutableSet set];
	self.tickedAt = [NSMutableDictionary dictionary];
	self.reads = [FGReadStates new];
	__weak typeof(self) me = self;
	self.details = [FGProfileDetails new];
	void (^changed)(void) = ^{
		[NSObject cancelPreviousPerformRequestsWithTarget:me selector:@selector(refilter) object:nil];
		[me performSelector:@selector(refilter) withObject:nil afterDelay:0.3];
	};
	self.reads.onChange = changed;
	self.details.onChange = changed;
	self.tableView.backgroundColor = [FGTheme background];
	self.tableView.rowHeight = 96;
	self.tableView.separatorInset = UIEdgeInsetsMake(0, 96, 0, 0);
	self.refreshControl = [UIRefreshControl new];
	[self.refreshControl addTarget:self action:@selector(reload) forControlEvents:UIControlEventValueChanged];
	self.tableView.allowsMultipleSelectionDuringEditing = YES;
	// Long press on a conversation: the selection mode, with this one already ticked.
	[self.tableView addGestureRecognizer:[[UILongPressGestureRecognizer alloc] initWithTarget:self action:@selector(pressed:)]];
	self.bar = [[FGChipBar alloc] initWithFrame:CGRectMake(0, 0, self.view.bounds.size.width, 48)];
	self.bar.onTap = ^(NSInteger i) { [me chipTapped:i]; };
	self.tableView.tableHeaderView = self.bar;
	[self refreshChips];
	NSNotificationCenter *nc = [NSNotificationCenter defaultCenter];
	[nc addObserver:self selector:@selector(wsEvent:) name:FGWSEventNotification object:nil];
	// A chat opened or read: merged into the list as it is (a full reload went back to
	// the first page only, and so lost my place further down).
	[nc addObserver:self selector:@selector(inboxChanged) name:FGInboxChangedNotification object:nil];

	// Stays at the top of the screen while the list is frozen: what moved, and a tap to put it in order.
	self.banner = [UIButton buttonWithType:UIButtonTypeSystem];
	self.banner.backgroundColor = [FGTheme accentFill];
	[self.banner setTitleColor:[FGTheme accentFillText] forState:UIControlStateNormal];
	self.banner.titleLabel.font = [UIFont systemFontOfSize:13 weight:UIFontWeightSemibold];
	self.banner.titleLabel.numberOfLines = 2;
	self.banner.titleLabel.textAlignment = NSTextAlignmentCenter;
	self.banner.contentEdgeInsets = UIEdgeInsetsMake(6, 14, 6, 14);
	self.banner.layer.cornerRadius = 16;
	self.banner.layer.zPosition = 10;
	self.banner.hidden = YES;
	[self.banner addTarget:self action:@selector(applyPending) forControlEvents:UIControlEventTouchUpInside];
	// Swiped up, it goes away like a notification.
	UISwipeGestureRecognizer *away = [[UISwipeGestureRecognizer alloc] initWithTarget:self action:@selector(swipeBannerAway)];
	away.direction = UISwipeGestureRecognizerDirectionUp;
	[self.banner addGestureRecognizer:away];
	[self.tableView addSubview:self.banner];
}

- (void)inboxChanged {
	[NSObject cancelPreviousPerformRequestsWithTarget:self selector:@selector(softUpdate) object:nil];
	[self performSelector:@selector(softUpdate) withObject:nil afterDelay:0.6];
}

#pragma mark Frozen list
// Scrolled down, with a filter, the oldest first or a selection: rows keep their
// place and nothing leaves the list; a row with a new message changes in place.
// What moved or came in is counted on the banner; a tap (or pulling down) puts it in order.

- (BOOL)oldestFirst { return FGFlag([FGInboxViewController filters][@"oldestFirst"]); }
- (BOOL)byDistance { return FGFlag([FGInboxViewController filters][@"byDistance"]); }
// A sort of its own (oldest or nearest first): always sorted again as a whole, never frozen in place.
- (BOOL)sortedOwn { return self.oldestFirst || self.byDistance; }

- (BOOL)anyFilter {
	NSDictionary *f = [FGInboxViewController filters];
	for (NSString *k in @[@"unreadOnly", @"favoritesOnly", @"onlineNowOnly", @"rightNowOnly", @"readByThem"]) if (FGFlag(f[k])) return YES;
	return [FGInboxViewController others] > 0 || [f[@"sexualPositions"] count] > 0;
}

// Under a filter the list is not frozen: a conversation with something new (from
// them or my answer) goes up in the same filtered list, and none leaves it (see refilter).
- (BOOL)frozen {
	UITableView *t = self.tableView;
	return t.isEditing || self.selecting || (!self.sortedOwn && !self.anyFilter && t.contentOffset.y > -t.adjustedContentInset.top + 1);
}

- (void)placeBanner {
	if (self.banner.hidden) return;
	UITableView *t = self.tableView;
	CGFloat w = MIN(t.bounds.size.width - 24, [self.banner sizeThatFits:CGSizeMake(t.bounds.size.width - 24, 60)].width);
	CGFloat h = MAX(32, [self.banner sizeThatFits:CGSizeMake(w, 60)].height);
	self.banner.frame = CGRectMake((t.bounds.size.width - w) / 2, t.contentOffset.y + t.adjustedContentInset.top + 6, w, h);
	[t bringSubviewToFront:self.banner];
}

- (void)updateBanner {
	NSMutableArray *parts = [NSMutableArray array];
	if (self.untickedByArrival) [parts addObject:[NSString stringWithFormat:L(@"%ld ticked conversation(s) got a new message and were unticked"), (long)self.untickedByArrival]];
	if (self.pendingMoved.count) [parts addObject:[NSString stringWithFormat:L(@"%ld conversation(s) with a new message"), (long)self.pendingMoved.count]];
	if (self.pendingNew.count) [parts addObject:[NSString stringWithFormat:L(@"%ld new conversation(s)"), (long)self.pendingNew.count]];
	self.banner.hidden = !parts.count;
	if (!parts.count) return;
	NSString *text = [@"↑ " stringByAppendingString:[parts componentsJoinedByString:@" · "]];
	if (!self.selecting && (self.pendingMoved.count || self.pendingNew.count)) text = [text stringByAppendingFormat:@" — %@", L(@"Refresh")];
	[self.banner setTitle:text forState:UIControlStateNormal];
	if ([text isEqualToString:self.dismissedBanner]) { self.banner.hidden = YES; return; }
	self.banner.alpha = 1;
	[self placeBanner];
}

- (void)swipeBannerAway {
	self.dismissedBanner = [self.banner titleForState:UIControlStateNormal];
	CGRect f = self.banner.frame;
	[UIView animateWithDuration:0.15 animations:^{
		self.banner.frame = CGRectOffset(f, 0, -f.size.height * 2);
		self.banner.alpha = 0;
	} completion:^(BOOL done) { self.banner.hidden = YES; self.banner.alpha = 1; self.banner.frame = f; }];
}

// Banner or pull down: what waited goes in, in order, and the list goes back to the top.
- (void)applyPending {
	if (self.selecting) { self.untickedByArrival = 0; [self updateBanner]; return; }   // order waits for the end of the selection
	if (!self.pendingNew.count && !self.pendingMoved.count) { [self updateBanner]; return; }
	NSMutableArray *moved = [NSMutableArray array];
	for (NSDictionary *d in [self.all copy]) if ([self.pendingMoved containsObject:[FGUtil str:d[@"conversationId"]]]) { [moved addObject:d]; [self.all removeObject:d]; }
	[moved addObjectsFromArray:self.pendingNew];
	[moved sortUsingComparator:^NSComparisonResult(NSDictionary *a, NSDictionary *b) { return [@(FGDbl(b[@"lastActivityTimestamp"])) compare:@(FGDbl(a[@"lastActivityTimestamp"]))]; }];
	[self.all insertObjects:moved atIndexes:[NSIndexSet indexSetWithIndexesInRange:NSMakeRange(0, moved.count)]];
	[self.pendingNew removeAllObjects];
	[self.pendingMoved removeAllObjects];
	self.untickedByArrival = 0;
	[self refilterForce:YES];
	UITableView *t = self.tableView;
	[t setContentOffset:CGPointMake(0, -t.adjustedContentInset.top) animated:YES];
	[self updateBanner];
}

- (void)scrollViewDidScroll:(UIScrollView *)scrollView {
	[self placeBanner];
	// Back at the very top, without a filter or a selection: the list is live again.
	if (!self.frozen && (self.pendingNew.count || self.pendingMoved.count)) {
		[NSObject cancelPreviousPerformRequestsWithTarget:self selector:@selector(applyPending) object:nil];
		[self performSelector:@selector(applyPending) withObject:nil afterDelay:0.3];
	}
}

// Same rows, same order; the selection is kept (minus what was unticked).
- (void)reloadKeepingSelection:(NSArray<NSDictionary *> *)rows {
	NSMutableSet *ticked = [NSMutableSet set];
	for (NSString *cid in self.selectedIds) if (self.tickedAt[cid]) [ticked addObject:cid];
	self.entries = rows;
	[self.tableView reloadData];
	if (!self.tableView.isEditing) return;
	[rows enumerateObjectsUsingBlock:^(NSDictionary *d, NSUInteger i, BOOL *stop) {
		if ([ticked containsObject:[FGUtil str:d[@"conversationId"]]])
			[self.tableView selectRowAtIndexPath:[NSIndexPath indexPathForRow:i inSection:0] animated:NO scrollPosition:UITableViewScrollPositionNone];
	}];
	[self pickedChanged];
}

// Back from a conversation: the list stays where it was; only what changed
// is brought in (pull down to reload everything).
- (void)viewWillAppear:(BOOL)animated {
	[super viewWillAppear:animated];
	[self refreshChips];
	if (self.all.count) [self softUpdate]; else [self reload];
}

- (void)wsEvent:(NSNotification *)note {
	NSString *type = note.userInfo[@"type"];
	if ([type isEqualToString:@"chat.v1.conversation_read"]) {
		NSDictionary *p = [FGUtil value:note.userInfo path:@"payload.payload"];
		if (![p isKindOfClass:[NSDictionary class]]) p = note.userInfo[@"payload"];
		if (![[FGUtil str:p[@"profileId"]] isEqualToString:[FGCore shared].profileId]) [self.reads markRead:[FGUtil str:p[@"conversationId"]] upTo:FGDbl(p[@"timestamp"])];
		return;
	}
	if ([type hasPrefix:@"chat.v1.message"] || [type hasPrefix:@"chat.v1.conversation"]) {
		[NSObject cancelPreviousPerformRequestsWithTarget:self selector:@selector(softUpdate) object:nil];
		[self performSelector:@selector(softUpdate) withObject:nil afterDelay:0.6];
	}
}

#pragma mark Filters
// Unread, favorites and Right Now are asked to Grindr. Online, read, distance
// and position are applied here, on data the inbox already contains.

+ (NSDictionary *)filters { return [[NSUserDefaults standardUserDefaults] dictionaryForKey:@"fg.inbox.filters"] ?: @{}; }

+ (void)setFilter:(NSString *)key value:(nullable id)value {
	NSMutableDictionary *f = [[self filters] mutableCopy];
	f[key] = value;
	[[NSUserDefaults standardUserDefaults] setObject:f forKey:@"fg.inbox.filters"];
}

// In the order of the chips: the quick ones, then Position, then all the filters at the far right.
- (NSArray *)toggles { return @[@"unreadOnly", @"favoritesOnly", @"onlineNowOnly", @"rightNowOnly", @"readByThem", @"sexualPositions", @"oldestFirst", @"byDistance", @""]; }

// The filters behind the first button, apart from the icons next to it.
+ (NSInteger)others {
	NSInteger n = 0;
	NSDictionary *f = [self filters];
	for (NSString *k in f) {
		if ([@[@"unreadOnly", @"favoritesOnly", @"onlineNowOnly", @"rightNowOnly", @"readByThem", @"positions", @"sexualPositions", @"oldestFirst", @"byDistance"] containsObject:k]) continue;
		if ([f[k] isKindOfClass:[NSArray class]] ? [f[k] count] > 0 : FGDbl(f[k]) > 0) n++;
	}
	return n;
}

- (void)refreshChips {
	NSDictionary *f = [FGInboxViewController filters];
	BOOL (^on)(NSString *) = ^BOOL(NSString *k) { return FGFlag(f[k]); };
	NSInteger more = [FGInboxViewController others];
	UIColor *off = [FGTheme muted];
	NSMutableDictionary *all = [@{@"icon": [FGIcons slidersColored:more ? [FGTheme accent] : off], @"on": @(more > 0), @"label": L(@"Filters")} mutableCopy];
	if (more) all[@"title"] = [NSString stringWithFormat:@"%ld", (long)more];
	NSUInteger roles = [f[@"sexualPositions"] isKindOfClass:[NSArray class]] ? [f[@"sexualPositions"] count] : 0;
	self.bar.chips = @[
		@{@"icon": [FGIcons envelope:on(@"unreadOnly") ? [FGTheme accent] : off], @"on": @(on(@"unreadOnly")), @"label": L(@"Unread")},
		@{@"icon": [FGIcons star:on(@"favoritesOnly")], @"on": @(on(@"favoritesOnly")), @"label": L(@"Favorites")},
		@{@"icon": [FGIcons dot:on(@"onlineNowOnly") ? [FGTheme online] : off], @"on": @(on(@"onlineNowOnly")), @"label": L(@"Online")},
		@{@"icon": [FGIcons jet:on(@"rightNowOnly") ? [FGIcons rightNowColor] : off], @"on": @(on(@"rightNowOnly")), @"label": L(@"Right Now")},
		@{@"icon": [FGIcons checks:on(@"readByThem") ? [FGIcons readColor] : off], @"on": @(on(@"readByThem")), @"label": L(@"Read by the other person")},
		@{@"icon": [FGIcons named:@"roles" color:roles ? [FGTheme accent] : off], @"on": @(roles > 0), @"label": L(@"Position"),
			@"title": roles ? [NSString stringWithFormat:@"%lu", (unsigned long)roles] : @""},
		@{@"icon": [FGIcons named:@"sort" color:on(@"oldestFirst") ? [FGTheme accent] : off], @"on": @(on(@"oldestFirst")), @"label": L(@"Oldest first")},
		// Nearest first: the conversations sorted by distance (the location icon of the chat).
		@{@"icon": [FGIcons named:@"here" color:on(@"byDistance") ? [FGTheme accent] : off], @"on": @(on(@"byDistance")), @"label": L(@"Nearest first")},
		all,
	];
}

- (void)chipTapped:(NSInteger)i {
	NSString *key = self.toggles[i];
	if (!key.length) {
		FGFiltersViewController *all = [[FGFiltersViewController alloc] initWithStyle:UITableViewStyleGrouped];
		all.inbox = YES;
		[self.navigationController pushViewController:all animated:YES];
		return;
	}
	if ([key isEqualToString:@"sexualPositions"]) {
		NSArray *now = [FGInboxViewController filters][@"sexualPositions"];
		FGChecklistViewController *c = [[FGChecklistViewController alloc] initWithTitle:L(@"Position") options:[FGFiltersViewController lists].firstObject[2]
			selected:[now isKindOfClass:[NSArray class]] ? now : @[] onChange:^(NSArray *chosen) {
			[FGInboxViewController setFilter:@"sexualPositions" value:chosen.count ? [chosen copy] : nil];
		}];
		[self.navigationController pushViewController:c animated:YES];
		return;
	}
	// One sort at a time: oldest first or nearest first.
	if ([key isEqualToString:@"oldestFirst"]) [FGInboxViewController setFilter:@"byDistance" value:nil];
	if ([key isEqualToString:@"byDistance"]) [FGInboxViewController setFilter:@"oldestFirst" value:nil];
	[FGInboxViewController setFilter:key value:@(!FGFlag([FGInboxViewController filters][key]))];
	[self refreshChips];
	[self reload];
}

- (BOOL)filtersHere {
	NSDictionary *f = [FGInboxViewController filters];
	return FGFlag(f[@"onlineNowOnly"]) || FGFlag(f[@"readByThem"]) || [FGInboxViewController others] > 0 || [f[@"sexualPositions"] count] > 0;
}

// value: a number or a list of numbers; an empty choice keeps everyone.
static BOOL FGMatches(id value, NSArray *chosen) {
	if (![chosen isKindOfClass:[NSArray class]] || !chosen.count) return YES;
	BOOL empty = !value || [value isKindOfClass:[NSNull class]] || ([value isKindOfClass:[NSArray class]] && ![value count]);
	if (empty) return [chosen containsObject:@(-1)];   // "not specified"
	// Tags are texts, everything else numbers.
	for (id v in [value isKindOfClass:[NSArray class]] ? value : value ? @[value] : @[]) if ([chosen containsObject:[v isKindOfClass:[NSString class]] ? v : @(FGInt(v))]) return YES;
	return NO;
}

static BOOL FGWithin(id value, id low, id high) {
	if (FGDbl(low) <= 0 && FGDbl(high) <= 0) return YES;
	double v = FGDbl(value);
	return v > 0 && v >= FGDbl(low) && (FGDbl(high) <= 0 || v <= FGDbl(high));
}

- (BOOL)keeps:(NSDictionary *)d filters:(NSDictionary *)f {
	NSDictionary *other = FGDicts(d[@"participants"]).firstObject;
	if (FGFlag(f[@"onlineNowOnly"]) && ![FGUtil isOnline:other[@"onlineUntil"]]) return NO;
	if (FGFlag(f[@"photoOnly"]) && ![FGUtil str:other[@"primaryMediaHash"]].length) return NO;
	double max = FGDbl(f[@"distance"]);
	if (max > 0) {
		id m = other[@"distanceMetres"] ?: other[@"distanceMeters"];
		if (!m || m == [NSNull null] || FGDbl(m) > max) return NO;
	}
	if (!FGMatches(other[@"position"], f[@"sexualPositions"])) return NO;
	// Details last: they cost a request.
	NSDictionary *lists = @{@"genders": @"genders", @"tags": @"profileTags", @"tribes": @"grindrTribes", @"bodyTypes": @"bodyType", @"lookingFor": @"lookingFor", @"meetAt": @"meetAt",
		@"nsfwPics": @"nsfw", @"relationshipStatuses": @"relationshipStatus", @"sexualHealth": @"sexualHealth"};
	BOOL needed = NO;
	for (NSString *k in lists) if ([f[k] isKindOfClass:[NSArray class]] && [f[k] count]) needed = YES;
	for (NSString *k in @[@"ageMin", @"ageMax", @"heightCmMin", @"heightCmMax", @"weightGramsMin", @"weightGramsMax"]) if (FGDbl(f[k]) > 0) needed = YES;
	if (needed) {
		NSDictionary *p = [self.details of:[FGUtil str:other[@"profileId"]]];
		if (!p) return NO;   // being read; the list is filtered again afterwards
		for (NSString *k in lists) if (!FGMatches(p[lists[k]], f[k])) return NO;
		if (!FGWithin(p[@"age"], f[@"ageMin"], f[@"ageMax"]) || !FGWithin(p[@"height"], f[@"heightCmMin"], f[@"heightCmMax"])
			|| !FGWithin(p[@"weight"], f[@"weightGramsMin"], f[@"weightGramsMax"])) return NO;
	}
	if (FGFlag(f[@"readByThem"]) && ![[self.reads read:d] boolValue]) return NO;
	return YES;
}

- (void)refilter { [self refilterForce:NO]; }

- (void)refilterForce:(BOOL)force {
	NSDictionary *f = [FGInboxViewController filters];
	// Filters changed (here or in the Filters screen): chosen again, that is what was asked.
	NSString *sig = [FGUtil jsonString:f] ?: @"";
	if (![sig isEqualToString:self.filtersShown ?: @""]) force = YES;
	self.filtersShown = sig;
	// Under a filter, a row already shown stays even when it stops matching (answered:
	// no longer unread), until the filters change or the list is reloaded.
	NSMutableSet *shownNow = [NSMutableSet set];
	if (!force && self.anyFilter) for (NSDictionary *d in self.entries) [shownNow addObject:[FGUtil str:d[@"conversationId"]]];
	NSMutableArray *kept = [NSMutableArray array];
	for (NSDictionary *d in self.all) if (!self.filtersHere || [self keeps:d filters:f] || [shownNow containsObject:[FGUtil str:d[@"conversationId"]]]) [kept addObject:d];
	// Oldest first: to answer the old ones in their order.
	if (self.oldestFirst) [kept sortUsingComparator:^NSComparisonResult(NSDictionary *a, NSDictionary *b) {
		return [@(FGDbl(a[@"lastActivityTimestamp"])) compare:@(FGDbl(b[@"lastActivityTimestamp"]))];
	}];
	// Nearest first; those without a distance at the end, newest first among equals.
	if (self.byDistance) [kept sortUsingComparator:^NSComparisonResult(NSDictionary *a, NSDictionary *b) {
		double (^far)(NSDictionary *) = ^double(NSDictionary *d) {
			NSDictionary *o = FGDicts(d[@"participants"]).firstObject;
			id m = o[@"distanceMetres"] ?: o[@"distanceMeters"];
			return (!m || m == [NSNull null]) ? DBL_MAX : FGDbl(m);
		};
		NSComparisonResult r = [@(far(a)) compare:@(far(b))];
		return r != NSOrderedSame ? r : [@(FGDbl(b[@"lastActivityTimestamp"])) compare:@(FGDbl(a[@"lastActivityTimestamp"]))];
	}];
	// A sort of its own is kept whole: the pages still loading take their place in it, not the end.
	if (!force && self.entries.count && self.frozen && !self.sortedOwn) {
		// Frozen: the rows shown stay, in their order, with what is new in them;
		// a page loaded further down adds its rows at the end.
		NSMutableDictionary *byId = [NSMutableDictionary dictionary];
		for (NSDictionary *d in self.all) byId[[FGUtil str:d[@"conversationId"]]] = d;
		NSMutableSet *shown = [NSMutableSet set], *waiting = [NSMutableSet set];
		for (NSDictionary *d in self.pendingNew) [waiting addObject:[FGUtil str:d[@"conversationId"]]];
		NSMutableArray *rows = [NSMutableArray array];
		for (NSDictionary *d in self.entries) {
			NSString *cid = [FGUtil str:d[@"conversationId"]];
			[shown addObject:cid];
			[rows addObject:byId[cid] ?: d];
		}
		for (NSDictionary *d in kept) {
			NSString *cid = [FGUtil str:d[@"conversationId"]];
			if (![shown containsObject:cid] && ![waiting containsObject:cid] && ![self.pendingMoved containsObject:cid]) [rows addObject:d];
		}
		[self reloadKeepingSelection:rows];
		if (self.onCount) self.onCount(rows.count, self.nextPage > 0);
		[self updateBanner];
		return;
	}
	if (self.tableView.isEditing) return;   // rows must not move under the selection
	// The conversation at the top of the screen stays at the same height, even
	// when new ones come in above it. At the very top, the new ones show.
	UITableView *t = self.tableView;
	CGFloat top = -t.adjustedContentInset.top;
	// The anchor is the first row on screen that did not just go up: the one I
	// answered leaves for the top, the screen stays where I was.
	NSIndexPath *first = nil;
	for (NSIndexPath *ip in t.indexPathsForVisibleRows) {
		if (ip.row >= (NSInteger)self.entries.count) continue;
		if ([self.justMoved containsObject:[FGUtil str:self.entries[ip.row][@"conversationId"]]]) continue;
		first = ip;
		break;
	}
	NSString *anchor = nil;
	CGFloat delta = 0;
	if (first && t.contentOffset.y > top + 1) {
		anchor = [FGUtil str:self.entries[first.row][@"conversationId"]];
		delta = [t rectForRowAtIndexPath:first].origin.y - t.contentOffset.y;
	}
	self.entries = kept;
	[t reloadData];
	if (anchor) {
		NSUInteger row = [kept indexOfObjectPassingTest:^BOOL(NSDictionary *d, NSUInteger i, BOOL *stop) { return [[FGUtil str:d[@"conversationId"]] isEqualToString:anchor]; }];
		if (row != NSNotFound) {
			[t layoutIfNeeded];
			CGFloat y = [t rectForRowAtIndexPath:[NSIndexPath indexPathForRow:row inSection:0]].origin.y - delta;
			CGFloat bottom = MAX(top, t.contentSize.height - t.bounds.size.height + t.adjustedContentInset.bottom);
			[t setContentOffset:CGPointMake(0, MIN(MAX(y, top), bottom)) animated:NO];
		}
	}
	if (self.onCount) self.onCount(kept.count, self.nextPage > 0);
}

// First page again, merged into the list as it is: a conversation with
// something new goes to the top, the others keep their place.
- (void)softUpdate {
	if (!self.all.count) { [self reload]; return; }
	if (self.loading) { self.softWaiting = YES; return; }
	NSDictionary *f = [FGInboxViewController filters];
	NSMutableDictionary *asked = [NSMutableDictionary dictionary];
	for (NSString *k in @[@"unreadOnly", @"favoritesOnly", @"rightNowOnly"]) if (FGFlag(f[k])) asked[k] = @YES;
	[FGAPI inboxPage:1 filters:asked.count ? asked : nil completion:^(id json, NSInteger status, NSError *error) {
		if (error) return;
		BOOL frozen = self.frozen;
		NSMutableArray *moved = [NSMutableArray array];
		NSInteger unread = 0;
		for (NSDictionary *e in FGDicts([FGUtil value:json path:@"entries"])) {
			NSDictionary *d = e[@"data"];
			if (![d isKindOfClass:[NSDictionary class]]) continue;
			unread += (NSInteger)FGInt(d[@"unreadCount"]);
			NSString *cid = [FGUtil str:d[@"conversationId"]];
			NSUInteger i = [self.all indexOfObjectPassingTest:^BOOL(NSDictionary *o, NSUInteger n, BOOL *stop) { return [[FGUtil str:o[@"conversationId"]] isEqualToString:cid]; }];
			if (i == NSNotFound) {
				if (!frozen) { [moved addObject:d]; continue; }
				NSUInteger w = [self.pendingNew indexOfObjectPassingTest:^BOOL(NSDictionary *o, NSUInteger n, BOOL *stop) { return [[FGUtil str:o[@"conversationId"]] isEqualToString:cid]; }];
				if (w == NSNotFound) [self.pendingNew addObject:d]; else self.pendingNew[w] = d;
				continue;
			}
			BOOL newer = FGDbl(d[@"lastActivityTimestamp"]) > FGDbl(self.all[i][@"lastActivityTimestamp"]);
			// My own answer is not news: the row is brought up to date where it is.
			BOOL fromThem = newer && ![FGReadStates lastIsMine:d];
			if (fromThem && self.tickedAt[cid] && FGDbl(d[@"lastActivityTimestamp"]) > [self.tickedAt[cid] doubleValue]) {
				// Ticked, then a message came: unticked, so that it cannot be deleted unseen.
				[self.tickedAt removeObjectForKey:cid];
				self.untickedByArrival++;
			}
			if (newer && !frozen) {
				[self.all removeObjectAtIndex:i];
				[moved addObject:d];
				if (!self.justMoved) self.justMoved = [NSMutableSet set];
				[self.justMoved addObject:cid];
			} else {
				if (fromThem) [self.pendingMoved addObject:cid];
				self.all[i] = d;   // frozen, or read, renamed…: same place
			}
		}
		[self.all insertObjects:moved atIndexes:[NSIndexSet indexSetWithIndexesInRange:NSMakeRange(0, moved.count)]];
		if (!asked.count) {
			self.navigationController.tabBarItem.badgeValue = unread ? [NSString stringWithFormat:@"%ld", (long)unread] : nil;
			[[FGNotifier shared] setUnreadMessages:unread];
		}
		[self refilter];
		if (!asked.count) [self.justMoved removeAllObjects];
		// With a filter asked to Grindr, a row can stop matching (answered: no longer
		// unread) and so be missing from the answer: the plain first page updates it in place.
		if (asked.count) [FGAPI inboxPage:1 filters:nil completion:^(id json2, NSInteger s2, NSError *e2) {
			if (e2) return;
			BOOL any = NO;
			for (NSDictionary *e in FGDicts([FGUtil value:json2 path:@"entries"])) {
				NSDictionary *d = e[@"data"];
				if (![d isKindOfClass:[NSDictionary class]]) continue;
				NSString *cid = [FGUtil str:d[@"conversationId"]];
				NSUInteger i = [self.all indexOfObjectPassingTest:^BOOL(NSDictionary *o, NSUInteger n, BOOL *stop) { return [[FGUtil str:o[@"conversationId"]] isEqualToString:cid]; }];
				if (i == NSNotFound || FGDbl(d[@"lastActivityTimestamp"]) < FGDbl(self.all[i][@"lastActivityTimestamp"])) continue;
				if ([d isEqual:self.all[i]]) continue;
				any = YES;
				if (FGDbl(d[@"lastActivityTimestamp"]) > FGDbl(self.all[i][@"lastActivityTimestamp"]) && !self.frozen) {
					[self.all removeObjectAtIndex:i];   // answered: up in the same list
					[self.all insertObject:d atIndex:0];
					if (!self.justMoved) self.justMoved = [NSMutableSet set];
					[self.justMoved addObject:cid];
				} else self.all[i] = d;
			}
			if (any) [self refilter];
			[self.justMoved removeAllObjects];
		}];
	}];
}

#pragma mark Loading

- (void)reload {
	if (self.tableView.isEditing) { [self.refreshControl endRefreshing]; return; }
	// Everything again, in order: nothing waits any more.
	[self.pendingNew removeAllObjects];
	[self.pendingMoved removeAllObjects];
	self.untickedByArrival = 0;
	[self updateBanner];
	if (self.loading) { self.again = YES; return; }
	if (![FGInboxViewController others]) [self.details forgetWaiting];
	self.nextPage = 1;
	self.pages = 0;
	[self loadPage:YES];
}

- (void)loadPage:(BOOL)reset {
	if (self.loading || self.nextPage <= 0) { [self.refreshControl endRefreshing]; return; }
	self.loading = YES;
	NSDictionary *f = [FGInboxViewController filters];
	NSMutableDictionary *asked = [NSMutableDictionary dictionary];
	for (NSString *k in @[@"unreadOnly", @"favoritesOnly", @"rightNowOnly"]) if (FGFlag(f[k])) asked[k] = @YES;
	[FGAPI inboxPage:self.nextPage filters:asked.count ? asked : nil completion:^(id json, NSInteger status, NSError *error) {
		self.loading = NO;
		[self.refreshControl endRefreshing];
		if (self.again) { self.again = NO; [self reload]; return; }
		if (error) return;
		if (reset) [self.all removeAllObjects];
		self.pages++;
		NSInteger unread = 0;
		NSMutableSet *seen = [NSMutableSet set];
		for (NSDictionary *d in self.all) [seen addObject:[FGUtil str:d[@"conversationId"]]];
		for (NSDictionary *e in FGDicts([FGUtil value:json path:@"entries"])) {
			NSDictionary *d = e[@"data"];
			if (![d isKindOfClass:[NSDictionary class]]) continue;
			unread += (NSInteger)FGInt(d[@"unreadCount"]);
			if ([seen containsObject:[FGUtil str:d[@"conversationId"]]]) continue;
			[self.all addObject:d];
			NSDictionary *other = FGDicts(d[@"participants"]).firstObject;
			[[FGNotifier shared] rememberMuted:FGFlag(d[@"muted"]) conversation:[FGUtil str:d[@"conversationId"]]];
			[[FGNotifier shared] rememberName:[FGUtil str:d[@"name"]] forProfile:[FGUtil str:other[@"profileId"]]];
		}
		id next = [FGUtil value:json path:@"nextPage"];
		self.nextPage = [next isKindOfClass:[NSNumber class]] ? (NSInteger)FGInt(next) : 0;
		if (reset && !asked.count) {
			self.navigationController.tabBarItem.badgeValue = unread ? [NSString stringWithFormat:@"%ld", (long)unread] : nil;
			[[FGNotifier shared] setUnreadMessages:unread];
		}
		[self refilterForce:reset];
		// Oldest or nearest first needs the whole inbox (the oldest are on the last page).
		if (self.sortedOwn && self.nextPage > 0 && self.pages < 60) { [self loadPage:NO]; return; }
		// A filter applied here can empty a page: look further, within reason.
		if (self.filtersHere && self.entries.count < 12 && self.nextPage > 0 && self.pages < 10) [self loadPage:NO];
	}];
}

- (NSString *)previewText:(NSDictionary *)d {
	NSDictionary *p = d[@"preview"];
	if (![p isKindOfClass:[NSDictionary class]]) return @"";
	NSString *type = [FGUtil str:p[@"type"]];
	NSString *text = [FGUtil str:p[@"text"]];
	if (!text.length) text = [FGUtil str:p[@"albumContentReply"]];
	if (!text.length) text = [FGUtil str:p[@"photoContentReply"]];
	if (text.length) return text;
	NSDictionary *labels = @{@"Image": @"📷 Photo", @"ExpiringImage": @"📷 View-once photo", @"Album": @"🗂 Album",
		@"ExpiringAlbum": @"🗂 Album", @"ExpiringAlbumV2": @"🗂 Album", @"Audio": @"🎤 Voice message", @"Video": @"🎬 Video",
		@"PrivateVideo": @"🎬 Private video", @"NonExpiringVideo": @"🎬 Video", @"VideoCall": @"📹 Video call", @"ProfileLink": @"👤 Shared profile",
		@"AlbumContentReaction": @"🔥 Reacted to an album photo", @"StoryReaction": @"Reacted to a story",
		@"Location": @"📍 Location", @"Giphy": @"GIF", @"Gaymoji": @"Gaymoji", @"Retract": @"Message unsent"};
	return labels[type] ? L(labels[type]) : L(@"Message not supported yet");
}

#pragma mark Table

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return self.entries.count; }

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section {
	if (self.entries.count) return nil;
	if (self.loading || self.reads.queue.count || self.details.waiting.count) return L(@"Loading…");
	return self.all.count || [FGInboxViewController filters].count ? L(@"No conversation matches these filters.") : L(@"No conversations.");
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
	FGRowCell *cell = [FGRowCell dequeue:tableView];
	NSDictionary *d = self.entries[indexPath.row];
	NSDictionary *other = FGDicts(d[@"participants"]).firstObject;
	NSString *hash = [FGUtil str:other[@"primaryMediaHash"]];
	[cell.picture fg_setURL:hash.length ? [FGUtil thumbURL:hash] : nil placeholder:hash.length ? nil : [FGIcons noPhoto]];
	NSString *pid = [FGUtil str:other[@"profileId"]];
	__weak typeof(self) me = self;
	cell.onPicture = ^{ [FGActions openProfile:me.navigationController profile:pid]; };
	NSString *name = [FGUtil str:d[@"name"]];
	NSInteger unread = (NSInteger)FGInt(d[@"unreadCount"]);
	UIFont *font = [UIFont systemFontOfSize:16 weight:unread ? UIFontWeightBold : UIFontWeightMedium];
	NSDictionary *titleStyle = @{NSFontAttributeName: font, NSForegroundColorAttributeName: [FGTheme text]};
	NSMutableAttributedString *title = [NSMutableAttributedString new];
	if (FGFlag(d[@"pinned"])) {
		[title appendAttributedString:[FGIcons text:@"pushpin-on" color:[FGTheme accent] font:font]];
		[title appendAttributedString:[[NSAttributedString alloc] initWithString:@" " attributes:titleStyle]];
	}
	[title appendAttributedString:[[NSAttributedString alloc] initWithString:name.length ? name : L(@"Someone") attributes:titleStyle]];
	if (FGFlag(d[@"muted"])) {
		[title appendAttributedString:[[NSAttributedString alloc] initWithString:@" " attributes:titleStyle]];
		[title appendAttributedString:[FGIcons text:@"bell-off" color:[FGTheme muted] font:font]];
	}
	cell.title.attributedText = title;
	[cell showOnline:[FGUtil isOnline:other[@"onlineUntil"]] visiting:[FGPeople visiting:pid]];
	cell.favorite = FGFlag(d[@"favorite"]);
	NSNumber *rn = [FGPeople rightNowIn:d];
	cell.rightNow = rn ? rn.boolValue : [FGPeople rightNow:pid];

	NSMutableAttributedString *detail = [NSMutableAttributedString new];
	UIFont *small = [UIFont systemFontOfSize:13];
	NSDictionary *plain = @{NSFontAttributeName: small, NSForegroundColorAttributeName: unread ? [FGTheme text] : [FGTheme muted]};
	if ([FGReadStates lastIsMine:d]) {
		BOOL read = [[self.reads read:d] boolValue];
		[detail appendAttributedString:[FGIcons text:read ? @"checks" : @"check" color:read ? [FGIcons readColor] : [FGTheme muted] font:small]];
		[detail appendAttributedString:[[NSAttributedString alloc] initWithString:@" " attributes:plain]];
	}
	NSString *preview = [[self previewText:d] stringByReplacingOccurrencesOfString:@"\n" withString:@" "];
	if (preview.length > 70) preview = [[preview substringToIndex:[preview rangeOfComposedCharacterSequenceAtIndex:69].location] stringByAppendingString:@"…"];
	[detail appendAttributedString:[[NSAttributedString alloc] initWithString:preview attributes:plain]];
	NSMutableArray *meta = [NSMutableArray array];
	NSString *ago = [FGUtil agoText:d[@"lastActivityTimestamp"]];
	if (ago.length) [meta addObject:ago];
	NSString *distance = [FGUtil distanceText:other[@"distanceMetres"] ?: other[@"distanceMeters"]];
	if (distance.length) [meta addObject:distance];
	[detail appendAttributedString:[[NSAttributedString alloc] initWithString:[@"\n" stringByAppendingString:[meta componentsJoinedByString:@" · "]]
		attributes:@{NSForegroundColorAttributeName: [FGTheme muted], NSFontAttributeName: [UIFont systemFontOfSize:12]}]];
	cell.detail.attributedText = detail;
	if (unread) cell.badge.text = [NSString stringWithFormat:@"%ld", (long)unread];
	if (indexPath.row == (NSInteger)self.entries.count - 3) dispatch_async(dispatch_get_main_queue(), ^{ if (!tableView.isEditing) [self loadPage:NO]; });
	return cell;
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)indexPath {
	if (tableView.isEditing) { [self ticked:indexPath]; [self pickedChanged]; return; }   // selection mode
	[tableView deselectRowAtIndexPath:indexPath animated:YES];
	NSDictionary *d = self.entries[indexPath.row];
	NSDictionary *other = FGDicts(d[@"participants"]).firstObject;
	FGChatViewController *vc = [[FGChatViewController alloc] initWithConversationId:[FGUtil str:d[@"conversationId"]]
		profileId:[FGUtil str:other[@"profileId"]] name:[FGUtil str:d[@"name"]]];
	[self.navigationController pushViewController:vc animated:YES];
}

// Swipe left: Delete at once (a full swipe already says it, no question), Mute.
// Swipe right: Pin or Unpin.
- (UISwipeActionsConfiguration *)tableView:(UITableView *)tableView trailingSwipeActionsConfigurationForRowAtIndexPath:(NSIndexPath *)indexPath API_AVAILABLE(ios(11.0)) {
	if (indexPath.row >= (NSInteger)self.entries.count) return nil;
	NSDictionary *d = self.entries[indexPath.row];
	NSString *cid = [FGUtil str:d[@"conversationId"]];
	UIContextualAction *del = [UIContextualAction contextualActionWithStyle:UIContextualActionStyleDestructive title:L(@"Delete")
		handler:^(UIContextualAction *a, UIView *v, void (^done)(BOOL)) {
		[FGAPI deleteConversation:cid completion:^(id j, NSInteger s, NSError *e) {
			if (e) [FGUtil alert:self title:L(@"Failed") message:e.localizedDescription]; else [self removeRow:cid];
		}];
		done(YES);
	}];
	BOOL muted = FGFlag(d[@"muted"]);
	UIContextualAction *mute = [UIContextualAction contextualActionWithStyle:UIContextualActionStyleNormal title:muted ? L(@"Unmute") : L(@"Mute")
		handler:^(UIContextualAction *a, UIView *v, void (^done)(BOOL)) {
		[FGAPI muteConversation:cid muted:!muted completion:^(id j, NSInteger s, NSError *e) {
			if (e) [FGUtil alert:self title:L(@"Failed") message:e.localizedDescription]; else [self softUpdate];
		}];
		done(YES);
	}];
	mute.backgroundColor = [FGTheme border];
	UISwipeActionsConfiguration *c = [UISwipeActionsConfiguration configurationWithActions:@[del, mute]];
	c.performsFirstActionWithFullSwipe = YES;
	return c;
}

- (UISwipeActionsConfiguration *)tableView:(UITableView *)tableView leadingSwipeActionsConfigurationForRowAtIndexPath:(NSIndexPath *)indexPath API_AVAILABLE(ios(11.0)) {
	if (indexPath.row >= (NSInteger)self.entries.count) return nil;
	NSDictionary *d = self.entries[indexPath.row];
	NSString *cid = [FGUtil str:d[@"conversationId"]];
	BOOL pinned = FGFlag(d[@"pinned"]);
	UIContextualAction *pin = [UIContextualAction contextualActionWithStyle:UIContextualActionStyleNormal title:pinned ? L(@"Unpin") : L(@"Pin")
		handler:^(UIContextualAction *a, UIView *v, void (^done)(BOOL)) {
		[FGAPI pinConversation:cid pinned:!pinned completion:^(id j, NSInteger s, NSError *e) {
			if (e) { [FGUtil alert:self title:L(@"Failed") message:e.localizedDescription]; return; }
			// Pinned ones go to the top in Grindr's order: reload, like Grindr's app.
			[self reload];
		}];
		done(YES);
	}];
	pin.backgroundColor = [UIColor colorWithRed:0x34 / 255.0 green:0xc7 / 255.0 blue:0x59 / 255.0 alpha:1];   // green, as in iOS
	UISwipeActionsConfiguration *c = [UISwipeActionsConfiguration configurationWithActions:@[pin]];
	c.performsFirstActionWithFullSwipe = YES;
	return c;
}

- (NSArray<UITableViewRowAction *> *)tableView:(UITableView *)tableView editActionsForRowAtIndexPath:(NSIndexPath *)indexPath {
	NSDictionary *d = self.entries[indexPath.row];
	NSString *cid = [FGUtil str:d[@"conversationId"]];
	FGJSONBlock done = ^(id j, NSInteger s, NSError *e) {
		if (e) [FGUtil alert:self title:L(@"Failed") message:e.localizedDescription];
		[self.tableView setEditing:NO animated:YES];
		[self reload];
	};
	UITableViewRowAction *del = [UITableViewRowAction rowActionWithStyle:UITableViewRowActionStyleDestructive title:L(@"Delete")
		handler:^(UITableViewRowAction *a, NSIndexPath *ip) {
		[FGActions confirm:L(@"Delete this conversation?") message:L(@"It is removed from your inbox.") button:L(@"Delete") from:self action:^{
			[FGAPI deleteConversation:cid completion:^(id j, NSInteger s, NSError *e) {
				[self.tableView setEditing:NO animated:YES];
				if (e) [FGUtil alert:self title:L(@"Failed") message:e.localizedDescription]; else [self removeRow:cid];
			}];
		}];
	}];
	BOOL pinned = FGFlag(d[@"pinned"]);
	UITableViewRowAction *pin = [UITableViewRowAction rowActionWithStyle:UITableViewRowActionStyleNormal title:pinned ? L(@"Unpin") : L(@"Pin")
		handler:^(UITableViewRowAction *a, NSIndexPath *ip) { [FGAPI pinConversation:cid pinned:!pinned completion:done]; }];
	pin.backgroundColor = [FGTheme border];
	BOOL muted = FGFlag(d[@"muted"]);
	UITableViewRowAction *mute = [UITableViewRowAction rowActionWithStyle:UITableViewRowActionStyleNormal title:muted ? L(@"Unmute") : L(@"Mute")
		handler:^(UITableViewRowAction *a, NSIndexPath *ip) { [FGAPI muteConversation:cid muted:!muted completion:done]; }];
	mute.backgroundColor = [FGTheme surface2];
	return @[del, pin, mute];
}

#pragma mark Selection

- (UIBarButtonItem *)tool:(UIImage *)icon label:(NSString *)label action:(SEL)action {
	UIBarButtonItem *b = [[UIBarButtonItem alloc] initWithImage:icon style:UIBarButtonItemStylePlain target:self action:action];
	b.accessibilityLabel = label;
	return b;
}

- (void)toggleSelect {
	BOOL on = self.selecting = !self.selecting;
	[self.tableView setEditing:NO animated:NO];   // closes a swiped row first
	[self.tableView setEditing:on animated:YES];
	[self.tickedAt removeAllObjects];
	self.untickedByArrival = 0;
	[self updateBanner];
	if (!on) {
		// What came in meanwhile waits on the banner, or goes in at once at the top without a filter.
		self.softWaiting = NO;
		[self softUpdate];
		return;
	}
	UIBarButtonItem *(^flex)(void) = ^{ return [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemFlexibleSpace target:nil action:nil]; };
	UIBarButtonItem *trash = [self tool:[FGIcons trash] label:L(@"Delete") action:@selector(bulkDelete)];
	trash.tintColor = [FGTheme danger];
	self.parentViewController.toolbarItems = @[
		[self tool:[FGIcons pushpin:NO] label:L(@"Pin") action:@selector(bulkPin)], flex(),
		[self tool:[FGIcons pushpin:YES] label:L(@"Unpin") action:@selector(bulkUnpin)], flex(),
		[self tool:[FGIcons bell:YES] label:L(@"Mute") action:@selector(bulkMute)], flex(),
		[self tool:[FGIcons bell:NO] label:L(@"Unmute") action:@selector(bulkUnmute)], flex(),
		[self tool:[[FGIcons checks:[FGIcons readColor]] imageWithRenderingMode:UIImageRenderingModeAlwaysOriginal] label:L(@"Mark as read") action:@selector(bulkRead)], flex(), trash];
}

- (void)tableView:(UITableView *)tableView didDeselectRowAtIndexPath:(NSIndexPath *)indexPath {
	if (indexPath.row < (NSInteger)self.entries.count) [self.tickedAt removeObjectForKey:[FGUtil str:self.entries[indexPath.row][@"conversationId"]]];
	if (tableView.isEditing) [self pickedChanged];
}

// When it was ticked: a message after that unticks it.
- (void)ticked:(NSIndexPath *)ip {
	if (ip.row >= (NSInteger)self.entries.count) return;
	NSDictionary *d = self.entries[ip.row];
	self.tickedAt[[FGUtil str:d[@"conversationId"]]] = @(FGDbl(d[@"lastActivityTimestamp"]));
}

- (void)pickedChanged {
	if (self.selecting && self.onPicked) self.onPicked(self.tableView.indexPathsForSelectedRows.count);
}

- (void)pressed:(UILongPressGestureRecognizer *)g {
	if (g.state != UIGestureRecognizerStateBegan) return;
	NSIndexPath *ip = [self.tableView indexPathForRowAtPoint:[g locationInView:self.tableView]];
	if (!ip || ip.row >= (NSInteger)self.entries.count) return;
	if (!self.selecting) [self.parentViewController performSelector:@selector(select)];
	if (@available(iOS 10.0, *)) [[UISelectionFeedbackGenerator new] selectionChanged];
	[self.tableView selectRowAtIndexPath:ip animated:YES scrollPosition:UITableViewScrollPositionNone];
	[self ticked:ip];
	[self pickedChanged];
}

- (NSArray<NSString *> *)selectedIds {
	NSMutableArray *list = [NSMutableArray array];
	for (NSIndexPath *ip in self.tableView.indexPathsForSelectedRows) {
		if (ip.row < (NSInteger)self.entries.count) [list addObject:[FGUtil str:self.entries[ip.row][@"conversationId"]]];
	}
	return list;
}

- (void)bulk:(void (^)(NSString *cid, FGJSONBlock done))action {
	NSArray *ids = self.selectedIds;
	if (!ids.count) return;
	dispatch_group_t group = dispatch_group_create();
	__block NSInteger failures = 0;
	for (NSString *cid in ids) {
		dispatch_group_enter(group);
		action(cid, ^(id j, NSInteger s, NSError *e) {
			if (e) failures++;
			dispatch_group_leave(group);
		});
	}
	dispatch_group_notify(group, dispatch_get_main_queue(), ^{
		if (failures) [FGUtil alert:self title:[NSString stringWithFormat:L(@"%ld failed"), (long)failures] message:nil];
		if (self.selecting) [self.parentViewController performSelector:@selector(select)];
	});
}

- (void)bulkPin { [self bulk:^(NSString *cid, FGJSONBlock done) { [FGAPI pinConversation:cid pinned:YES completion:done]; }]; }
- (void)bulkUnpin { [self bulk:^(NSString *cid, FGJSONBlock done) { [FGAPI pinConversation:cid pinned:NO completion:done]; }]; }
- (void)bulkMute { [self bulk:^(NSString *cid, FGJSONBlock done) { [FGAPI muteConversation:cid muted:YES completion:done]; }]; }
- (void)bulkUnmute { [self bulk:^(NSString *cid, FGJSONBlock done) { [FGAPI muteConversation:cid muted:NO completion:done]; }]; }
- (void)bulkRead { [self bulk:^(NSString *cid, FGJSONBlock done) { [FGAPI markRead:cid messageId:nil]; done(nil, 200, nil); }]; }

- (void)bulkDelete {
	NSUInteger n = self.selectedIds.count;
	if (!n) return;
	[FGActions confirm:[NSString stringWithFormat:L(@"Delete %lu conversation(s)?"), (unsigned long)n] message:L(@"They are removed from your inbox.")
		button:L(@"Delete") from:self action:^{ [self deleteCheckingArrivals]; }];
}

// Each conversation leaves the list as soon as Grindr confirms it, the others stay put.
- (void)removeRow:(NSString *)cid {
	[self.all filterUsingPredicate:[NSPredicate predicateWithBlock:^BOOL(NSDictionary *d, id b) { return ![[FGUtil str:d[@"conversationId"]] isEqualToString:cid]; }]];
	[self.tickedAt removeObjectForKey:cid];
	NSUInteger row = [self.entries indexOfObjectPassingTest:^BOOL(NSDictionary *d, NSUInteger i, BOOL *stop) { return [[FGUtil str:d[@"conversationId"]] isEqualToString:cid]; }];
	if (row == NSNotFound) return;
	NSMutableArray *rows = [self.entries mutableCopy];
	[rows removeObjectAtIndex:row];
	self.entries = rows;
	[self.tableView deleteRowsAtIndexPaths:@[[NSIndexPath indexPathForRow:row inSection:0]] withRowAnimation:UITableViewRowAnimationFade];
	[self pickedChanged];
	if (self.onCount) self.onCount(rows.count, self.nextPage > 0);
}

- (void)deleteProgressively:(NSArray<NSString *> *)ids {
	if (!ids.count) return;
	__block NSInteger left = ids.count, failures = 0;
	for (NSString *cid in ids) {
		[FGAPI deleteConversation:cid completion:^(id j, NSInteger s, NSError *e) {
			if (e) failures++; else [self removeRow:cid];
			if (--left) return;
			if (failures) [FGUtil alert:self title:[NSString stringWithFormat:L(@"%ld failed"), (long)failures] message:nil];
			if (self.selecting) [self.parentViewController performSelector:@selector(select)];
		}];
	}
}

// Last look before deleting: a conversation that got a message since it was ticked
// is kept unless asked otherwise. The newest conversations are on the first page.
- (void)deleteCheckingArrivals {
	NSArray<NSString *> *ids = self.selectedIds;
	[FGAPI inboxPage:1 filters:nil completion:^(id json, NSInteger status, NSError *error) {
		// Not known whether something came in: nothing is deleted.
		if (error) { [FGUtil alert:self title:L(@"Could not check") message:error.localizedDescription]; return; }
		NSMutableArray *fresh = [NSMutableArray array];
		for (NSDictionary *e in FGDicts([FGUtil value:json path:@"entries"])) {
			NSDictionary *d = e[@"data"];
			if (![d isKindOfClass:[NSDictionary class]]) continue;
			NSString *cid = [FGUtil str:d[@"conversationId"]];
			NSNumber *at = self.tickedAt[cid];
			if ([ids containsObject:cid] && at && FGDbl(d[@"lastActivityTimestamp"]) > at.doubleValue) [fresh addObject:cid];
		}
		void (^remove)(NSArray *) = ^(NSArray *list) {
			if (!list.count) { if (self.selecting) [self.parentViewController performSelector:@selector(select)]; return; }
			// Only these: untick the others first, then the usual bulk action.
			for (NSIndexPath *ip in self.tableView.indexPathsForSelectedRows) {
				if (ip.row < (NSInteger)self.entries.count && ![list containsObject:[FGUtil str:self.entries[ip.row][@"conversationId"]]])
					[self.tableView deselectRowAtIndexPath:ip animated:NO];
			}
			[self deleteProgressively:self.selectedIds];
		};
		if (!fresh.count) { remove(ids); return; }
		NSMutableArray *others = [ids mutableCopy];
		[others removeObjectsInArray:fresh];
		UIAlertController *a = [UIAlertController alertControllerWithTitle:[NSString stringWithFormat:L(@"%ld conversation(s) received a message since your selection"), (long)fresh.count]
			message:nil preferredStyle:UIAlertControllerStyleAlert];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Keep them") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { remove(others); }]];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Delete anyway") style:UIAlertActionStyleDestructive handler:^(UIAlertAction *x) { remove(ids); }]];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
		[self presentViewController:a animated:YES completion:nil];
	}];
}

@end

#pragma mark - Albums shared with me (grid)

@interface FGAlbumTile : UICollectionViewCell
@property (nonatomic, strong) UIImageView *cover;
@property (nonatomic, strong) UIImageView *owner;
@property (nonatomic, strong) CAGradientLayer *shade;
@property (nonatomic, strong) UILabel *name;
@property (nonatomic, strong) UILabel *info;
@property (nonatomic, strong) UILabel *count;
@property (nonatomic, strong) UILabel *flag;
@property (nonatomic) BOOL locked;
@property (nonatomic, strong) UILabel *check;
@property (nonatomic, copy) void (^onOwner)(void);
@end

@implementation FGAlbumTile

- (UILabel *)label:(CGFloat)size weight:(UIFontWeight)weight {
	UILabel *l = [UILabel new];
	l.font = [UIFont systemFontOfSize:size weight:weight];
	l.textColor = [UIColor whiteColor];
	[self.contentView addSubview:l];
	return l;
}

- (instancetype)initWithFrame:(CGRect)frame {
	if ((self = [super initWithFrame:frame])) {
		self.contentView.backgroundColor = [FGTheme surface2];
		self.contentView.layer.cornerRadius = 8;
		self.contentView.clipsToBounds = YES;
		_cover = [UIImageView new];
		_cover.contentMode = UIViewContentModeScaleAspectFill;
		_cover.clipsToBounds = YES;
		[self.contentView addSubview:_cover];
		_shade = [CAGradientLayer layer];
		_shade.colors = @[(id)[UIColor clearColor].CGColor, (id)[[UIColor blackColor] colorWithAlphaComponent:0.8].CGColor];
		[self.contentView.layer addSublayer:_shade];
		_owner = [UIImageView new];
		_owner.contentMode = UIViewContentModeScaleAspectFill;
		_owner.clipsToBounds = YES;
		_owner.layer.cornerRadius = 10;   // was 6 (owner was 34×34); now 60×60, see layoutSubviews
		_owner.layer.borderWidth = 2;
		_owner.layer.borderColor = [UIColor whiteColor].CGColor;
		_owner.backgroundColor = [FGTheme border];
		_owner.userInteractionEnabled = YES;
		[_owner addGestureRecognizer:[[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(ownerTapped)]];
		[self.contentView addSubview:_owner];
		_name = [self label:12 weight:UIFontWeightSemibold];
		_info = [self label:10 weight:UIFontWeightRegular];
		// Photos and videos, at the top left.
		_count = [self label:10 weight:UIFontWeightBold];
		_count.textAlignment = NSTextAlignmentCenter;
		_count.layer.cornerRadius = 8;
		_count.clipsToBounds = YES;
		_count.backgroundColor = [UIColor colorWithWhite:0 alpha:0.6];
		_flag = [self label:10 weight:UIFontWeightBold];
		_flag.textAlignment = NSTextAlignmentCenter;
		_flag.layer.cornerRadius = 8;
		_flag.clipsToBounds = YES;
		_check = [self label:15 weight:UIFontWeightBold];
		_check.textAlignment = NSTextAlignmentCenter;
		_check.layer.cornerRadius = 12;
		_check.layer.borderWidth = 2;
		_check.layer.borderColor = [UIColor whiteColor].CGColor;
		_check.clipsToBounds = YES;
	}
	return self;
}

- (void)ownerTapped { if (self.onOwner) self.onOwner(); }

- (void)layoutSubviews {
	[super layoutSubviews];
	CGFloat w = self.contentView.bounds.size.width, h = self.contentView.bounds.size.height;
	self.cover.frame = self.contentView.bounds;
	[CATransaction begin];
	[CATransaction setDisableActions:YES];
	self.shade.frame = CGRectMake(0, h * 0.5, w, h * 0.5);
	[CATransaction commit];
	CGFloat os = 60;   // owner badge, +75% vs the old 34×34
	self.owner.frame = CGRectMake((w - os) / 2, (h - os) / 2, os, os);   // centred on the tile, not pinned to the top-left corner
	BOOL left = self.info.text.length > 0;
	self.info.frame = CGRectMake(6, h - 18, w - 12, 14);
	self.name.frame = CGRectMake(6, left ? h - 34 : h - 22, w - 12, 16);
	self.count.hidden = !self.count.text.length;
	self.count.frame = CGRectMake(6, 6, [self.count sizeThatFits:CGSizeMake(200, 16)].width + 12, 16);
	CGFloat fw = MIN(w - 50, [self.flag sizeThatFits:CGSizeMake(200, 16)].width + 12);
	self.flag.frame = CGRectMake(w - fw - 6, self.locked ? h - 22 : 6, fw, 16);   // NEW at the top, the lock at the bottom
	self.check.frame = CGRectMake(w - 30, 6, 24, 24);
}

@end

@interface FGSharedAlbumsViewController ()
@property (nonatomic, strong) NSArray<NSDictionary *> *albums;
@property (nonatomic, strong) NSMutableSet<NSString *> *picked;
@property (nonatomic, strong) UILabel *empty;
@property (nonatomic, strong) NSTimer *timer;
@end

@implementation FGSharedAlbumsViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.albums = @[];
	self.picked = [NSMutableSet set];
	if (@available(iOS 14.0, *)) self.collectionView.allowsSelectionDuringEditing = YES;   // else taps are ignored while selecting
	self.collectionView.backgroundColor = [FGTheme background];
	self.collectionView.alwaysBounceVertical = YES;
	[self.collectionView registerClass:[FGAlbumTile class] forCellWithReuseIdentifier:@"t"];
	// Long press on an album: the selection mode, with this one already ticked.
	[self.collectionView addGestureRecognizer:[[UILongPressGestureRecognizer alloc] initWithTarget:self action:@selector(pressed:)]];
	UICollectionViewFlowLayout *layout = (UICollectionViewFlowLayout *)self.collectionViewLayout;
	layout.minimumInteritemSpacing = 4;
	layout.minimumLineSpacing = 4;
	layout.sectionInset = UIEdgeInsetsMake(4, 4, 4, 4);
	CGFloat side = floor(([UIScreen mainScreen].bounds.size.width - 16) / 3);
	layout.itemSize = CGSizeMake(side, round(side * 1.25));
	self.collectionView.refreshControl = [UIRefreshControl new];
	[self.collectionView.refreshControl addTarget:self action:@selector(reload) forControlEvents:UIControlEventValueChanged];
	self.empty = [FGTheme label:15 weight:UIFontWeightRegular color:[FGTheme muted]];
	self.empty.textAlignment = NSTextAlignmentCenter;
	self.empty.numberOfLines = 0;
	self.collectionView.backgroundView = self.empty;
	self.empty.translatesAutoresizingMaskIntoConstraints = YES;
	NSNotificationCenter *nc = [NSNotificationCenter defaultCenter];
	[nc addObserver:self selector:@selector(wsEvent:) name:FGWSEventNotification object:nil];
	[nc addObserver:self selector:@selector(reload) name:FGAlbumsChangedNotification object:nil];
	[nc addObserver:self selector:@selector(cameBack) name:UIApplicationDidBecomeActiveNotification object:nil];
}

- (void)viewWillAppear:(BOOL)animated {
	[super viewWillAppear:animated];
	[self reload];
	[self.timer invalidate];
	__weak typeof(self) me = self;
	self.timer = [NSTimer scheduledTimerWithTimeInterval:30 repeats:YES block:^(NSTimer *t) { if (!me.view.hidden) [me reload]; }];
}

- (void)viewDidDisappear:(BOOL)animated {
	[super viewDidDisappear:animated];
	[self.timer invalidate];
	self.timer = nil;
}

- (void)cameBack { if (self.view.window) [self reload]; }

// Shared, unshared, expired or viewed: Grindr announces it.
- (void)wsEvent:(NSNotification *)note {
	if (![note.userInfo[@"type"] isEqualToString:@"chat.v1.refresh_dynamic"]) return;
	[NSObject cancelPreviousPerformRequestsWithTarget:self selector:@selector(reload) object:nil];
	[self performSelector:@selector(reload) withObject:nil afterDelay:0.5];
}

+ (double)expiry:(NSDictionary *)a { return FGDbl(a[@"expiresAt"] ?: a[@"expiresat"]); }

- (void)reload {
	if (self.isEditing) return;
	[FGAPI albumsSharedWithMe:^(id json, NSInteger s, NSError *e) {
		[self.collectionView.refreshControl endRefreshing];
		if (self.isEditing) return;
		if (e) { if (!self.albums.count) self.empty.text = e.localizedDescription; return; }
		double now = [[NSDate date] timeIntervalSince1970] * 1000;
		NSMutableArray *list = [NSMutableArray array];
		for (NSDictionary *a in FGDicts([FGUtil value:json path:@"sharedAlbums"])) {
			double end = [FGSharedAlbumsViewController expiry:a];
			if (end > 0 && end <= now) continue;   // expired
			[list addObject:a];
		}
		self.empty.text = list.count ? nil : L(@"Nobody has shared an album with you.");
		if (self.onCount) self.onCount(list.count, NO);
		if ([list isEqualToArray:self.albums]) { if (list.count) [self.collectionView reloadItemsAtIndexPaths:self.collectionView.indexPathsForVisibleItems]; return; }
		self.albums = list;
		[self.collectionView reloadData];
	}];
}

- (NSInteger)collectionView:(UICollectionView *)cv numberOfItemsInSection:(NSInteger)section { return self.albums.count; }

- (NSString *)ownerOf:(NSDictionary *)a {
	NSString *pid = [FGUtil str:a[@"ownerProfileId"]];
	return pid.length ? pid : [FGUtil str:[FGUtil value:a path:@"profile.profileId"]];
}

- (UICollectionViewCell *)collectionView:(UICollectionView *)cv cellForItemAtIndexPath:(NSIndexPath *)ip {
	FGAlbumTile *t = [cv dequeueReusableCellWithReuseIdentifier:@"t" forIndexPath:ip];
	NSDictionary *a = self.albums[ip.item];
	NSString *cover = [FGUtil str:[FGUtil value:a path:@"coverContent.location"]];
	NSString *face = [FGUtil str:[FGUtil value:a path:@"profile.profileUrl"]];
	[t.cover fg_setURL:cover.length ? cover : (face.length ? face : nil) placeholder:nil];
	[t.owner fg_setURL:face.length ? face : nil placeholder:face.length ? nil : [FGIcons noPhoto]];
	NSString *owner = [FGUtil str:[FGUtil value:a path:@"profile.name"]];
	t.name.text = owner.length ? owner : L(@"Someone");
	NSInteger photos = (NSInteger)FGInt(a[@"imageCount"]), videos = (NSInteger)FGInt(a[@"videoCount"]);
	NSMutableArray *info = [NSMutableArray array], *count = [NSMutableArray array];
	if (photos) [count addObject:[NSString stringWithFormat:@"📷 %ld", (long)photos]];
	if (videos) [count addObject:[NSString stringWithFormat:@"🎬 %ld", (long)videos]];
	double left = ([FGSharedAlbumsViewController expiry:a] - [[NSDate date] timeIntervalSince1970] * 1000) / 1000;
	if (left > 0) [info addObject:[@"⏳ " stringByAppendingString:left < 3600 ? [NSString stringWithFormat:L(@"%.0f min"), ceil(left / 60)] : left < 86400 ? [NSString stringWithFormat:L(@"%.0f h"), left / 3600] : [NSString stringWithFormat:L(@"%.0f d"), left / 86400]]];
	t.count.text = [count componentsJoinedByString:@"  "];
	t.info.text = [info componentsJoinedByString:@"  "];
	BOOL locked = a[@"albumViewable"] && !FGFlag(a[@"albumViewable"]);
	t.cover.alpha = locked ? 0.35 : 1;
	t.flag.hidden = self.isEditing || !(locked || FGFlag(a[@"hasUnseenContent"]));
	t.locked = locked;
	t.flag.text = locked ? @"🔒" : L(@"NEW");
	t.flag.backgroundColor = locked ? [UIColor colorWithWhite:0 alpha:0.5] : [FGTheme accent];
	t.flag.textColor = [FGTheme accentText];
	BOOL on = [self.picked containsObject:[FGUtil str:a[@"albumId"]]];
	t.check.hidden = !self.isEditing;
	t.check.text = on ? @"✓" : @"";
	t.check.backgroundColor = on ? [FGTheme accent] : [UIColor colorWithWhite:0 alpha:0.35];
	t.check.textColor = [FGTheme accentText];
	__weak typeof(self) me = self;
	NSString *pid = [self ownerOf:a];
	t.owner.userInteractionEnabled = !self.isEditing;
	t.onOwner = ^{ [FGActions openProfile:me.navigationController profile:pid]; };
	[t setNeedsLayout];
	return t;
}

- (void)collectionView:(UICollectionView *)cv didSelectItemAtIndexPath:(NSIndexPath *)ip {
	NSDictionary *a = self.albums[ip.item];
	NSString *albumId = [FGUtil str:a[@"albumId"]];
	if (self.isEditing) {
		[self.picked containsObject:albumId] ? [self.picked removeObject:albumId] : [self.picked addObject:albumId];
		if (self.onPicked) self.onPicked(self.picked.count);
		[UIView performWithoutAnimation:^{ [cv reloadItemsAtIndexPaths:@[ip]]; }];
		return;
	}
	NSString *owner = [FGUtil str:[FGUtil value:a path:@"profile.name"]];
	FGAlbumViewController *vc = [[FGAlbumViewController alloc] initWithAlbumId:albumId title:owner.length ? owner : [FGUtil str:a[@"name"]] mine:NO];
	vc.ownerId = [self ownerOf:a];
	vc.ownerName = owner;
	double end = FGDbl(a[@"expiresAt"] ?: a[@"shareExpiresAt"]);
	vc.ephemeral = end > 0;
	vc.expires = end;
	[self.navigationController pushViewController:vc animated:YES];
}

- (void)pressed:(UILongPressGestureRecognizer *)g {
	if (g.state != UIGestureRecognizerStateBegan) return;
	NSIndexPath *ip = [self.collectionView indexPathForItemAtPoint:[g locationInView:self.collectionView]];
	if (!ip || ip.item >= (NSInteger)self.albums.count) return;
	if (!self.isEditing) [self.parentViewController performSelector:@selector(select)];
	if (@available(iOS 10.0, *)) [[UISelectionFeedbackGenerator new] selectionChanged];
	NSString *albumId = [FGUtil str:self.albums[ip.item][@"albumId"]];
	if ([self.picked containsObject:albumId]) return;
	[self.picked addObject:albumId];
	if (self.onPicked) self.onPicked(self.picked.count);
	[UIView performWithoutAnimation:^{ [self.collectionView reloadItemsAtIndexPaths:@[ip]]; }];
}

- (void)toggleSelect {
	[self setEditing:!self.isEditing animated:YES];
	[self.picked removeAllObjects];
	[self.collectionView reloadData];
	if (!self.isEditing) { [self reload]; return; }
	UIBarButtonItem *flex = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemFlexibleSpace target:nil action:nil];
	UIBarButtonItem *trash = [[UIBarButtonItem alloc] initWithImage:[FGIcons trash] style:UIBarButtonItemStylePlain target:self action:@selector(removePicked)];
	trash.tintColor = [FGTheme danger];
	trash.accessibilityLabel = L(@"Remove");
	self.parentViewController.toolbarItems = @[flex, trash];
}

- (void)removePicked {
	NSArray *ids = self.picked.allObjects;
	if (!ids.count) return;
	[FGActions confirm:[NSString stringWithFormat:L(@"Remove %lu album(s)?"), (unsigned long)ids.count] message:L(@"You lose access to them.") button:L(@"Remove") from:self action:^{
		dispatch_group_t group = dispatch_group_create();
		__block NSInteger failures = 0;
		for (NSString *albumId in ids) {
			dispatch_group_enter(group);
			[FGAPI removeShareFromMe:albumId completion:^(id j, NSInteger s, NSError *e) {
				if (e && s != 403) failures++;   // 403: already gone
				dispatch_group_leave(group);
			}];
		}
		dispatch_group_notify(group, dispatch_get_main_queue(), ^{
			if (failures) [FGUtil alert:self title:[NSString stringWithFormat:L(@"%ld failed"), (long)failures] message:nil];
			if (self.isEditing) [self.parentViewController performSelector:@selector(select)];
		});
	}];
}

@end
