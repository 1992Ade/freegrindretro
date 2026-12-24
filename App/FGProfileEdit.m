#import "FG.h"

#pragma mark - Names and choices of the profile fields

@implementation FGProfileFields

static NSMutableDictionary<NSString *, NSArray *> *FGFetchedOptions;   // genders, pronouns, profileTags

+ (NSArray<NSArray *> *)optionsFor:(NSString *)key {
	static NSDictionary *fixed;
	static dispatch_once_t once;
	dispatch_once(&once, ^{
		NSMutableDictionary *d = [NSMutableDictionary dictionary];
		NSDictionary *same = @{@"sexualPositions": @"sexualPosition", @"tribes": @"grindrTribes", @"bodyTypes": @"bodyType", @"lookingFor": @"lookingFor",
			@"meetAt": @"meetAt", @"nsfwPics": @"nsfw", @"relationshipStatuses": @"relationshipStatus"};
		for (NSArray *l in [FGFiltersViewController lists]) {
			if (!same[l[0]]) continue;
			NSMutableArray *real = [NSMutableArray array];   // "not specified" is a filter, not an answer
			for (NSArray *o in l[2]) if ([o[0] integerValue] >= 0) [real addObject:o];
			d[same[l[0]]] = real;
		}
		d[@"tribesImInto"] = d[@"grindrTribes"];
		d[@"ethnicity"] = @[@[@1, @"Asian"], @[@2, @"Black"], @[@3, @"Latino"], @[@4, @"Middle Eastern"], @[@5, @"Mixed"], @[@6, @"Native American"], @[@9, @"South Asian"], @[@7, @"White"], @[@8, @"Other"]];
		d[@"hivStatus"] = @[@[@1, @"Negative"], @[@2, @"Negative, on PrEP"], @[@3, @"Positive"], @[@4, @"Positive, undetectable"], @[@5, @"Prefer to discuss"]];
		d[@"sexualHealth"] = @[@[@1, @"Condoms"], @[@2, @"DoxyPEP"], @[@3, @"PrEP"], @[@4, @"HIV undetectable"], @[@5, @"Prefer to discuss"], @[@6, @"Sober"], @[@7, @"Drug-free"]];
		d[@"vaccines"] = @[@[@1, @"COVID-19"], @[@2, @"Mpox"], @[@3, @"Meningitis"]];
		fixed = d;
	});
	return fixed[key] ?: FGFetchedOptions[key] ?: @[];
}

+ (NSString *)textOf:(id)value key:(NSString *)key {
	NSArray *values = [value isKindOfClass:[NSArray class]] ? value : [value isKindOfClass:[NSNumber class]] || [value isKindOfClass:[NSString class]] ? @[value] : @[];
	NSArray *options = [self optionsFor:key];
	NSMutableArray *names = [NSMutableArray array];
	for (id v in values) {
		NSString *name = nil;
		for (NSArray *o in options) if ([o[0] isEqual:v]) { name = L(o[1]); break; }
		if (!name && [v isKindOfClass:[NSString class]]) name = v;
		if (name.length) [names addObject:name];
	}
	return names.count ? [names componentsJoinedByString:@", "] : nil;
}

+ (void)prepare:(void (^)(void))done {
	if (!FGFetchedOptions) FGFetchedOptions = [NSMutableDictionary dictionary];
	dispatch_group_t g = dispatch_group_create();
	if (!FGFetchedOptions[@"genders"]) {
		dispatch_group_enter(g);
		[FGAPI genders:^(id json, NSInteger s, NSError *e) {
			NSArray *list = FGDicts([json isKindOfClass:[NSArray class]] ? json : [FGUtil value:json path:@"genders"]);
			NSArray *sorted = [list sortedArrayUsingComparator:^NSComparisonResult(NSDictionary *a, NSDictionary *b) {
				double x = [a[@"sortProfile"] isKindOfClass:[NSNumber class]] ? FGDbl(a[@"sortProfile"]) : 1e6, y = [b[@"sortProfile"] isKindOfClass:[NSNumber class]] ? FGDbl(b[@"sortProfile"]) : 1e6;
				return x < y ? NSOrderedAscending : x > y ? NSOrderedDescending : NSOrderedSame;
			}];
			NSMutableArray *o = [NSMutableArray array];
			for (NSDictionary *x in sorted) if (x[@"genderId"] && [FGUtil str:x[@"gender"]].length) [o addObject:@[x[@"genderId"], [FGUtil str:x[@"gender"]]]];
			if (o.count) FGFetchedOptions[@"genders"] = o;
			dispatch_group_leave(g);
		}];
	}
	if (!FGFetchedOptions[@"pronouns"]) {
		dispatch_group_enter(g);
		[[FGCore shared] request:@"GET" path:@"/v1/pronouns" body:nil completion:^(id json, NSInteger s, NSError *e) {
			NSMutableArray *o = [NSMutableArray array];
			for (NSDictionary *x in FGDicts(json)) if (x[@"pronounId"] && [FGUtil str:x[@"pronoun"]].length > 1) [o addObject:@[x[@"pronounId"], [FGUtil str:x[@"pronoun"]]]];
			if (o.count) FGFetchedOptions[@"pronouns"] = o;
			dispatch_group_leave(g);
		}];
	}
	if (!FGFetchedOptions[@"profileTags"]) {
		dispatch_group_enter(g);
		[[FGCore shared] request:@"GET" path:@"/v1/tags" body:nil completion:^(id json, NSInteger s, NSError *e) {
			NSArray *languages = FGDicts(json);
			NSString *mine = [[FGLanguage code] componentsSeparatedByString:@"-"].firstObject;
			NSDictionary *chosen = languages.firstObject;
			for (NSString *code in @[@"en", mine]) for (NSDictionary *l in languages) if ([[FGUtil str:l[@"language"]] hasPrefix:code]) { chosen = l; break; }
			NSMutableArray *o = [NSMutableArray array];
			NSMutableSet *seen = [NSMutableSet set];
			for (NSDictionary *c in FGDicts(chosen[@"categoryCollection"])) for (NSDictionary *t in FGDicts(c[@"tags"])) {
				NSString *key = [FGUtil str:t[@"key"]], *text = [FGUtil str:t[@"text"]];
				if (!key.length || !text.length || [seen containsObject:key]) continue;
				[seen addObject:key];
				[o addObject:@[key, text]];
			}
			[o sortUsingComparator:^NSComparisonResult(NSArray *a, NSArray *b) { return [a[1] localizedStandardCompare:b[1]]; }];
			if (o.count) FGFetchedOptions[@"profileTags"] = o;
			dispatch_group_leave(g);
		}];
	}
	dispatch_group_notify(g, dispatch_get_main_queue(), ^{ if (done) done(); });
}

