#import "FG.h"

// In every list: the picture opens the profile, the text opens the conversation.

#pragma mark - Taps and views

@interface FGInterestViewController ()
@property (nonatomic, strong) UISegmentedControl *segment;
@property (nonatomic, strong) NSArray *taps;
@property (nonatomic, strong) NSArray *views;
@property (nonatomic, copy) NSString *viewsNote;
@end

@implementation FGInterestViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.tableView.backgroundColor = [FGTheme background];
	self.tableView.rowHeight = 96;
	self.tableView.separatorInset = UIEdgeInsetsMake(0, 96, 0, 0);
	self.segment = [[UISegmentedControl alloc] initWithItems:@[L(@"Taps"), L(@"Viewed me")]];
	self.segment.selectedSegmentIndex = 0;
	[self.segment addTarget:self action:@selector(switched) forControlEvents:UIControlEventValueChanged];
	self.navigationItem.titleView = self.segment;
	self.refreshControl = [UIRefreshControl new];
	[self.refreshControl addTarget:self action:@selector(reload) forControlEvents:UIControlEventValueChanged];
	// Someone viewed my profile: the "Viewed me" list again (viewed_me.v1.new_view_received).
	[[NSNotificationCenter defaultCenter] addObserver:self selector:@selector(liveEvent:) name:FGWSEventNotification object:nil];
}

- (void)liveEvent:(NSNotification *)note {
	if (![note.userInfo[@"type"] isEqualToString:@"viewed_me.v1.new_view_received"]) return;
	[NSObject cancelPreviousPerformRequestsWithTarget:self selector:@selector(reload) object:nil];
	[self performSelector:@selector(reload) withObject:nil afterDelay:1];
}

- (void)viewWillAppear:(BOOL)animated { [super viewWillAppear:animated]; [self reload]; }

- (void)viewDidAppear:(BOOL)animated {
	[super viewDidAppear:animated];
	[[FGNotifier shared] markTapsSeen];
	self.navigationController.tabBarItem.badgeValue = nil;
}

- (void)switched { [self.tableView reloadData]; }

- (void)reload {
	[FGAPI taps:^(id json, NSInteger s, NSError *e) {
		[self.refreshControl endRefreshing];
		if (e) return;
		self.taps = FGDicts([FGUtil value:json path:@"profiles"]);
		if (self.view.window) [[FGNotifier shared] markTapsSeen];
		[self.tableView reloadData];
	}];
	[FGAPI views:^(id json, NSInteger s, NSError *e) {
		if (e) return;
		self.views = FGDicts([FGUtil value:json path:@"profiles"]);
		NSUInteger previews = FGDicts([FGUtil value:json path:@"previews"]).count;
		self.viewsNote = previews && !self.views.count
			? [NSString stringWithFormat:L(@"%lu people viewed you. Grindr only shows who with a subscription."), (unsigned long)previews] : nil;
		[self.tableView reloadData];
	}];
}

