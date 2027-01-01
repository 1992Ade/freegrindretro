#import "FG.h"
#import <MapKit/MapKit.h>

// Location screen: a map where you drop a pin (tap or long press) and move
// there, or go back to the iPhone's GPS. Saved places are kept locally. The round
// buttons are those of TrollBox's LocSim, in the main colour.

@interface FGLocationViewController () <MKMapViewDelegate, UISearchBarDelegate>
@property (nonatomic, strong) MKMapView *map;
@property (nonatomic, strong) MKPointAnnotation *pin;
@property (nonatomic, strong) UISearchBar *search;
@property (nonatomic, strong) UILabel *status;
@property (nonatomic, strong) UIButton *play;            // on / off
@property (nonatomic, strong) UIButton *removeButton;
@property (nonatomic, copy) NSString *pinName;
@property (nonatomic, strong) NSArray<UIButton *> *pinButtons;   // save, remove, centre: only with a pin
@end

#pragma mark - Opening a place

static UIColor *FGRealPlace(void) { return [UIColor colorWithRed:0.04 green:0.52 blue:1 alpha:1]; }

@interface FGMaps ()
+ (void)open:(CLLocationCoordinate2D)p with:(NSString *)app name:(NSString *)name from:(UIViewController *)vc;
@end

@interface FGPlaceViewController : UIViewController
@property (nonatomic) CLLocationCoordinate2D place;
@property (nonatomic, copy) NSString *name;
@end

@implementation FGMaps

// key, name, URL scheme (nil: always there). Links from each app's own documentation.
// In this order in Me: ask each time, the app's own map, then the maps apps, the website last as a backup.
+ (NSArray<NSArray *> *)apps {
	return @[@[@"ask", @"Ask each time", [NSNull null]], @[@"app", @"In the app", [NSNull null]],
		@[@"google", @"Google Maps", @"comgooglemaps"], @[@"apple", @"Apple Maps", @"maps"], @[@"waze", @"Waze", @"waze"],
		@[@"citymapper", @"Citymapper", @"citymapper"], @[@"here", @"HERE WeGo", @"here-location"], @[@"organic", @"Organic Maps", @"om"],
		@[@"mapsme", @"MAPS.ME", @"mapsme"], @[@"osmand", @"OsmAnd", @"osmandmaps"], @[@"magicearth", @"Magic Earth", @"magicearth"],
		@[@"yandex", @"Yandex Maps", @"yandexmaps"], @[@"2gis", @"2GIS", @"dgis"], @[@"sygic", @"Sygic", @"com.sygic.aura"],
		@[@"web", @"Google Maps (website)", [NSNull null]]];
}

+ (BOOL)installed:(NSArray *)app {
	if (![app[2] isKindOfClass:[NSString class]]) return YES;
	return [[UIApplication sharedApplication] canOpenURL:[NSURL URLWithString:[app[2] stringByAppendingString:@"://"]]];
}

+ (NSArray<NSArray<NSString *> *> *)choices {
	NSMutableArray *list = [NSMutableArray array];
	for (NSArray *a in [self apps]) if ([self installed:a]) [list addObject:@[a[0], a[1]]];
	return list;
}

// The app chosen in Me, if still installed; else Google Maps, else the app's own map.
+ (NSString *)choice {
	NSString *saved = [[NSUserDefaults standardUserDefaults] stringForKey:@"fg.maps"];
	NSArray *google = nil;
	for (NSArray *a in [self apps]) {
		if ([a[0] isEqualToString:saved] && [self installed:a]) return saved;
		if ([a[0] isEqualToString:@"google"]) google = a;
	}
	return [self installed:google] ? @"google" : @"app";
}

+ (void)choose:(NSString *)key { [[NSUserDefaults standardUserDefaults] setObject:key forKey:@"fg.maps"]; }

+ (NSString *)choiceName {
	for (NSArray *a in [self apps]) if ([a[0] isEqualToString:[self choice]]) return L(a[1]);
	return @"";
}