+ (NSString *)month:(double)ms {
	NSDateFormatter *f = [NSDateFormatter new];
	f.locale = [NSLocale localeWithLocaleIdentifier:[FGLanguage code]];
	[f setLocalizedDateFormatFromTemplate:@"MMMyyyy"];
	return [f stringFromDate:[NSDate dateWithTimeIntervalSince1970:ms / 1000]];
}

+ (NSArray<NSArray<NSString *> *> *)linesFor:(NSDictionary *)p {
	NSMutableArray *lines = [NSMutableArray array];
	void (^add)(NSString *, NSString *, NSString *) = ^(NSString *section, NSString *name, NSString *text) { if (text.length) [lines addObject:@[section, name, text]]; };
	BOOL imperial = [[NSUserDefaults standardUserDefaults] boolForKey:@"fg.imperial"];
	double cm = FGDbl(p[@"height"]), kg = FGDbl(p[@"weight"]) / 1000;
	NSInteger inches = (NSInteger)round(cm / 2.54);
	add(@"Stats", @"Tags", [self textOf:p[@"profileTags"] key:@"profileTags"]);
	add(@"Stats", @"Height", cm <= 0 ? nil : imperial ? [NSString stringWithFormat:@"%ld'%ld\"", (long)inches / 12, (long)inches % 12] : [NSString stringWithFormat:@"%.0f cm", cm]);
	add(@"Stats", @"Weight", kg <= 0 ? nil : imperial ? [NSString stringWithFormat:@"%.0f lb", kg * 2.20462] : [NSString stringWithFormat:@"%.0f kg", kg]);
	add(@"Stats", @"Body type", [self textOf:p[@"bodyType"] key:@"bodyType"]);
	add(@"Stats", @"Position", [self textOf:p[@"sexualPosition"] key:@"sexualPosition"]);
	add(@"Stats", @"Ethnicity", [self textOf:p[@"ethnicity"] key:@"ethnicity"]);
	add(@"Stats", @"Relationship status", [self textOf:p[@"relationshipStatus"] key:@"relationshipStatus"]);
	add(@"Stats", @"Tribes", [self textOf:p[@"grindrTribes"] key:@"grindrTribes"]);
	add(@"Expectations", @"Looking for", [self textOf:p[@"lookingFor"] key:@"lookingFor"]);
	add(@"Expectations", @"Meet at", [self textOf:p[@"meetAt"] key:@"meetAt"]);
	add(@"Expectations", @"Accepts NSFW pics", [self textOf:p[@"nsfw"] key:@"nsfw"]);
	add(@"Expectations", @"Tribes I'm into", [self textOf:p[@"tribesImInto"] key:@"tribesImInto"]);
	add(@"Identity", @"Gender", [self textOf:p[@"genders"] key:@"genders"]);
	add(@"Identity", @"Pronouns", [self textOf:p[@"pronouns"] key:@"pronouns"]);
	add(@"Health", @"HIV status", [self textOf:p[@"hivStatus"] key:@"hivStatus"]);
	add(@"Health", @"Last tested", FGDbl(p[@"lastTestedDate"]) > 0 ? [self month:FGDbl(p[@"lastTestedDate"])] : nil);
	add(@"Health", @"Health practices", [self textOf:p[@"sexualHealth"] key:@"sexualHealth"]);
	add(@"Health", @"Vaccines", [self textOf:p[@"vaccines"] key:@"vaccines"]);
	for (NSArray *n in @[@[@"instagram", @"Instagram"], @[@"twitter", @"X"], @[@"facebook", @"Facebook"]])
		add(@"Social networks", n[1], [FGUtil str:[FGUtil value:p path:[NSString stringWithFormat:@"socialNetworks.%@.userId", n[0]]]]);
	NSMutableArray *trips = [NSMutableArray array];
	for (NSDictionary *t in FGDicts(p[@"travelPlans"])) if ([FGUtil str:t[@"locationName"]].length)
		[trips addObject:[NSString stringWithFormat:@"%@ (%@)", [FGUtil str:t[@"locationName"]], [self month:FGDbl(t[@"startDate"])]]];
	add(@"Travel", @"Trips", [trips componentsJoinedByString:@", "]);
	return lines;
}