- (NSArray *)list { return self.segment.selectedSegmentIndex == 0 ? self.taps : self.views; }

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return self.list.count; }

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section {
	if (self.segment.selectedSegmentIndex == 1) return self.viewsNote ?: (self.views.count ? nil : L(@"No views yet."));
	return self.taps.count ? nil : L(@"No taps yet.");
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
	FGRowCell *cell = [FGRowCell dequeue:tableView];
	NSDictionary *p = self.list[indexPath.row];
	NSString *hash = [FGUtil str:p[@"profileImageMediaHash"]];
	[cell.picture fg_setURL:hash.length ? [FGUtil thumbURL:hash] : nil placeholder:hash.length ? nil : [FGIcons noPhoto]];
	NSString *pid = [FGUtil str:p[@"profileId"]];
	__weak typeof(self) me = self;
	cell.onPicture = ^{ [FGActions openProfile:me.navigationController profile:pid]; };
	[cell showOnline:[FGUtil isOnline:p[@"onlineUntil"]] visiting:p[@"isVisiting"] ? FGFlag(p[@"isVisiting"]) : [FGPeople visiting:pid]];
	cell.favorite = p[@"isFavorite"] ? FGFlag(p[@"isFavorite"]) : [FGPeople favorite:pid];
	NSNumber *rn = [FGPeople rightNowIn:p];
	cell.rightNow = rn ? rn.boolValue : [FGPeople rightNow:pid];
	NSString *name = [FGUtil str:p[@"displayName"]];
	if (!name.length) name = L(@"Someone");
	NSMutableArray *what = [NSMutableArray array], *meta = [NSMutableArray array];
	if (self.segment.selectedSegmentIndex == 0) {
		// Tap types: 0 friendly, 1 hot, 2 looking (3 = none).
		NSArray *emoji = @[@"👋", @"🔥", @"😈"], *kinds = @[L(@"Friendly"), L(@"Hot"), L(@"Looking")];
		NSInteger t = p[@"tapType"] ? (NSInteger)FGInt(p[@"tapType"]) : -1;
		BOOL known = t >= 0 && t < (NSInteger)kinds.count;
		cell.title.text = known ? [NSString stringWithFormat:@"%@ %@", emoji[t], name] : name;
		[what addObject:known ? kinds[t] : L(@"Tap")];
		if (FGFlag(p[@"isMutual"])) [what addObject:L(@"mutual")];
		[meta addObject:[FGUtil agoText:p[@"timestamp"]]];
	} else {
		cell.title.text = name;
		// viewedCount is {totalCount, maxDisplayCount}.
		id count = p[@"viewedCount"];
		long long n = [count isKindOfClass:[NSDictionary class]] ? FGInt(count[@"totalCount"]) : FGInt(count);
		[what addObject:n > 1 ? [NSString stringWithFormat:L(@"Viewed you %lld times"), n] : L(@"Viewed you")];
		[meta addObject:[FGUtil agoText:p[@"lastViewed"]]];
	}
	NSString *dist = [FGUtil distanceText:p[@"distance"]];
	if (dist.length) [meta addObject:dist];
	cell.detail.text = [NSString stringWithFormat:@"%@\n%@", [what componentsJoinedByString:@" · "], [meta componentsJoinedByString:@" · "]];
	NSInteger unread = (NSInteger)FGInt(p[@"unreadMessageCount"]);
	if (unread) cell.badge.text = [NSString stringWithFormat:@"%ld", (long)unread];
	return cell;
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)indexPath {
	[tableView deselectRowAtIndexPath:indexPath animated:YES];
	NSDictionary *p = self.list[indexPath.row];
	[FGActions openChat:self.navigationController profile:[FGUtil str:p[@"profileId"]] name:[FGUtil str:p[@"displayName"]]];
}

@end

#pragma mark - Right Now

@interface FGRightNowViewController ()
@property (nonatomic, strong) NSArray<NSDictionary *> *posts;
@property (nonatomic, copy) NSString *note;
@property (nonatomic, strong) FGChipBar *bar;
@property (nonatomic, copy) NSString *shownFilters;
@property (nonatomic, strong, nullable) NSDictionary *mine;   // my own post
@property (nonatomic, strong) UIButton *activeButton;         // Activate / Stop / Resume
@property (nonatomic, strong) UILabel *activeInfo;            // posts left, or the time left
@property (nonatomic, strong, nullable) NSTimer *tick;
@property (nonatomic, copy, nullable) NSString *freeLeft;     // from Grindr: a number, or ∞
@end

@implementation FGRightNowViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.tableView.backgroundColor = [FGTheme background];
	self.tableView.separatorInset = UIEdgeInsetsMake(0, 96, 0, 0);
	self.refreshControl = [UIRefreshControl new];
	[self.refreshControl addTarget:self action:@selector(reload) forControlEvents:UIControlEventValueChanged];
	self.navigationItem.titleView = [[UIImageView alloc] initWithImage:[FGIcons jet:[FGIcons rightNowColor]]];
	self.navigationItem.rightBarButtonItem = [[UIBarButtonItem alloc] initWithTitle:L(@"My post") style:UIBarButtonItemStylePlain target:self action:@selector(compose)];
	// Top left: the button, and beside it how many free posts Grindr leaves,
	// or the time left in the session that is running.
	self.activeButton = [UIButton buttonWithType:UIButtonTypeSystem];
	self.activeButton.titleLabel.font = [UIFont systemFontOfSize:16 weight:UIFontWeightSemibold];
	[self.activeButton setTitle:L(@"Activate") forState:UIControlStateNormal];
	[self.activeButton addTarget:self action:@selector(activate) forControlEvents:UIControlEventTouchUpInside];
	self.activeInfo = [FGTheme label:13 weight:UIFontWeightMedium color:[FGTheme muted]];
	self.activeInfo.font = [UIFont monospacedDigitSystemFontOfSize:13 weight:UIFontWeightMedium];
	UIStackView *left = [[UIStackView alloc] initWithArrangedSubviews:@[self.activeButton, self.activeInfo]];
	left.spacing = 6;
	left.alignment = UIStackViewAlignmentCenter;
	left.frame = CGRectMake(0, 0, 150, 36);
	self.navigationItem.leftBarButtonItem = [[UIBarButtonItem alloc] initWithCustomView:left];
	self.bar = [[FGChipBar alloc] initWithFrame:CGRectMake(0, 0, self.view.bounds.size.width, 48)];
	__weak typeof(self) me = self;
	self.bar.onTap = ^(NSInteger i) { [me chipTapped:i]; };
	self.tableView.tableHeaderView = self.bar;
}