// Every link puts a pin on the exact point, not only the map around it.
+ (NSString *)link:(NSString *)app at:(CLLocationCoordinate2D)p name:(NSString *)name {
	NSString *lat = [NSString stringWithFormat:@"%.6f", p.latitude], *lon = [NSString stringWithFormat:@"%.6f", p.longitude];
	NSString *both = [NSString stringWithFormat:@"%@,%@", lat, lon];
	NSString *label = [(name.length ? name : L(@"Location")) stringByAddingPercentEncodingWithAllowedCharacters:[NSCharacterSet URLQueryAllowedCharacterSet]] ?: @"";
	NSDictionary *links = @{
		@"google": [NSString stringWithFormat:@"comgooglemaps://?q=%@&center=%@&zoom=16", both, both],
		@"apple": [NSString stringWithFormat:@"maps://?ll=%@&q=%@", both, label],
		@"waze": [NSString stringWithFormat:@"waze://?ll=%@&navigate=no", both],
		@"citymapper": [NSString stringWithFormat:@"citymapper://directions?endcoord=%@&endname=%@", both, label],
		@"here": [NSString stringWithFormat:@"here-location://%@,%@", both, label],
		@"organic": [NSString stringWithFormat:@"om://map?ll=%@&n=%@", both, label],
		@"mapsme": [NSString stringWithFormat:@"mapsme://map?ll=%@&n=%@", both, label],
		@"osmand": [NSString stringWithFormat:@"osmandmaps://?lat=%@&lon=%@&z=16&title=%@", lat, lon, label],
		@"magicearth": [NSString stringWithFormat:@"magicearth://?show_on_map&lat=%@&lon=%@&name=%@", lat, lon, label],
		@"yandex": [NSString stringWithFormat:@"yandexmaps://maps.yandex.ru/?pt=%@,%@&z=16", lon, lat],
		@"2gis": [NSString stringWithFormat:@"dgis://2gis.ru/geo/%@,%@", lon, lat],
		@"sygic": [NSString stringWithFormat:@"com.sygic.aura://coordinate%%7C%@%%7C%@%%7Cshow", lon, lat],
		@"web": [@"https://www.google.com/maps/search/?api=1&query=" stringByAppendingString:both]};
	return links[app];
}

+ (void)open:(CLLocationCoordinate2D)p with:(NSString *)app name:(NSString *)name from:(UIViewController *)vc {
	if ([app isEqualToString:@"ask"]) {
		// Ask each time: the same list, in the same order, at each place opened.
		UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Open with") message:nil preferredStyle:UIAlertControllerStyleActionSheet];
		for (NSArray *c in [self choices]) {
			if ([c[0] isEqualToString:@"ask"]) continue;
			[a addAction:[UIAlertAction actionWithTitle:L(c[1]) style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { [self open:p with:c[0] name:name from:vc]; }]];
		}
		[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
		a.popoverPresentationController.sourceView = vc.view;
		a.popoverPresentationController.sourceRect = CGRectMake(CGRectGetMidX(vc.view.bounds), CGRectGetMidY(vc.view.bounds), 1, 1);
		[vc presentViewController:a animated:YES completion:nil];
		return;
	}
	NSString *link = [self link:app at:p name:name];
	__weak UIViewController *from = vc;
	void (^inApp)(void) = ^{
		UIViewController *at = from;
		if (!at) return;
		FGPlaceViewController *map = [FGPlaceViewController new];
		map.place = p;
		map.name = name;
		if (at.navigationController) [at.navigationController pushViewController:map animated:YES];
		else [at presentViewController:[[UINavigationController alloc] initWithRootViewController:map] animated:YES completion:nil];
	};
	NSURL *url = link ? [NSURL URLWithString:link] : nil;
	if (!url) { inApp(); return; }
	// The app refused the link (removed, or another format): the app's own map.
	[[UIApplication sharedApplication] openURL:url options:@{} completionHandler:^(BOOL ok) { if (!ok) dispatch_async(dispatch_get_main_queue(), inApp); }];
}

+ (void)open:(CLLocationCoordinate2D)place name:(NSString *)name from:(UIViewController *)vc {
	if (!CLLocationCoordinate2DIsValid(place)) return;
	[self open:place with:[self choice] name:name from:vc];
}

@end

@implementation FGPlaceViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = self.name.length ? self.name : L(@"Location");
	self.view.backgroundColor = [FGTheme background];
	self.navigationItem.rightBarButtonItem = [[UIBarButtonItem alloc] initWithTitle:L(@"Open in…") style:UIBarButtonItemStylePlain target:self action:@selector(openIn)];
	MKMapView *map = [[MKMapView alloc] initWithFrame:self.view.bounds];
	map.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
	map.showsUserLocation = YES;
	map.tintColor = FGRealPlace();   // the dot of my position, blue as everywhere
	[self.view addSubview:map];
	MKPointAnnotation *pin = [MKPointAnnotation new];
	pin.coordinate = self.place;
	pin.title = self.title;
	[map addAnnotation:pin];
	[map setRegion:MKCoordinateRegionMakeWithDistance(self.place, 700, 700) animated:NO];
	[map selectAnnotation:pin animated:NO];
}