@end

#pragma mark - Edit profile

@interface FGEditProfileViewController ()
@property (nonatomic, strong) NSMutableDictionary *form;       // the whole profile, as Grindr wants it back
@property (nonatomic, strong) NSDictionary *saved;
@property (nonatomic, strong) NSArray *sections;
@property (nonatomic, copy, nullable) NSString *homeName;
@property (nonatomic, copy, nullable) NSString *travel;   // OFF, ON, AUTO
@end

@implementation FGEditProfileViewController

// Home and "show that I travel" are saved at once, apart from the profile.
- (void)loadHome {
	[FGAPI home:^(id json, NSInteger s, NSError *e) {
		NSString *name = [FGUtil str:[FGUtil value:json path:@"name"]];
		self.homeName = name.length ? name : e && s != 404 ? @"" : L(@"Not set");
		[self.tableView reloadData];
	}];
	[FGAPI travelStatus:^(id json, NSInteger s, NSError *e) {
		self.travel = [FGUtil str:[FGUtil value:json path:@"setting"]];
		[self.tableView reloadData];
	}];
}

- (void)pickHome {
	FGLocationViewController *map = [FGLocationViewController new];
	map.onPick = ^(CLLocationCoordinate2D place, NSString *name) {
		[FGAPI setHomeLatitude:place.latitude longitude:place.longitude completion:^(id json, NSInteger s, NSError *e) {
			if (e) { [FGUtil alert:self title:L(@"Not saved") message:e.localizedDescription]; return; }
			[self loadHome];
		}];
	};
	[self.navigationController pushViewController:map animated:YES];
}

- (void)pickTravel {
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Show that I travel") message:L(@"A plane replaces your green dot when you are away from home. Auto: Grindr decides from your position.") preferredStyle:UIAlertControllerStyleActionSheet];
	for (NSArray *o in @[@[@"OFF", @"Off"], @[@"ON", @"On"], @[@"AUTO", @"Auto"]]) {
		[a addAction:[UIAlertAction actionWithTitle:[o[0] isEqualToString:self.travel] ? [@"✓ " stringByAppendingString:L(o[1])] : L(o[1]) style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			[FGAPI setTravelStatus:o[0] completion:^(id json, NSInteger s, NSError *e) {
				if (e) { [FGUtil alert:self title:L(@"Not saved") message:e.localizedDescription]; return; }
				self.travel = o[0];
				[self.tableView reloadData];
			}];
		}]];
	}
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[FGActions present:a from:self];
}