- (void)viewWillAppear:(BOOL)animated { [super viewWillAppear:animated]; [self refreshChips]; [self reload]; [self loadMine]; }

- (void)viewDidDisappear:(BOOL)animated {
	[super viewDidDisappear:animated];
	[self.tick invalidate];
	self.tick = nil;
}

#pragma mark My own Right Now

// The session and the free posts left, both from Grindr's server.
- (void)loadMine {
	[FGAPI activeRightNowPost:^(id json, NSInteger s, NSError *e) {
		if (e) return;
		NSDictionary *post = [FGUtil value:json path:@"post"];
		self.mine = [post isKindOfClass:[NSDictionary class]] ? post : nil;
		NSString *status = [FGUtil str:self.mine[@"postStatus"]];
		if ([status isEqualToString:@"EXPIRED"] || (FGDbl(self.mine[@"expiration"]) > 0 && FGDbl(self.mine[@"expiration"]) <= [[NSDate date] timeIntervalSince1970] * 1000)) self.mine = nil;
		[self showMine];
	}];
	[FGAPI rightNowEntitlements:^(id json, NSInteger s, NSError *e) {
		NSString *type = [FGUtil str:[FGUtil value:json path:@"type"]];
		self.freeLeft = [type isEqualToString:@"UNLIMITED"] ? @"∞" : [type isEqualToString:@"GRANTED"] ? [NSString stringWithFormat:@"%ld", (long)MAX(0, FGInt([FGUtil value:json path:@"count"]))] : nil;
		[self showMine];
	}];
}

// No session: "Activate" and the posts left. Running: "Stop" and the time
// left. Stopped: the session keeps running on Grindr until its end, out of
// sight: "Resume" and the time left, greyed.
- (void)showMine {
	[self.tick invalidate];
	self.tick = nil;
	double end = FGDbl(self.mine[@"expiration"]);
	BOOL hidden = [[FGUtil str:self.mine[@"postStatus"]] isEqualToString:@"HIDDEN"];
	if (!self.mine) {
		[self.activeButton setTitle:L(@"Activate") forState:UIControlStateNormal];
		self.activeButton.tintColor = [FGTheme accent];
		self.activeInfo.text = self.freeLeft ? [NSString stringWithFormat:L(@"%@ left"), self.freeLeft] : @"";
		self.activeInfo.textColor = [FGTheme muted];
	} else {
		[self.activeButton setTitle:hidden ? L(@"Resume") : L(@"Stop") forState:UIControlStateNormal];
		self.activeButton.tintColor = hidden ? [FGTheme accent] : [FGIcons rightNowColor];
		self.activeInfo.textColor = hidden ? [FGTheme muted] : [FGIcons rightNowColor];
		if (end > 0) {
			__weak typeof(self) me = self;
			void (^update)(void) = ^{
				double left = (end - [[NSDate date] timeIntervalSince1970] * 1000) / 1000;
				if (left <= 0) { [me loadMine]; return; }
				me.activeInfo.text = [NSString stringWithFormat:@"%ld:%02ld", (long)left / 60, (long)left % 60];
			};
			update();
			self.tick = [NSTimer scheduledTimerWithTimeInterval:1 repeats:YES block:^(NSTimer *t) { update(); }];
		} else self.activeInfo.text = @"";
	}
	[self.activeButton sizeToFit];
	[self.activeInfo sizeToFit];
}