- (void)openIn {
	UIAlertController *a = [UIAlertController alertControllerWithTitle:nil message:nil preferredStyle:UIAlertControllerStyleActionSheet];
	for (NSArray *c in [FGMaps choices]) {
		if ([c[0] isEqualToString:@"app"] || [c[0] isEqualToString:@"ask"]) continue;
		[a addAction:[UIAlertAction actionWithTitle:L(c[1]) style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			[FGMaps open:self.place with:c[0] name:self.name from:self];
		}]];
	}
	[a addAction:[UIAlertAction actionWithTitle:L(@"Copy the coordinates") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
		[UIPasteboard generalPasteboard].string = [NSString stringWithFormat:@"%.6f, %.6f", self.place.latitude, self.place.longitude];
	}]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	a.popoverPresentationController.barButtonItem = self.navigationItem.rightBarButtonItem;
	[self presentViewController:a animated:YES completion:nil];
}

@end

@implementation FGLocationViewController

- (instancetype)init {
	if ((self = [super init])) self.hidesBottomBarWhenPushed = YES;   // the whole screen for the map
	return self;
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = L(@"Location");
	self.view.backgroundColor = [FGTheme background];

	self.map = [MKMapView new];
	self.map.translatesAutoresizingMaskIntoConstraints = NO;
	self.map.delegate = self;
	self.map.showsUserLocation = YES;
	self.map.tintColor = FGRealPlace();   // the dot of my position, blue as everywhere
	[self.map addGestureRecognizer:[[UILongPressGestureRecognizer alloc] initWithTarget:self action:@selector(pressed:)]];
	UITapGestureRecognizer *tap = [[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(tapped:)];
	tap.numberOfTapsRequired = 1;
	for (UIGestureRecognizer *g in self.map.gestureRecognizers) {
		if ([g isKindOfClass:[UITapGestureRecognizer class]] && ((UITapGestureRecognizer *)g).numberOfTapsRequired == 2) [tap requireGestureRecognizerToFail:g];
	}
	[self.map addGestureRecognizer:tap];
	[self.view addSubview:self.map];

	self.search = [UISearchBar new];
	self.search.translatesAutoresizingMaskIntoConstraints = NO;
	self.search.barStyle = [FGTheme barStyle];
	self.search.placeholder = L(@"Search a city or place");
	self.search.keyboardAppearance = [FGTheme keyboard];
	self.search.delegate = self;
	[self.view addSubview:self.search];

	// Where I am for Grindr, in one line over the map.
	UIView *chip = [UIView new];
	chip.translatesAutoresizingMaskIntoConstraints = NO;
	chip.backgroundColor = [[FGTheme surface] colorWithAlphaComponent:0.88];
	chip.layer.cornerRadius = 13;
	chip.userInteractionEnabled = NO;
	self.status = [FGTheme label:12 weight:UIFontWeightMedium color:[FGTheme text]];
	[chip addSubview:self.status];
	[self.view addSubview:chip];

	// On the right, as in TrollBox's LocSim: saved places, save the pin, remove it, centre on it,
	// on / off, my position.
	UIStackView *column = [UIStackView new];
	column.translatesAutoresizingMaskIntoConstraints = NO;
	column.axis = UILayoutConstraintAxisVertical;
	column.alignment = UIStackViewAlignmentCenter;
	column.spacing = 12;
	NSMutableArray *pinButtons = [NSMutableArray array];
	for (NSArray *b in @[@[@"star-on", @"Saved places", @"saved"], @[@"plus", @"Save this place", @"savePin"], @[@"pin-off", @"Remove the pin", @"removePin"],
		@[@"target", @"Centre on the pin", @"centrePin"], @[self.onPick ? @"check-bold" : @"play-on", self.onPick ? @"Use this place" : @"Move here", @"onOff"], @[@"locate", @"My GPS position", @"centreMe"]]) {
		BOOL me = [b[0] isEqualToString:@"locate"];
		FGRoundButton *round = [FGRoundButton icon:b[0] color:me ? FGRealPlace() : [FGTheme accent]
			symbol:me ? [UIColor whiteColor] : [FGTheme accentText] label:L(b[1])];
		[round addTarget:self action:NSSelectorFromString(b[2]) forControlEvents:UIControlEventTouchUpInside];
		[column addArrangedSubview:round];
		if ([b[2] isEqualToString:@"onOff"]) self.play = round;
		else if ([b[2] isEqualToString:@"removePin"]) self.removeButton = round;
		else if (!me && ![b[0] isEqualToString:@"star-on"]) [pinButtons addObject:round];
	}
	self.pinButtons = pinButtons;
	[self.view addSubview:column];

	UILayoutGuide *safe = self.view.safeAreaLayoutGuide;
	[NSLayoutConstraint activateConstraints:@[
		[column.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor constant:-14],
		[column.bottomAnchor constraintEqualToAnchor:safe.bottomAnchor constant:-24],
		[self.search.topAnchor constraintEqualToAnchor:safe.topAnchor],
		[self.search.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor],
		[self.search.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor],
		[self.map.topAnchor constraintEqualToAnchor:self.search.bottomAnchor],
		[self.map.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor],
		[self.map.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor],
		[self.map.bottomAnchor constraintEqualToAnchor:self.view.bottomAnchor],
		[chip.topAnchor constraintEqualToAnchor:self.map.topAnchor constant:8], [chip.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor constant:10],
		[chip.trailingAnchor constraintLessThanOrEqualToAnchor:self.view.trailingAnchor constant:-10], [chip.heightAnchor constraintEqualToConstant:26],
		[self.status.leadingAnchor constraintEqualToAnchor:chip.leadingAnchor constant:10], [self.status.trailingAnchor constraintEqualToAnchor:chip.trailingAnchor constant:-10],
		[self.status.centerYAnchor constraintEqualToAnchor:chip.centerYAnchor],
	]];

	if (self.onPick) {
		self.title = L(@"Home");
	}
	FGLocation *loc = [FGLocation shared];
	if (loc.geohash.length) {
		CLLocationCoordinate2D c = [FGUtil coordinateForGeohash:loc.geohash];
		[self.map setRegion:MKCoordinateRegionMakeWithDistance(c, 8000, 8000) animated:NO];
		if (loc.manual) [self placePin:c name:[loc manualName]];
	}
	[self updateStatus];
}

- (void)updateStatus {
	FGLocation *loc = [FGLocation shared];
	BOOL on = !self.onPick && loc.manual;
	for (UIButton *b in self.pinButtons) b.hidden = self.pin == nil;
	self.removeButton.hidden = self.pin == nil || on;   // while on, "stop" first, as in LocSim
	self.play.hidden = self.onPick && !self.pin;
	if (self.onPick) {
		self.status.text = self.pin ? self.pinName : L(@"Tap the map or search a city: where do you live?");
		return;
	}
	// ▶ green: move to the pin. ■ red: back to my GPS position.
	self.play.backgroundColor = on ? [UIColor systemRedColor] : [UIColor systemGreenColor];
	[self.play setImage:[FGIcons named:on ? @"stop" : @"play-on" color:[UIColor whiteColor]] forState:UIControlStateNormal];
	self.play.accessibilityLabel = on ? L(@"Use my GPS") : L(@"Move here");
	self.play.alpha = on || self.pin ? 1 : 0.5;
	self.status.text = on ? [NSString stringWithFormat:L(@"Now: %@ (moved)"), [loc manualName] ?: @"pin"]
		: self.pin ? [NSString stringWithFormat:L(@"Pin: %@"), self.pinName ?: L(@"dropped pin")] : L(@"Now: your GPS position");
}

- (void)placePin:(CLLocationCoordinate2D)c name:(NSString *)name {
	if (!self.pin) {
		self.pin = [MKPointAnnotation new];
		[self.map addAnnotation:self.pin];
	}
	self.pin.coordinate = c;
	self.pinName = name.length ? name : [NSString stringWithFormat:@"%.4f, %.4f", c.latitude, c.longitude];
	self.pin.title = self.pinName;
	[self updateStatus];
}

- (void)dropAt:(CGPoint)point {
	CLLocationCoordinate2D c = [self.map convertPoint:point toCoordinateFromView:self.map];
	[self placePin:c name:nil];
	// Name the pin from the nearest address, when available.
	CLGeocoder *geo = [CLGeocoder new];
	[geo reverseGeocodeLocation:[[CLLocation alloc] initWithLatitude:c.latitude longitude:c.longitude]
		completionHandler:^(NSArray<CLPlacemark *> *marks, NSError *error) {
		CLPlacemark *m = marks.firstObject;
		NSString *name = m.locality ?: m.name;
		if (name.length && self.pin.coordinate.latitude == c.latitude) [self placePin:c name:name];
	}];
}

- (void)tapped:(UITapGestureRecognizer *)g {
	[self.search resignFirstResponder];
	[self dropAt:[g locationInView:self.map]];
}

- (void)pressed:(UILongPressGestureRecognizer *)g {
	if (g.state == UIGestureRecognizerStateBegan) [self dropAt:[g locationInView:self.map]];
}

- (MKAnnotationView *)mapView:(MKMapView *)mapView viewForAnnotation:(id<MKAnnotation>)annotation {
	if (annotation != self.pin) return nil;
	MKPinAnnotationView *v = (MKPinAnnotationView *)[mapView dequeueReusableAnnotationViewWithIdentifier:@"pin"];
	if (!v) v = [[MKPinAnnotationView alloc] initWithAnnotation:annotation reuseIdentifier:@"pin"];
	v.annotation = annotation;
	v.pinTintColor = [FGTheme accent];
	v.canShowCallout = YES;
	v.draggable = YES;
	return v;
}

- (void)mapView:(MKMapView *)mapView annotationView:(MKAnnotationView *)view didChangeDragState:(MKAnnotationViewDragState)newState fromOldState:(MKAnnotationViewDragState)oldState {
	if (newState == MKAnnotationViewDragStateEnding) [self placePin:view.annotation.coordinate name:nil];
}

// The one switch of the screen: on moves me to the pin, off gives my GPS position
// back. The map stays open, so that what it did can be seen.
- (void)onOff {
	if (self.onPick) {
		if (!self.pin) return;
		self.onPick(self.pin.coordinate, self.pinName ?: @"");
		[self.navigationController popViewControllerAnimated:YES];
		return;
	}
	FGLocation *loc = [FGLocation shared];
	if (loc.manual) {
		[loc clearManual];
		[self updateStatus];
		[loc refresh:^(NSString *geohash) { if (self.onChange) self.onChange(); }];
	} else {
		if (!self.pin) { [FGUtil alert:self title:L(@"Pick a point") message:L(@"Tap or long-press the map to drop a pin.")]; return; }
		CLLocationCoordinate2D c = self.pin.coordinate;
		[loc setManualLatitude:c.latitude longitude:c.longitude name:self.pinName ?: @"Pin"];
		[self rememberPlace:c name:self.pinName];
		[self updateStatus];
		if (self.onChange) self.onChange();
	}
	[[UINotificationFeedbackGenerator new] notificationOccurred:UINotificationFeedbackTypeSuccess];
}

#pragma mark Search

- (void)searchBarSearchButtonClicked:(UISearchBar *)searchBar {
	[searchBar resignFirstResponder];
	if (!searchBar.text.length) return;
	MKLocalSearchRequest *req = [MKLocalSearchRequest new];
	req.naturalLanguageQuery = searchBar.text;
	req.region = self.map.region;
	[[[MKLocalSearch alloc] initWithRequest:req] startWithCompletionHandler:^(MKLocalSearchResponse *res, NSError *error) {
		MKMapItem *item = res.mapItems.firstObject;
		if (item) {
			[self showPlace:item.placemark.coordinate name:item.name];
			return;
		}
		// Fall back on Grindr's own place search.
		[FGAPI placesSearch:searchBar.text completion:^(id json, NSInteger s, NSError *e) {
			NSDictionary *p = FGDicts([FGUtil value:json path:@"places"]).firstObject;
			if (![p isKindOfClass:[NSDictionary class]]) { [FGUtil alert:self title:L(@"Nothing found") message:nil]; return; }
			[self showPlace:CLLocationCoordinate2DMake(FGDbl(p[@"lat"]), FGDbl(p[@"lon"])) name:[FGUtil str:p[@"name"]]];
		}];
	}];
}

- (void)showPlace:(CLLocationCoordinate2D)c name:(NSString *)name {
	[self.map setRegion:MKCoordinateRegionMakeWithDistance(c, 6000, 6000) animated:YES];
	[self placePin:c name:name];
}

#pragma mark Saved places

- (NSArray *)places { return [[NSUserDefaults standardUserDefaults] arrayForKey:@"fg.loc.places"] ?: @[]; }

- (void)rememberPlace:(CLLocationCoordinate2D)c name:(NSString *)name {
	NSMutableArray *list = [self.places mutableCopy];
	NSDictionary *entry = @{@"name": name ?: @"Pin", @"lat": @(c.latitude), @"lon": @(c.longitude)};
	[list filterUsingPredicate:[NSPredicate predicateWithFormat:@"name != %@", entry[@"name"]]];
	[list insertObject:entry atIndex:0];
	if (list.count > 12) [list removeLastObject];
	[[NSUserDefaults standardUserDefaults] setObject:list forKey:@"fg.loc.places"];
}

- (void)savePin {
	if (!self.pin) return;
	CLLocationCoordinate2D place = self.pin.coordinate;
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Save this place") message:nil preferredStyle:UIAlertControllerStyleAlert];
	[a addTextFieldWithConfigurationHandler:^(UITextField *t) { t.placeholder = L(@"Name"); t.text = self.pinName; t.clearButtonMode = UITextFieldViewModeWhileEditing; }];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Save") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
		NSString *name = [a.textFields.firstObject.text stringByTrimmingCharactersInSet:[NSCharacterSet whitespaceAndNewlineCharacterSet]];
		[self rememberPlace:place name:name.length ? name : self.pinName];
	}]];
	[self presentViewController:a animated:YES completion:nil];
}