// title, rows: key, label, kind (text, long, number, one, many, switch, date, social, page).
+ (NSArray *)layout {
	return @[
		@[@"", @[@[@"photos", @"My photos", @"page"], @[@"displayName", @"Display name", @"text"], @[@"aboutMe", @"About me", @"long"], @[@"profileTags", @"Tags", @"many"]]],
		@[@"Stats", @[@[@"age", @"Age", @"number"], @[@"showAge", @"Show my age", @"switch"], @[@"height", @"Height (cm)", @"number"], @[@"weight", @"Weight (kg)", @"number"],
			@[@"bodyType", @"Body type", @"one"], @[@"sexualPosition", @"Position", @"one"], @[@"showPosition", @"Show my position", @"switch"],
			@[@"ethnicity", @"Ethnicity", @"one"], @[@"relationshipStatus", @"Relationship status", @"one"]]],
		@[@"Tribes", @[@[@"grindrTribes", @"My tribes", @"many"], @[@"showTribes", @"Show my tribes", @"switch"], @[@"tribesImInto", @"Tribes I'm into", @"many"]]],
		@[@"Expectations", @[@[@"lookingFor", @"Looking for", @"many"], @[@"meetAt", @"Meet at", @"many"], @[@"nsfw", @"Accepts NSFW pics", @"one"]]],
		@[@"Identity", @[@[@"genders", @"Gender", @"many"], @[@"pronouns", @"Pronouns", @"many"]]],
		@[@"Health", @[@[@"hivStatus", @"HIV status", @"one"], @[@"lastTestedDate", @"Last tested", @"date"], @[@"sexualHealth", @"Health practices", @"many"], @[@"vaccines", @"Vaccines", @"many"]]],
		@[@"Travel", @[@[@"trips", @"Trips", @"page"], @[@"home", @"Home", @"home"], @[@"travel", @"Show that I travel", @"travel"], @[@"showDistance", @"Show my distance", @"switch"]]],
		@[@"Social networks", @[@[@"instagram", @"Instagram", @"social"], @[@"twitter", @"X", @"social"], @[@"facebook", @"Facebook", @"social"]]],
	];
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = L(@"Edit profile");
	self.tableView.backgroundColor = [FGTheme background];
	self.sections = [FGEditProfileViewController layout];
	[self.navigationItem setHidesBackButton:NO];
	[FGProfileFields prepare:^{ [self.tableView reloadData]; }];
	[self loadHome];
	[FGAPI profile:[FGCore shared].profileId completion:^(id json, NSInteger s, NSError *e) {
		NSDictionary *p = FGDicts([FGUtil value:json path:@"profiles"]).firstObject;
		// Saving replaces the whole profile: only from a complete one.
		BOOL complete = YES;
		for (NSString *k in @[@"showAge", @"showPosition", @"showTribes", @"showDistance", @"approximateDistance"]) complete &= [p[k] isKindOfClass:[NSNumber class]];
		if (e || !complete || !p[@"lookingFor"] || !p[@"grindrTribes"] || [[FGUtil str:p[@"profileType"]] isEqualToString:@"PARTIAL"]) {
			[FGUtil alert:self title:L(@"Could not load your profile") message:e.localizedDescription];
			return;
		}
		self.form = [NSMutableDictionary dictionary];
		for (NSString *k in @[@"displayName", @"aboutMe", @"age", @"height", @"weight", @"bodyType", @"sexualPosition", @"ethnicity", @"relationshipStatus", @"nsfw", @"hivStatus", @"lastTestedDate"])
			self.form[k] = p[k] ?: [NSNull null];
		for (NSString *k in @[@"showAge", @"showPosition", @"showTribes", @"showDistance", @"approximateDistance"]) self.form[k] = @(FGFlag(p[k]));
		for (NSString *k in @[@"profileTags", @"genders", @"pronouns", @"grindrTribes", @"tribesImInto", @"lookingFor", @"meetAt", @"sexualHealth", @"vaccines"])
			self.form[k] = [p[k] isKindOfClass:[NSArray class]] ? p[k] : @[];
		if ([p[@"showOnMap"] isKindOfClass:[NSNumber class]]) self.form[@"showOnMap"] = p[@"showOnMap"];
		NSMutableDictionary *social = [NSMutableDictionary dictionary];
		for (NSString *n in @[@"instagram", @"twitter", @"facebook"]) {
			NSString *who = [FGUtil str:[FGUtil value:p path:[NSString stringWithFormat:@"socialNetworks.%@.userId", n]]];
			if (who.length) social[n] = @{@"userId": who};
		}
		self.form[@"socialNetworks"] = social;
		self.saved = [self.form copy];
		[self.tableView reloadData];
	}];
}

- (void)viewWillAppear:(BOOL)animated { [super viewWillAppear:animated]; [self changed]; }

- (void)changed {
	BOOL dirty = self.form && ![self.form isEqualToDictionary:self.saved];
	self.navigationItem.rightBarButtonItem = dirty ? [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemSave target:self action:@selector(save)] : nil;
	[self.tableView reloadData];
}

- (NSInteger)numberOfSectionsInTableView:(UITableView *)tableView { return self.form ? self.sections.count : 1; }
- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return self.form ? [self.sections[section][1] count] : 0; }
- (NSString *)tableView:(UITableView *)tableView titleForHeaderInSection:(NSInteger)section { return self.form ? L(self.sections[section][0]) : L(@"Loading…"); }

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section {
	return self.form && section == 0 ? L(@"Changes are saved to your Grindr profile. Grindr may review some of them.") : nil;
}