- (void)activate {
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Right Now") message:nil preferredStyle:UIAlertControllerStyleActionSheet];
	FGJSONBlock done = ^(id json, NSInteger s, NSError *e) {
		if (e) [FGUtil alert:self title:L(@"Failed") message:e.localizedDescription];
		else if ([[FGUtil str:[FGUtil value:json path:@"post.postStatus"]] isEqualToString:@"AWAITING_PAYMENT"])
			[FGUtil alert:self title:L(@"No free post left") message:L(@"Grindr limits free Right Now posts.")];
		[self loadMine];
		[self reload];
	};
	// A session is running: Stop hides me, Resume shows me again, at once.
	if (self.mine) {
		BOOL hidden = [[FGUtil str:self.mine[@"postStatus"]] isEqualToString:@"HIDDEN"];
		NSString *postId = [FGUtil str:self.mine[@"id"] ?: self.mine[@"postId"]];
		self.activeButton.enabled = NO;
		[FGAPI hideRightNowPost:postId hidden:!hidden completion:^(id json, NSInteger s, NSError *e) {
			self.activeButton.enabled = YES;
			done(json, s, e);
		}];
		return;
	} else {
		a.message = L(@"You appear in Right Now for an hour. Grindr limits the free posts.");
		[a addAction:[UIAlertAction actionWithTitle:L(@"Activate now") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			[FGAPI createRightNowPost:@{@"shareLocation": @"DISTANCE_ONLY", @"hosting": @NO, @"media": @[]} completion:done];
		}]];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Add a text or a photo") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { [self compose]; }]];
	}
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[FGActions present:a from:self];
}

#pragma mark Filters (sort, age, position, hosting, as in Open Grind)

- (NSDictionary *)filters { return [[NSUserDefaults standardUserDefaults] dictionaryForKey:@"fg.rn.filters"] ?: @{}; }

- (void)set:(NSDictionary *)changes {
	NSMutableDictionary *f = [[self filters] mutableCopy];
	[changes enumerateKeysAndObjectsUsingBlock:^(NSString *k, id v, BOOL *stop) { if (v == [NSNull null]) [f removeObjectForKey:k]; else f[k] = v; }];
	[[NSUserDefaults standardUserDefaults] setObject:f forKey:@"fg.rn.filters"];
	[self refreshChips];
	[self reload];
}

- (void)refreshChips {
	NSDictionary *f = [self filters];
	BOOL near = [f[@"sort"] isEqual:@"DISTANCE"];
	NSInteger lo = (NSInteger)FGInt(f[@"ageMin"]), hi = (NSInteger)FGInt(f[@"ageMax"]);
	NSUInteger positions = [f[@"positions"] count];
	id hosting = f[@"hosting"];
	self.bar.chips = @[
		@{@"title": near ? L(@"Nearest") : L(@"Newest"), @"on": @YES},
		@{@"title": lo || hi ? [NSString stringWithFormat:@"%ld–%ld", (long)(lo ?: 18), (long)(hi ?: 99)] : L(@"Age"), @"on": @(lo || hi)},
		@{@"title": positions ? [NSString stringWithFormat:@"%@ (%lu)", L(@"Position"), (unsigned long)positions] : L(@"Position"), @"on": @(positions > 0)},
		@{@"icon": [FGIcons house:hosting ? [FGTheme accent] : [FGTheme muted]], @"title": !hosting ? L(@"Hosting") : FGFlag(hosting) ? L(@"Can host") : L(@"Can't host"), @"on": @(hosting != nil)},
	];
}