- (void)removePin {
	if (self.pin) [self.map removeAnnotation:self.pin];
	self.pin = nil;
	self.pinName = nil;
	[self updateStatus];
}

- (void)centrePin { if (self.pin) [self.map setCenterCoordinate:self.pin.coordinate animated:YES]; }

- (void)centreMe {
	CLLocation *here = self.map.userLocation.location;
	if (here && self.onPick) { [self showPlace:here.coordinate name:nil]; return; }   // home: here
	if (here) [self.map setCenterCoordinate:here.coordinate animated:YES];
	else [FGUtil alert:self title:L(@"Location unavailable") message:nil];
}

- (void)saved {
	NSArray *places = self.places;
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Saved places")
		message:places.count ? nil : L(@"Places you move to are saved here. + saves the pin on the map.") preferredStyle:UIAlertControllerStyleActionSheet];
	for (NSDictionary *p in FGDicts(places)) {
		[a addAction:[UIAlertAction actionWithTitle:p[@"name"] style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			[self showPlace:CLLocationCoordinate2DMake(FGDbl(p[@"lat"]), FGDbl(p[@"lon"])) name:p[@"name"]];
		}]];
	}
	if (places.count) {
		[a addAction:[UIAlertAction actionWithTitle:L(@"Clear saved places") style:UIAlertActionStyleDestructive handler:^(UIAlertAction *x) {
			[[NSUserDefaults standardUserDefaults] removeObjectForKey:@"fg.loc.places"];
		}]];
	}
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[FGActions present:a from:self];
}

@end