- (NSString *)textFor:(NSArray *)row {
	NSString *key = row[0], *kind = row[2];
	id v = self.form[key];
	if ([kind isEqualToString:@"page"]) return @"";
	if ([kind isEqualToString:@"home"]) return self.homeName ?: @"";
	if ([kind isEqualToString:@"travel"]) return self.travel.length ? L((@{@"OFF": @"Off", @"ON": @"On", @"AUTO": @"Auto"}[self.travel] ?: self.travel)) : @"";
	if ([kind isEqualToString:@"one"] || [kind isEqualToString:@"many"]) return [FGProfileFields textOf:v key:key] ?: @"—";
	if ([kind isEqualToString:@"social"]) { NSString *who = [FGUtil str:[FGUtil value:self.form path:[NSString stringWithFormat:@"socialNetworks.%@.userId", key]]]; return who.length ? who : @"—"; }
	if ([kind isEqualToString:@"date"]) {
		if (FGDbl(v) <= 0) return @"—";
		return [NSDateFormatter localizedStringFromDate:[NSDate dateWithTimeIntervalSince1970:FGDbl(v) / 1000] dateStyle:NSDateFormatterMediumStyle timeStyle:NSDateFormatterNoStyle];
	}
	if ([key isEqualToString:@"weight"]) return FGDbl(v) > 0 ? [NSString stringWithFormat:@"%g", round(FGDbl(v) / 100) / 10] : @"—";
	if ([kind isEqualToString:@"number"]) return FGDbl(v) > 0 ? [NSString stringWithFormat:@"%.0f", FGDbl(v)] : @"—";
	NSString *t = [FGUtil str:v];
	return t.length ? t : @"—";
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)ip {
	NSArray *row = self.sections[ip.section][1][ip.row];
	BOOL large = [row[2] isEqualToString:@"long"] || [row[2] isEqualToString:@"many"];
	UITableViewCell *cell = [[UITableViewCell alloc] initWithStyle:large ? UITableViewCellStyleSubtitle : UITableViewCellStyleValue1 reuseIdentifier:nil];
	cell.backgroundColor = [FGTheme surface];
	cell.textLabel.text = L(row[1]);
	cell.textLabel.textColor = [FGTheme text];
	cell.detailTextLabel.textColor = [FGTheme muted];
	cell.detailTextLabel.numberOfLines = large ? 0 : 1;
	if (large) cell.detailTextLabel.textAlignment = NSTextAlignmentJustified;
	if ([row[2] isEqualToString:@"switch"]) {
		UISwitch *s = [UISwitch new];
		s.on = FGFlag(self.form[row[0]]);
		s.tag = ip.section * 100 + ip.row;
		[s addTarget:self action:@selector(toggled:) forControlEvents:UIControlEventValueChanged];
		cell.accessoryView = s;
		cell.selectionStyle = UITableViewCellSelectionStyleNone;
	} else {
		cell.detailTextLabel.text = [self textFor:row];
		cell.accessoryType = UITableViewCellAccessoryDisclosureIndicator;
	}
	return cell;
}

- (CGFloat)tableView:(UITableView *)tableView heightForRowAtIndexPath:(NSIndexPath *)ip { return UITableViewAutomaticDimension; }
- (CGFloat)tableView:(UITableView *)tableView estimatedHeightForRowAtIndexPath:(NSIndexPath *)ip { return 50; }

- (void)toggled:(UISwitch *)s {
	self.form[self.sections[s.tag / 100][1][s.tag % 100][0]] = @(s.on);
	[self changed];
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)ip {
	[tableView deselectRowAtIndexPath:ip animated:YES];
	NSArray *row = self.sections[ip.section][1][ip.row];
	NSString *key = row[0], *kind = row[2], *label = L(row[1]);
	if ([kind isEqualToString:@"switch"]) return;
	if ([key isEqualToString:@"photos"]) { [self.navigationController pushViewController:[[FGMyPhotosViewController alloc] initWithCollectionViewLayout:[UICollectionViewFlowLayout new]] animated:YES]; return; }
	if ([key isEqualToString:@"trips"]) { [self.navigationController pushViewController:[[FGTripsViewController alloc] initWithStyle:UITableViewStyleGrouped] animated:YES]; return; }
	if ([kind isEqualToString:@"home"]) { [self pickHome]; return; }
	if ([kind isEqualToString:@"travel"]) { [self pickTravel]; return; }
	if ([kind isEqualToString:@"one"] || [kind isEqualToString:@"many"]) { [self choose:key label:label single:[kind isEqualToString:@"one"]]; return; }
	if ([kind isEqualToString:@"date"]) { [self pickDate:key label:label]; return; }
	if ([kind isEqualToString:@"long"]) { [self writeLong:key label:label]; return; }
	UIAlertController *a = [UIAlertController alertControllerWithTitle:label message:nil preferredStyle:UIAlertControllerStyleAlert];
	[a addTextFieldWithConfigurationHandler:^(UITextField *t) {
		NSString *now = [self textFor:row];
		t.text = [now isEqualToString:@"—"] ? @"" : now;
		t.clearButtonMode = UITextFieldViewModeWhileEditing;
		if ([kind isEqualToString:@"number"]) t.keyboardType = [key isEqualToString:@"weight"] ? UIKeyboardTypeDecimalPad : UIKeyboardTypeNumberPad;
		if ([kind isEqualToString:@"social"]) { t.autocapitalizationType = UITextAutocapitalizationTypeNone; t.autocorrectionType = UITextAutocorrectionTypeNo; }
	}];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"OK") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
		[self typed:[a.textFields.firstObject.text stringByTrimmingCharactersInSet:[NSCharacterSet whitespaceAndNewlineCharacterSet]] ?: @"" row:row];
	}]];
	[self presentViewController:a animated:YES completion:nil];
}