- (void)chipTapped:(NSInteger)i {
	NSDictionary *f = [self filters];
	if (i == 0) {
		[self set:@{@"sort": [f[@"sort"] isEqual:@"DISTANCE"] ? @"NEWEST" : @"DISTANCE"}];
	} else if (i == 1) {
		UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Age") message:L(@"Leave empty for any") preferredStyle:UIAlertControllerStyleAlert];
		[a addTextFieldWithConfigurationHandler:^(UITextField *t) { t.keyboardType = UIKeyboardTypeNumberPad; t.placeholder = L(@"Minimum age"); t.text = [FGUtil str:f[@"ageMin"]]; }];
		[a addTextFieldWithConfigurationHandler:^(UITextField *t) { t.keyboardType = UIKeyboardTypeNumberPad; t.placeholder = L(@"Maximum age"); t.text = [FGUtil str:f[@"ageMax"]]; }];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
		[a addAction:[UIAlertAction actionWithTitle:L(@"OK") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			NSInteger lo = a.textFields[0].text.integerValue, hi = a.textFields[1].text.integerValue;
			if (lo) lo = MAX(18, MIN(99, lo));
			if (hi) hi = MAX(18, MIN(99, hi));
			if (lo && hi && lo > hi) { NSInteger t = lo; lo = hi; hi = t; }
			[self set:@{@"ageMin": lo ? @(lo) : [NSNull null], @"ageMax": hi ? @(hi) : [NSNull null]}];
		}]];
		[self presentViewController:a animated:YES completion:nil];
	} else if (i == 2) {
		FGChecklistViewController *c = [[FGChecklistViewController alloc] initWithTitle:L(@"Position") options:[FGFiltersViewController lists].firstObject[2]
			selected:f[@"positions"] ?: @[] onChange:^(NSArray *selected) {
			NSMutableDictionary *n = [[self filters] mutableCopy];
			n[@"positions"] = [selected copy];
			[[NSUserDefaults standardUserDefaults] setObject:n forKey:@"fg.rn.filters"];
		}];
		[self.navigationController pushViewController:c animated:YES];
	} else {
		id h = f[@"hosting"];
		[self set:@{@"hosting": !h ? @YES : FGFlag(h) ? @NO : [NSNull null]}];
	}
}

- (NSDictionary *)query {
	NSDictionary *f = [self filters];
	NSMutableDictionary *q = [NSMutableDictionary dictionary];
	q[@"sort"] = [f[@"sort"] isEqual:@"DISTANCE"] ? @"DISTANCE" : @"NEWEST";
	if (f[@"hosting"]) q[@"hosting"] = FGFlag(f[@"hosting"]) ? (__bridge id)kCFBooleanTrue : (__bridge id)kCFBooleanFalse;
	if (f[@"ageMin"] || f[@"ageMax"]) { q[@"ageMin"] = f[@"ageMin"] ?: @18; q[@"ageMax"] = f[@"ageMax"] ?: @99; }
	if ([f[@"positions"] count]) q[@"sexualPositions"] = f[@"positions"];
	return q;
}

- (void)compose {
	FGRightNowComposer *c = [FGRightNowComposer new];
	__weak typeof(self) weakSelf = self;
	c.onDone = ^{ [weakSelf reload]; };
	[self.navigationController pushViewController:c animated:YES];
}

- (void)reload {
	NSDictionary *query = [self query];
	NSString *key = [query description];
	self.shownFilters = key;
	[FGAPI rightNowFeed:query completion:^(id json, NSInteger s, NSError *e) {
		[self.refreshControl endRefreshing];
		if (![self.shownFilters isEqualToString:key]) return;   // answer to older filters
		NSMutableArray *posts = [NSMutableArray array];
		for (NSDictionary *item in FGDicts([FGUtil value:json path:@"items"])) {
			NSString *type = [FGUtil str:item[@"type"]];
			if ([type containsString:@"post"] && ![type containsString:@"locked"] && [item[@"data"] isKindOfClass:[NSDictionary class]]) [posts addObject:item[@"data"]];
		}
		self.posts = posts;
		self.note = e ? e.localizedDescription : (posts.count ? nil : L(@"No Right Now posts with these filters."));
		[self.tableView reloadData];
		// The posts do not say who is a favorite.
		NSMutableArray *ids = [NSMutableArray array];
		for (NSDictionary *post in posts) {
			NSString *pid = [FGUtil str:[self profileOf:post][@"profileId"]];
			if (pid.length) [ids addObject:pid];
		}
		if (ids.count) [FGAPI profiles:ids completion:^(id pj, NSInteger ps, NSError *pe) {
			[FGPeople learn:FGDicts([FGUtil value:pj path:@"profiles"])];
			[self.tableView reloadData];
		}];
	}];
}

- (NSDictionary *)profileOf:(NSDictionary *)post { return [post[@"profile"] isKindOfClass:[NSDictionary class]] ? post[@"profile"] : post; }