- (void)typed:(NSString *)text row:(NSArray *)row {
	NSString *key = row[0], *kind = row[2];
	if ([kind isEqualToString:@"social"]) {
		if ([text hasPrefix:@"@"]) text = [text substringFromIndex:1];
		NSMutableDictionary *social = [self.form[@"socialNetworks"] mutableCopy];
		social[key] = text.length ? @{@"userId": text} : nil;
		self.form[@"socialNetworks"] = social;
	} else if ([kind isEqualToString:@"number"]) {
		double n = [text stringByReplacingOccurrencesOfString:@"," withString:@"."].doubleValue;
		NSArray *range = @{@"age": @[@18, @99], @"height": @[@120, @250], @"weight": @[@30, @250]}[key];
		if (text.length && (n < [range[0] doubleValue] || n > [range[1] doubleValue])) {
			[FGUtil alert:self title:[NSString stringWithFormat:L(@"Between %.0f and %.0f"), [range[0] doubleValue], [range[1] doubleValue]] message:nil];
			return;
		}
		if ([key isEqualToString:@"age"] && !text.length) return;   // always sent
		self.form[key] = !text.length ? (id)[NSNull null] : @((NSInteger)round([key isEqualToString:@"weight"] ? n * 1000 : n));
	} else self.form[key] = text.length ? [text substringToIndex:MIN((NSUInteger)25, text.length)] : (id)[NSNull null];
	[self changed];
}

- (void)choose:(NSString *)key label:(NSString *)label single:(BOOL)single {
	NSArray *options = [FGProfileFields optionsFor:key];
	if (!options.count) { [FGProfileFields prepare:^{ if ([FGProfileFields optionsFor:key].count) [self choose:key label:label single:single]; }]; return; }
	id now = self.form[key];
	NSArray *selected = single ? ([now isKindOfClass:[NSNumber class]] ? @[now] : @[]) : now;
	FGChecklistViewController *c = [[FGChecklistViewController alloc] initWithTitle:label options:options selected:selected onChange:^(NSArray *chosen) {
		self.form[key] = single ? (chosen.firstObject ?: [NSNull null]) : [chosen copy];
	}];
	NSInteger most = single ? 1 : [@{@"genders": @3, @"pronouns": @3, @"profileTags": @10}[key] integerValue];
	c.limit = most;
	c.note = most > 1 ? [NSString stringWithFormat:L(@"%ld at most."), (long)most] : nil;
	[self.navigationController pushViewController:c animated:YES];
}

- (void)pickDate:(NSString *)key label:(NSString *)label {
	UIAlertController *a = [UIAlertController alertControllerWithTitle:label message:@"\n\n\n\n\n\n\n\n\n" preferredStyle:UIAlertControllerStyleActionSheet];
	UIDatePicker *picker = [UIDatePicker new];
	picker.datePickerMode = UIDatePickerModeDate;
	if (@available(iOS 13.4, *)) picker.preferredDatePickerStyle = UIDatePickerStyleWheels;
	picker.maximumDate = [NSDate date];
	if (FGDbl(self.form[key]) > 0) picker.date = [NSDate dateWithTimeIntervalSince1970:FGDbl(self.form[key]) / 1000];
	picker.translatesAutoresizingMaskIntoConstraints = NO;
	[a.view addSubview:picker];
	[NSLayoutConstraint activateConstraints:@[[picker.centerXAnchor constraintEqualToAnchor:a.view.centerXAnchor], [picker.topAnchor constraintEqualToAnchor:a.view.topAnchor constant:34],
		[picker.heightAnchor constraintEqualToConstant:170]]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"OK") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
		self.form[key] = @((long long)(picker.date.timeIntervalSince1970 * 1000));
		[self changed];
	}]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Clear") style:UIAlertActionStyleDestructive handler:^(UIAlertAction *x) { self.form[key] = [NSNull null]; [self changed]; }]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[FGActions present:a from:self];
}

- (void)writeLong:(NSString *)key label:(NSString *)label {
	UIViewController *page = [UIViewController new];
	page.title = label;
	page.view.backgroundColor = [FGTheme background];
	UITextView *text = [UITextView new];
	text.translatesAutoresizingMaskIntoConstraints = NO;
	text.backgroundColor = [FGTheme surface2];
	text.textColor = [FGTheme text];
	text.tintColor = [FGTheme accent];
	text.font = [UIFont systemFontOfSize:16];
	text.layer.cornerRadius = 10;
	text.keyboardAppearance = [FGTheme keyboard];
	text.text = [FGUtil str:self.form[key]];
	UILabel *left = [FGTheme label:12 weight:UIFontWeightRegular color:[FGTheme muted]];
	left.textAlignment = NSTextAlignmentRight;
	[page.view addSubview:text];
	[page.view addSubview:left];
	UILayoutGuide *safe = page.view.safeAreaLayoutGuide;
	[NSLayoutConstraint activateConstraints:@[[text.topAnchor constraintEqualToAnchor:safe.topAnchor constant:12], [text.leadingAnchor constraintEqualToAnchor:page.view.leadingAnchor constant:12],
		[text.trailingAnchor constraintEqualToAnchor:page.view.trailingAnchor constant:-12], [text.heightAnchor constraintEqualToConstant:180],
		[left.topAnchor constraintEqualToAnchor:text.bottomAnchor constant:6], [left.trailingAnchor constraintEqualToAnchor:text.trailingAnchor]]];
	void (^count)(void) = ^{
		left.text = [NSString stringWithFormat:@"%lu / 255", (unsigned long)text.text.length];
		left.textColor = text.text.length > 255 ? [FGTheme danger] : [FGTheme muted];
		NSString *t = [text.text stringByTrimmingCharactersInSet:[NSCharacterSet whitespaceAndNewlineCharacterSet]];
		if (t.length <= 255) self.form[key] = t.length ? t : (id)[NSNull null];
	};
	count();
	__weak UIViewController *shown = page;
	__block id token = [[NSNotificationCenter defaultCenter] addObserverForName:UITextViewTextDidChangeNotification object:text queue:nil usingBlock:^(NSNotification *n) {
		if (shown) count(); else [[NSNotificationCenter defaultCenter] removeObserver:token];
	}];
	[self.navigationController pushViewController:page animated:YES];
	[text becomeFirstResponder];
}

- (void)save {
	if (FGDbl(self.form[@"age"]) < 18) { [FGUtil alert:self title:L(@"Age") message:[NSString stringWithFormat:L(@"Between %.0f and %.0f"), 18.0, 99.0]]; return; }
	self.navigationItem.rightBarButtonItem.enabled = NO;
	NSDictionary *sent = [self.form copy];
	[FGAPI replaceMyProfile:sent completion:^(id json, NSInteger s, NSError *e) {
		if (e) {
			self.navigationItem.rightBarButtonItem.enabled = YES;
			[FGUtil alert:self title:L(@"Not saved") message:[NSString stringWithFormat:@"%@\n%@", e.localizedDescription, L(@"Grindr also refuses some words in the name and the text.")]];
			return;
		}
		self.saved = sent;
		[self changed];
		[FGUtil alert:self title:L(@"Saved") message:nil];
	}];
}

@end

#pragma mark - Trips

@interface FGTripsViewController ()
@property (nonatomic, strong) NSMutableArray<NSDictionary *> *trips;
@end

@interface FGTripViewController : UITableViewController
@property (nonatomic, copy) void (^onSaved)(void);
@property (nonatomic) CLLocationCoordinate2D place;
@property (nonatomic, copy) NSString *placeName;
@property (nonatomic, strong) NSDate *start;
@property (nonatomic, strong) NSDate *end;
@property (nonatomic, copy) NSString *notes;
@property (nonatomic) BOOL shown;
@end

@implementation FGTripsViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = L(@"Trips");
	self.tableView.backgroundColor = [FGTheme background];
	self.navigationItem.rightBarButtonItem = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemAdd target:self action:@selector(add)];
	[self load];
}

- (void)load {
	[FGAPI trips:^(id json, NSInteger s, NSError *e) {
		self.trips = [FGDicts([FGUtil value:json path:@"travelPlans"]) mutableCopy];
		if (e && s != 404) [FGUtil alert:self title:L(@"Could not load the list") message:e.localizedDescription];
		[self.tableView reloadData];
	}];
}

- (void)add {
	FGTripViewController *t = [[FGTripViewController alloc] initWithStyle:UITableViewStyleGrouped];
	__weak typeof(self) me = self;
	t.onSaved = ^{ [me load]; };
	[self.navigationController pushViewController:t animated:YES];
}

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return self.trips.count; }
- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section { return self.trips.count ? L(@"Swipe left to remove a trip.") : L(@"No trip. Add one with +."); }

+ (NSString *)day:(double)ms { return [NSDateFormatter localizedStringFromDate:[NSDate dateWithTimeIntervalSince1970:ms / 1000] dateStyle:NSDateFormatterMediumStyle timeStyle:NSDateFormatterNoStyle]; }

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)ip {
	UITableViewCell *cell = [[UITableViewCell alloc] initWithStyle:UITableViewCellStyleSubtitle reuseIdentifier:nil];
	NSDictionary *t = self.trips[ip.row];
	cell.backgroundColor = [FGTheme surface];
	cell.selectionStyle = UITableViewCellSelectionStyleNone;
	cell.textLabel.textColor = [FGTheme text];
	cell.detailTextLabel.textColor = [FGTheme muted];
	[cell.detailTextLabel fg_justify];
	NSString *where = [FGUtil str:t[@"locationName"]], *notes = [FGUtil str:t[@"notes"]];
	cell.textLabel.text = where.length ? where : L(@"Trip");
	cell.detailTextLabel.text = [NSString stringWithFormat:@"%@ – %@%@%@", [FGTripsViewController day:FGDbl(t[@"startDate"])], [FGTripsViewController day:FGDbl(t[@"endDate"])],
		FGFlag(t[@"showOnProfile"]) ? @"" : [@" · " stringByAppendingString:L(@"not on the profile")], notes.length ? [@"\n" stringByAppendingString:notes] : @""];
	return cell;
}

- (NSString *)tableView:(UITableView *)tableView titleForDeleteConfirmationButtonForRowAtIndexPath:(NSIndexPath *)ip { return L(@"Remove"); }

- (void)tableView:(UITableView *)tableView commitEditingStyle:(UITableViewCellEditingStyle)style forRowAtIndexPath:(NSIndexPath *)ip {
	NSDictionary *t = self.trips[ip.row];
	[FGAPI removeTrip:[FGUtil str:t[@"travelPlanId"]] completion:^(id j, NSInteger s, NSError *e) {
		if (e) { [FGUtil alert:self title:L(@"Failed") message:e.localizedDescription]; return; }
		[self.trips removeObject:t];
		[self.tableView reloadData];
	}];
}