// The photo joined to the post, if any: {thumb, full}.
- (nullable NSDictionary *)photoOf:(NSDictionary *)post {
	NSDictionary *d = FGDicts(post[@"media"]).firstObject;
	if ([d[@"data"] isKindOfClass:[NSDictionary class]]) d = d[@"data"];
	NSString *thumb = [FGUtil str:d[@"thumbnailUrl"]], *full = [FGUtil str:d[@"fullImageUrl"]];
	if (!thumb.length && !full.length) return nil;
	return @{@"thumb": thumb.length ? thumb : full, @"full": full.length ? full : thumb, @"blur": @(FGFlag(d[@"shouldBlur"]))};
}

- (NSString *)detailOf:(NSDictionary *)post {
	NSMutableArray *lines = [NSMutableArray array], *meta = [NSMutableArray array];
	NSString *text = [FGUtil str:post[@"text"]];
	if (text.length) [lines addObject:text];
	NSString *dist = [FGUtil distanceText:post[@"distance"] ?: [self profileOf:post][@"distance"]];
	if (dist.length) [meta addObject:dist];
	if (FGFlag(post[@"hosting"])) [meta addObject:L(@"Can host")];
	NSString *ago = [FGUtil agoText:post[@"posted"]];
	if (ago.length) [meta addObject:ago];
	if (meta.count) [lines addObject:[meta componentsJoinedByString:@" · "]];
	return [lines componentsJoinedByString:@"\n"];
}

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return self.posts.count; }

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section { return self.note; }

- (CGFloat)tableView:(UITableView *)tableView heightForRowAtIndexPath:(NSIndexPath *)ip {
	NSDictionary *post = self.posts[ip.row];
	return [FGRowCell heightForDetail:[self detailOf:post] width:tableView.bounds.size.width media:[self photoOf:post] != nil];
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
	FGRowCell *cell = [FGRowCell dequeue:tableView];
	NSDictionary *post = self.posts[indexPath.row], *profile = [self profileOf:post];
	NSString *hash = [FGUtil str:profile[@"mediaHash"]];
	[cell.picture fg_setURL:hash.length ? [FGUtil thumbURL:hash] : nil placeholder:hash.length ? nil : [FGIcons noPhoto]];
	NSString *pid = [FGUtil str:profile[@"profileId"]];
	__weak typeof(self) me = self;
	cell.onPicture = ^{ [FGActions openProfile:me.navigationController profile:pid]; };
	NSMutableArray *head = [NSMutableArray array];
	NSString *name = [FGUtil str:profile[@"displayName"]];
	[head addObject:name.length ? name : L(@"Someone")];
	if (FGInt(profile[@"age"]) > 0) [head addObject:[FGUtil str:profile[@"age"]]];
	cell.title.text = [head componentsJoinedByString:@", "];
	[cell showOnline:[FGUtil isOnline:post[@"onlineUntil"]] visiting:[FGPeople visiting:pid]];
	cell.favorite = [FGPeople favorite:pid];
	cell.rightNow = YES;
	cell.detail.text = [self detailOf:post];
	NSDictionary *photo = [self photoOf:post];
	if (photo) {
		cell.media.hidden = NO;
		// Photos Grindr marks as explicit are only shown once tapped.
		[cell.media fg_setURL:FGFlag(photo[@"blur"]) ? nil : photo[@"thumb"] placeholder:FGFlag(photo[@"blur"]) ? [FGIcons hiddenPhoto] : nil];
		cell.onMedia = ^{ [me presentViewController:[[FGPhotoViewer alloc] initWithURLs:@[photo[@"full"]] index:0 allowSave:NO] animated:YES completion:nil]; };
	}
	[cell setNeedsLayout];
	return cell;
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)indexPath {
	[tableView deselectRowAtIndexPath:indexPath animated:YES];
	NSDictionary *profile = [self profileOf:self.posts[indexPath.row]];
	[FGActions openChat:self.navigationController profile:[FGUtil str:profile[@"profileId"]] name:[FGUtil str:profile[@"displayName"]]];
}

@end

#pragma mark - Blocked profiles

@interface FGBlockedViewController ()
@property (nonatomic, strong) NSMutableArray *profiles;
@property (nonatomic, strong) NSMutableDictionary *details;
@end