@end

@implementation FGTripViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = L(@"New trip");
	self.tableView.backgroundColor = [FGTheme background];
	self.start = [NSDate date];
	self.end = [NSDate dateWithTimeIntervalSinceNow:3 * 86400];
	self.shown = YES;
	self.notes = @"";
	self.navigationItem.rightBarButtonItem = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemSave target:self action:@selector(save)];
}

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return 5; }

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)ip {
	UITableViewCell *cell = [[UITableViewCell alloc] initWithStyle:UITableViewCellStyleValue1 reuseIdentifier:nil];
	cell.backgroundColor = [FGTheme surface];
	cell.textLabel.textColor = [FGTheme text];
	cell.detailTextLabel.textColor = [FGTheme muted];
	cell.textLabel.text = L((@[@"Destination", @"Start", @"End", @"Notes", @"Show on my profile"][ip.row]));
	if (ip.row == 0) cell.detailTextLabel.text = self.placeName ?: @"—";
	else if (ip.row == 1) cell.detailTextLabel.text = [FGTripsViewController day:self.start.timeIntervalSince1970 * 1000];
	else if (ip.row == 2) cell.detailTextLabel.text = [FGTripsViewController day:self.end.timeIntervalSince1970 * 1000];
	else if (ip.row == 3) cell.detailTextLabel.text = self.notes.length ? self.notes : @"—";
	else {
		UISwitch *s = [UISwitch new];
		s.on = self.shown;
		[s addTarget:self action:@selector(toggled:) forControlEvents:UIControlEventValueChanged];
		cell.accessoryView = s;
	}
	return cell;
}

- (void)toggled:(UISwitch *)s { self.shown = s.on; }

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)ip {
	[tableView deselectRowAtIndexPath:ip animated:YES];
	if (ip.row == 0) {
		FGLocationViewController *map = [FGLocationViewController new];
		map.onPick = ^(CLLocationCoordinate2D place, NSString *name) { self.place = place; self.placeName = name; [self.tableView reloadData]; };
		[self.navigationController pushViewController:map animated:YES];
		map.title = L(@"Destination");
	} else if (ip.row == 1 || ip.row == 2) {
		UIAlertController *a = [UIAlertController alertControllerWithTitle:ip.row == 1 ? L(@"Start") : L(@"End") message:@"\n\n\n\n\n\n\n\n\n" preferredStyle:UIAlertControllerStyleActionSheet];
		UIDatePicker *picker = [UIDatePicker new];
		picker.datePickerMode = UIDatePickerModeDate;
		if (@available(iOS 13.4, *)) picker.preferredDatePickerStyle = UIDatePickerStyleWheels;
		picker.minimumDate = ip.row == 1 ? [NSDate date] : self.start;
		picker.date = ip.row == 1 ? self.start : self.end;
		picker.translatesAutoresizingMaskIntoConstraints = NO;
		[a.view addSubview:picker];
		[NSLayoutConstraint activateConstraints:@[[picker.centerXAnchor constraintEqualToAnchor:a.view.centerXAnchor], [picker.topAnchor constraintEqualToAnchor:a.view.topAnchor constant:34],
			[picker.heightAnchor constraintEqualToConstant:170]]];
		[a addAction:[UIAlertAction actionWithTitle:L(@"OK") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			if (ip.row == 1) { self.start = picker.date; if ([self.end compare:self.start] == NSOrderedAscending) self.end = self.start; } else self.end = picker.date;
			[self.tableView reloadData];
		}]];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
		[FGActions present:a from:self];
	} else if (ip.row == 3) {
		UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Notes") message:nil preferredStyle:UIAlertControllerStyleAlert];
		[a addTextFieldWithConfigurationHandler:^(UITextField *t) { t.text = self.notes; }];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
		[a addAction:[UIAlertAction actionWithTitle:L(@"OK") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { self.notes = a.textFields.firstObject.text ?: @""; [self.tableView reloadData]; }]];
		[self presentViewController:a animated:YES completion:nil];
	}
}

- (void)save {
	if (!self.placeName) { [FGUtil alert:self title:L(@"Choose a destination") message:nil]; return; }
	NSDictionary *trip = @{@"travelPlanId": @0, @"profileId": @([FGCore shared].profileId.longLongValue), @"geohash": [FGUtil geohashForLatitude:self.place.latitude longitude:self.place.longitude precision:12],
		@"startDate": @((long long)(self.start.timeIntervalSince1970 * 1000)), @"endDate": @((long long)(self.end.timeIntervalSince1970 * 1000)), @"showOnProfile": @(self.shown), @"notes": self.notes};
	[FGAPI addTrip:trip completion:^(id j, NSInteger s, NSError *e) {
		if (e) { [FGUtil alert:self title:L(@"Not saved") message:e.localizedDescription]; return; }
		if (self.onSaved) self.onSaved();
		[self.navigationController popViewControllerAnimated:YES];
	}];
}

@end