@implementation FGBlockedViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = L(@"Blocked");
	self.tableView.backgroundColor = [FGTheme background];
	self.tableView.rowHeight = 96;
	self.details = [NSMutableDictionary dictionary];
	[FGAPI blocks:^(id json, NSInteger s, NSError *e) {
		// {"blocking": [{profileId, blockedTime}]}, newest first.
		NSArray *list = [FGUtil value:json path:@"blocking"];
		NSArray *sorted = [FGDicts(list) sortedArrayUsingComparator:^NSComparisonResult(NSDictionary *a, NSDictionary *b) {
			return FGDbl(b[@"blockedTime"]) < FGDbl(a[@"blockedTime"]) ? NSOrderedAscending : NSOrderedDescending;
		}];
		self.profiles = [sorted mutableCopy];
		[self refreshAll];
		if (e) [FGUtil alert:self title:L(@"Could not load the list") message:e.localizedDescription];
		[self.tableView reloadData];
		NSMutableArray *ids = [NSMutableArray array];
		for (NSDictionary *b in FGDicts(sorted)) [ids addObject:[FGUtil str:b[@"profileId"]]];
		for (NSUInteger i = 0; i < ids.count; i += 30) {
			[FGAPI profiles:[ids subarrayWithRange:NSMakeRange(i, MIN((NSUInteger)30, ids.count - i))] completion:^(id pj, NSInteger ps, NSError *pe) {
				for (NSDictionary *p in FGDicts([FGUtil value:pj path:@"profiles"])) self.details[[FGUtil str:p[@"profileId"]]] = p;
				[self.tableView reloadData];
			}];
		}
	}];
}

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return self.profiles.count; }

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section {
	return self.profiles.count ? L(@"Swipe left to unblock.") : L(@"Nobody blocked.");
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
	FGRowCell *cell = [FGRowCell dequeue:tableView];
	NSDictionary *b = self.profiles[indexPath.row];
	NSString *pid = [FGUtil str:b[@"profileId"]];
	NSDictionary *p = self.details[pid];
	NSString *name = [FGUtil str:p[@"displayName"]];
	cell.title.text = name.length && ![name isEqualToString:@"4"] ? name : L(@"Blocked profile");
	NSString *hash = [FGUtil str:FGDicts(p[@"medias"]).firstObject[@"mediaHash"]];
	[cell.picture fg_setURL:hash.length ? [FGUtil thumbURL:hash] : nil placeholder:hash.length ? nil : [FGIcons noPhoto]];
	cell.detail.text = [NSString stringWithFormat:L(@"ID %@ · blocked %@ ago"), pid, [FGUtil agoText:b[@"blockedTime"]]];
	return cell;
}

- (NSString *)tableView:(UITableView *)tableView titleForDeleteConfirmationButtonForRowAtIndexPath:(NSIndexPath *)indexPath { return L(@"Unblock"); }

- (void)tableView:(UITableView *)tableView commitEditingStyle:(UITableViewCellEditingStyle)style forRowAtIndexPath:(NSIndexPath *)indexPath {
	NSDictionary *blocked = self.profiles[indexPath.row];
	NSString *pid = [FGUtil str:blocked[@"profileId"]];
	[FGAPI block:pid on:NO completion:^(id j, NSInteger s, NSError *e) {
		if (e) { [FGUtil alert:self title:L(@"Failed") message:e.localizedDescription]; return; }
		[self.profiles removeObject:blocked];
		[self refreshAll];
		[self.tableView reloadData];
	}];
}

- (void)refreshAll {
	self.navigationItem.rightBarButtonItem = self.profiles.count
		? [[UIBarButtonItem alloc] initWithTitle:L(@"Unblock all") style:UIBarButtonItemStylePlain target:self action:@selector(unblockAll)] : nil;
}

- (void)unblockAll {
	[FGActions confirm:[NSString stringWithFormat:L(@"Unblock %lu profile(s)?"), (unsigned long)self.profiles.count] message:L(@"They can see you and write to you again.") button:L(@"Unblock all") from:self action:^{
		[FGAPI unblockAll:^(id j, NSInteger s, NSError *e) {
			if (e) { [FGUtil alert:self title:L(@"Failed") message:e.localizedDescription]; return; }
			[self.profiles removeAllObjects];
			[self refreshAll];
			[self.tableView reloadData];
		}];
	}];
}

@end
