#import "FG.h"

static UIColor *FGHex(uint32_t rgb) {
	return [UIColor colorWithRed:((rgb >> 16) & 0xFF) / 255.0 green:((rgb >> 8) & 0xFF) / 255.0 blue:(rgb & 0xFF) / 255.0 alpha:1];
}

@implementation FGTheme

static BOOL FGLight, FGCustom;
static NSString *FGSignature;
static UIColor *FGBg, *FGBgSurface, *FGBgSurface2, *FGBgBorder, *FGAccent, *FGReceived;

// The dark and the light palette can each be changed (background, buttons,
// received messages); "auto" goes from one to the other with iOS 13+.
+ (NSString *)mode {
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	NSString *m = [d stringForKey:@"fg.theme"];
	// The former "Custom" theme becomes the dark or light palette, by its background.
	if ([m isEqualToString:@"custom"]) {
		UIColor *bg = [self stored:@"fg.theme.background"];
		NSString *side = bg && FGLuma(bg) > 0.55 ? @"light" : @"dark";
		for (NSString *k in @[@"background", @"accent", @"received"]) {
			NSString *old = [d stringForKey:[@"fg.theme." stringByAppendingString:k]];
			if (old) [d setObject:old forKey:[NSString stringWithFormat:@"fg.theme.%@.%@", side, k]];
			[d removeObjectForKey:[@"fg.theme." stringByAppendingString:k]];
		}
		[d setObject:side forKey:@"fg.theme"];
		m = side;
	}
	return [@[@"light", @"auto"] containsObject:m] ? m : @"dark";
}

// Stored as "RRGGBBAA"; nil when not set.
+ (UIColor *)stored:(NSString *)key {
	NSString *hex = [[NSUserDefaults standardUserDefaults] stringForKey:key];
	unsigned int v = 0;
	if (hex.length == 8 && [[NSScanner scannerWithString:hex] scanHexInt:&v])
		return [UIColor colorWithRed:((v >> 24) & 0xFF) / 255.0 green:((v >> 16) & 0xFF) / 255.0 blue:((v >> 8) & 0xFF) / 255.0 alpha:(v & 0xFF) / 255.0];
	return nil;
}

// which: "dark.background", "light.accent"…; the palette's own colour when not changed.
+ (UIColor *)customColor:(NSString *)which {
	UIColor *c = [self stored:[@"fg.theme." stringByAppendingString:which]];
	if (c) return c;
	BOOL light = [which hasPrefix:@"light."];
	if ([which hasSuffix:@"received"]) return FGHex(light ? 0xd6e8fb : 0xb3d4f5);
	if ([which hasSuffix:@"accent"]) return FGHex(light ? 0xff7400 : 0xffcc01);
	return FGHex(light ? 0xf5f7fa : 0x0f131a);
}

+ (BOOL)isCustom:(NSString *)side {
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	for (NSString *k in @[@"background", @"accent", @"received"]) if ([d stringForKey:[NSString stringWithFormat:@"fg.theme.%@.%@", side, k]]) return YES;
	return NO;
}

+ (void)setCustomColor:(UIColor *)color for:(NSString *)which {
	NSString *key = [@"fg.theme." stringByAppendingString:which];
	CGFloat r = 0, g = 0, b = 0, a = 1;
	if (!color || ![color getRed:&r green:&g blue:&b alpha:&a]) { [[NSUserDefaults standardUserDefaults] removeObjectForKey:key]; return; }
	[[NSUserDefaults standardUserDefaults] setObject:[NSString stringWithFormat:@"%02X%02X%02X%02X",
		(int)lround(r * 255), (int)lround(g * 255), (int)lround(b * 255), (int)lround(a * 255)] forKey:key];
}

CGFloat FGLuma(UIColor *c) {
	CGFloat r = 0, g = 0, b = 0, a = 1;
	[c getRed:&r green:&g blue:&b alpha:&a];
	return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

// toward: 1 white, 0 black; amount 0…1.
static UIColor *FGMix(UIColor *c, CGFloat toward, CGFloat amount) {
	CGFloat r = 0, g = 0, b = 0, a = 1;
	[c getRed:&r green:&g blue:&b alpha:&a];
	return [UIColor colorWithRed:r + (toward - r) * amount green:g + (toward - g) * amount blue:b + (toward - b) * amount alpha:1];
}

// The background's transparency lets black show through: the colour is mixed
// with black, so the screens stay opaque and readable.
+ (void)workOutCustom:(NSString *)side {
	CGFloat r = 0, g = 0, b = 0, a = 1;
	[[self customColor:[side stringByAppendingString:@".background"]] getRed:&r green:&g blue:&b alpha:&a];
	FGBg = [UIColor colorWithRed:r * a green:g * a blue:b * a alpha:1];
	FGLight = FGLuma(FGBg) > 0.55;
	FGBgSurface = FGLight ? FGMix(FGBg, 1, 0.55) : FGMix(FGBg, 1, 0.05);
	FGBgSurface2 = FGLight ? FGMix(FGBg, 0, 0.06) : FGMix(FGBg, 1, 0.11);
	FGBgBorder = FGLight ? FGMix(FGBg, 0, 0.15) : FGMix(FGBg, 1, 0.18);
	FGAccent = [self customColor:[side stringByAppendingString:@".accent"]];
	FGReceived = [self customColor:[side stringByAppendingString:@".received"]];
}

+ (void)setMode:(NSString *)mode { [[NSUserDefaults standardUserDefaults] setObject:mode forKey:@"fg.theme"]; }

// iOS 12 has no dark mode setting: "auto" stays dark there.
+ (BOOL)refresh {
	NSString *mode = [self mode];
	BOOL light = [mode isEqualToString:@"light"];
	if ([mode isEqualToString:@"auto"]) {
		if (@available(iOS 13.0, *)) light = [UIScreen mainScreen].traitCollection.userInterfaceStyle == UIUserInterfaceStyleLight;
	}
	NSString *side = light ? @"light" : @"dark";
	FGCustom = [self isCustom:side];
	if (FGCustom) [self workOutCustom:side];   // text follows the chosen background
	else FGLight = light;
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	NSString *signature = [NSString stringWithFormat:@"%@ %d %@ %@ %@", side, FGLight, [d stringForKey:[NSString stringWithFormat:@"fg.theme.%@.background", side]],
		[d stringForKey:[NSString stringWithFormat:@"fg.theme.%@.accent", side]], [d stringForKey:[NSString stringWithFormat:@"fg.theme.%@.received", side]]];
	BOOL changed = FGSignature && ![signature isEqualToString:FGSignature];
	if (!FGSignature) changed = FGLight;   // first time: dark is what the screens start with
	FGSignature = signature;
	return changed;
}

+ (BOOL)light { return FGLight; }
+ (UIBarStyle)barStyle { return FGLight ? UIBarStyleDefault : UIBarStyleBlack; }
+ (UIKeyboardAppearance)keyboard { return FGLight ? UIKeyboardAppearanceLight : UIKeyboardAppearanceDark; }

// Light: a bright orange (yellow is hard to see on white).
+ (UIColor *)background { return FGCustom ? FGBg : FGHex(FGLight ? 0xf5f7fa : 0x0f131a); }

+ (BOOL)chatPattern { return ![[NSUserDefaults standardUserDefaults] boolForKey:@"fg.chat.pattern.off"]; }
+ (void)setChatPattern:(BOOL)on { [[NSUserDefaults standardUserDefaults] setBool:!on forKey:@"fg.chat.pattern.off"]; }

// The background of a conversation: the background colour, with the pattern drawn in that same
// colour, a little darker on a light background and a little lighter on a dark one, so that it
// follows any colour chosen and stays discreet behind the bubbles (the same as on Android).
+ (UIColor *)chatBackground {
	UIColor *base = [self background];
	UIImage *mask = [self chatPattern] ? [UIImage imageNamed:@"chat-pattern"] : nil;
	if (!mask) return base;
	CGFloat r = 0, g = 0, b = 0, a = 1;
	if (![base getRed:&r green:&g blue:&b alpha:&a]) { CGFloat w = 0; [base getWhite:&w alpha:&a]; r = g = b = w; }
	BOOL light = 0.2126 * r + 0.7152 * g + 0.0722 * b > 0.5;
	CGFloat to = light ? 0 : 1, amount = light ? 0.055 : 0.05;
	UIColor *ink = [UIColor colorWithRed:r + (to - r) * amount green:g + (to - g) * amount blue:b + (to - b) * amount alpha:a];
	CGRect all = CGRectMake(0, 0, mask.size.width, mask.size.height);
	// The drawings in the ink (their shape kept, their white replaced)…
	UIGraphicsBeginImageContextWithOptions(mask.size, NO, mask.scale);
	[mask drawInRect:all];
	[ink setFill];
	UIRectFillUsingBlendMode(all, kCGBlendModeSourceIn);
	UIImage *drawings = UIGraphicsGetImageFromCurrentImageContext();
	UIGraphicsEndImageContext();
	// …over the background colour.
	UIGraphicsBeginImageContextWithOptions(mask.size, YES, mask.scale);
	[base setFill];
	UIRectFill(all);
	[drawings drawInRect:all];
	UIImage *tile = UIGraphicsGetImageFromCurrentImageContext();
	UIGraphicsEndImageContext();
	return [UIColor colorWithPatternImage:tile];
}
+ (UIColor *)surface { return FGCustom ? FGBgSurface : FGHex(FGLight ? 0xffffff : 0x161d27); }
+ (UIColor *)surface2 { return FGCustom ? FGBgSurface2 : FGHex(FGLight ? 0xe8e8ee : 0x1f2835); }
+ (UIColor *)border { return FGCustom ? FGBgBorder : FGHex(FGLight ? 0xd2d2db : 0x2b3646); }
+ (UIColor *)text { return FGHex(FGLight ? 0x14161b : 0xf3f5f8); }
+ (UIColor *)muted { return FGHex(FGLight ? 0x666e7c : 0x96a2b6); }
+ (UIColor *)accent { return FGCustom ? FGAccent : FGHex(FGLight ? 0xff7400 : 0xffcc01); }
+ (UIColor *)accentText { return FGCustom ? (FGLuma(FGAccent) > 0.6 ? FGHex(0x1a1a1a) : FGHex(0xffffff)) : FGHex(FGLight ? 0xffffff : 0x1a1a1a); }
+ (UIColor *)accentFill { return [self accent]; }
+ (UIColor *)accentFillText { return [self accentText]; }
// A pale light blue in both palettes, with dark text.
+ (UIColor *)received { return FGCustom ? FGReceived : FGHex(FGLight ? 0xd6e8fb : 0xb3d4f5); }
+ (UIColor *)receivedText { return FGLuma([self received]) > 0.55 ? FGHex(0x14161b) : FGHex(0xf3f5f8); }
+ (UIColor *)online { return FGHex(FGLight ? 0x16a34a : 0x3ddc84); }
+ (UIColor *)danger { return FGHex(FGLight ? 0xdc2626 : 0xff5c5c); }

+ (void)apply {
	UINavigationBar *nav = [UINavigationBar appearance];
	nav.barStyle = [self barStyle];
	nav.translucent = NO;
	nav.barTintColor = [self surface];
	nav.tintColor = [self accent];
	nav.titleTextAttributes = @{NSForegroundColorAttributeName: [self text]};
	if (@available(iOS 11.0, *)) {
		nav.largeTitleTextAttributes = @{NSForegroundColorAttributeName: [self text]};
	}
	UITabBar *tab = [UITabBar appearance];
	tab.barStyle = [self barStyle];
	tab.translucent = NO;
	tab.barTintColor = [self surface];
	tab.tintColor = [self accent];
	if (@available(iOS 10.0, *)) tab.unselectedItemTintColor = [self muted];
	[UITableView appearance].backgroundColor = [self background];
	[UITableView appearance].separatorColor = [self border];
	[UITableViewCell appearance].backgroundColor = [self surface];
	[UISwitch appearance].onTintColor = [self accent];
	[UISegmentedControl appearance].tintColor = [self accent];
	// keyboardAppearance is set on each field: through UIAppearance it makes
	// UIKit throw on iOS 12 when a UITextView is created.
	[UIRefreshControl appearance].tintColor = [self muted];
	// Alerts and action sheets keep iOS's blue, readable in both palettes.
	[UIView appearanceWhenContainedInInstancesOfClasses:@[[UIAlertController class]]].tintColor =
		[UIColor colorWithRed:0 green:122 / 255.0 blue:1 alpha:1];
}

+ (UIButton *)primaryButton:(NSString *)title {
	UIButton *b = [UIButton buttonWithType:UIButtonTypeSystem];
	[b setTitle:title forState:UIControlStateNormal];
	b.backgroundColor = [self accentFill];
	[b setTitleColor:[self accentFillText] forState:UIControlStateNormal];
	b.titleLabel.font = [UIFont systemFontOfSize:16 weight:UIFontWeightSemibold];
	b.layer.cornerRadius = 12;
	b.translatesAutoresizingMaskIntoConstraints = NO;
	[b.heightAnchor constraintEqualToConstant:48].active = YES;
	return b;
}

+ (UIButton *)secondaryButton:(NSString *)title {
	UIButton *b = [UIButton buttonWithType:UIButtonTypeSystem];
	[b setTitle:title forState:UIControlStateNormal];
	b.backgroundColor = [self surface2];
	[b setTitleColor:[self text] forState:UIControlStateNormal];
	b.titleLabel.font = [UIFont systemFontOfSize:16 weight:UIFontWeightMedium];
	b.layer.cornerRadius = 12;
	b.layer.borderWidth = 1;
	b.layer.borderColor = [self border].CGColor;
	b.translatesAutoresizingMaskIntoConstraints = NO;
	[b.heightAnchor constraintEqualToConstant:48].active = YES;
	return b;
}

+ (UITextField *)field:(NSString *)placeholder {
	UITextField *f = [UITextField new];
	f.translatesAutoresizingMaskIntoConstraints = NO;
	f.backgroundColor = [self surface2];
	f.textColor = [self text];
	f.tintColor = [self accent];
	f.layer.cornerRadius = 12;
	f.layer.borderWidth = 1;
	f.layer.borderColor = [self border].CGColor;
	f.attributedPlaceholder = [[NSAttributedString alloc] initWithString:placeholder attributes:@{NSForegroundColorAttributeName: [self muted]}];
	f.leftView = [[UIView alloc] initWithFrame:CGRectMake(0, 0, 14, 10)];
	f.leftViewMode = UITextFieldViewModeAlways;
	f.autocorrectionType = UITextAutocorrectionTypeNo;
	f.autocapitalizationType = UITextAutocapitalizationTypeNone;
	f.keyboardAppearance = [self keyboard];
	[f.heightAnchor constraintEqualToConstant:48].active = YES;
	return f;
}

+ (UILabel *)label:(CGFloat)size weight:(UIFontWeight)weight color:(UIColor *)color {
	UILabel *l = [UILabel new];
	l.translatesAutoresizingMaskIntoConstraints = NO;
	l.font = [UIFont systemFontOfSize:size weight:weight];
	l.textColor = color;
	return l;
}

@end

NSArray<NSDictionary *> *FGDicts(id list) {
	if (![list isKindOfClass:[NSArray class]]) return @[];
	NSMutableArray *out = [NSMutableArray arrayWithCapacity:[list count]];
	for (id item in (NSArray *)list) if ([item isKindOfClass:[NSDictionary class]]) [out addObject:item];
	return out;
}

NSInteger FGAlbumCount(id count) {
	if ([count isKindOfClass:[NSDictionary class]]) return (NSInteger)(FGInt(count[@"imageCount"]) + FGInt(count[@"videoCount"]));
	return (NSInteger)FGInt(count);
}

@implementation FGUtil

+ (NSString *)geohashForLatitude:(double)lat longitude:(double)lon precision:(NSInteger)precision {
	static const char base32[] = "0123456789bcdefghjkmnpqrstuvwxyz";
	double latR[2] = {-90, 90}, lonR[2] = {-180, 180};
	NSMutableString *hash = [NSMutableString string];
	BOOL even = YES;
	int bit = 0, ch = 0;
	while ((NSInteger)hash.length < precision) {
		double *r = even ? lonR : latR;
		double v = even ? lon : lat;
		double mid = (r[0] + r[1]) / 2;
		if (v > mid) { ch |= (1 << (4 - bit)); r[0] = mid; } else { r[1] = mid; }
		even = !even;
		if (bit < 4) bit++;
		else { [hash appendFormat:@"%c", base32[ch]]; bit = 0; ch = 0; }
	}
	return hash;
}

+ (CLLocationCoordinate2D)coordinateForGeohash:(NSString *)geohash {
	static const char base32[] = "0123456789bcdefghjkmnpqrstuvwxyz";
	double latR[2] = {-90, 90}, lonR[2] = {-180, 180};
	BOOL even = YES;
	for (NSUInteger i = 0; i < geohash.length; i++) {
		const char *pos = strchr(base32, tolower([geohash characterAtIndex:i]));
		if (!pos) break;
		int idx = (int)(pos - base32);
		for (int b = 4; b >= 0; b--) {
			int bit = (idx >> b) & 1;
			double *r = even ? lonR : latR;
			double mid = (r[0] + r[1]) / 2;
			if (bit) r[0] = mid; else r[1] = mid;
			even = !even;
		}
	}
	return CLLocationCoordinate2DMake((latR[0] + latR[1]) / 2, (lonR[0] + lonR[1]) / 2);
}

+ (NSString *)coarseGeohash:(NSString *)geohash {
	if (!geohash.length) return @"";
	CLLocationCoordinate2D c = [self coordinateForGeohash:geohash];
	double lat = round(c.latitude * 1000) / 1000, lon = round(c.longitude * 1000) / 1000;
	return [self geohashForLatitude:lat longitude:lon precision:12];
}

+ (NSString *)distanceText:(NSNumber *)meters {
	if (![meters isKindOfClass:[NSNumber class]]) return @"";
	double m = meters.doubleValue;
	if ([[NSUserDefaults standardUserDefaults] boolForKey:@"fg.imperial"]) {
		if (m < 304.8) return [NSString stringWithFormat:@"%.0f ft", m / 0.3048];
		return [NSString stringWithFormat:@"%.1f mi", m / 1609.344];
	}
	if (m < 1000) return [NSString stringWithFormat:@"%.0f m", m];
	return [NSString stringWithFormat:@"%.1f km", m / 1000.0];
}

+ (NSString *)agoText:(NSNumber *)ts {
	if (![ts isKindOfClass:[NSNumber class]]) return @"";
	NSTimeInterval s = [[NSDate date] timeIntervalSince1970] - ts.doubleValue / 1000.0;
	if (s < 60) return L(@"now");
	if (s < 3600) return [NSString stringWithFormat:L(@"%.0f min"), s / 60];
	if (s < 86400) return [NSString stringWithFormat:L(@"%.0f h"), s / 3600];
	return [NSString stringWithFormat:L(@"%.0f d"), s / 86400];
}

+ (BOOL)isOnline:(NSNumber *)until {
	if (![until isKindOfClass:[NSNumber class]]) return NO;
	return until.doubleValue / 1000.0 > [[NSDate date] timeIntervalSince1970];
}

+ (NSString *)uuid { return [NSUUID UUID].UUIDString.lowercaseString; }

+ (NSString *)jsonString:(id)object {
	NSData *data = [NSJSONSerialization dataWithJSONObject:object options:0 error:nil];
	return data ? [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding] : @"null";
}

// JSON null becomes "absent": calling boolValue/integerValue on NSNull crashes.
static id FGStripNulls(id object) {
	if ([object isKindOfClass:[NSDictionary class]]) {
		NSMutableDictionary *d = [NSMutableDictionary dictionaryWithCapacity:[object count]];
		[(NSDictionary *)object enumerateKeysAndObjectsUsingBlock:^(id key, id value, BOOL *stop) {
			if (value != [NSNull null]) d[key] = FGStripNulls(value);
		}];
		return d;
	}
	if ([object isKindOfClass:[NSArray class]]) {
		NSMutableArray *a = [NSMutableArray arrayWithCapacity:[object count]];
		for (id value in (NSArray *)object) if (value != [NSNull null]) [a addObject:FGStripNulls(value)];
		return a;
	}
	return object;
}

+ (id)parseJSON:(NSString *)text {
	NSData *data = [text dataUsingEncoding:NSUTF8StringEncoding];
	if (!data) return nil;
	id json = [NSJSONSerialization JSONObjectWithData:data options:NSJSONReadingAllowFragments error:nil];
	return json ? FGStripNulls(json) : nil;
}

+ (NSString *)thumbURL:(NSString *)hash {
	return [NSString stringWithFormat:@"https://cdns.grindr.com/images/thumb/320x320/%@", hash];
}

+ (NSString *)fullURL:(NSString *)hash {
	return [NSString stringWithFormat:@"https://cdns.grindr.com/images/profile/1024x1024/%@", hash];
}

+ (void)alert:(UIViewController *)vc title:(NSString *)title message:(NSString *)message {
	UIAlertController *a = [UIAlertController alertControllerWithTitle:title message:message preferredStyle:UIAlertControllerStyleAlert];
	[a addAction:[UIAlertAction actionWithTitle:L(@"OK") style:UIAlertActionStyleCancel handler:nil]];
	[vc presentViewController:a animated:YES completion:nil];
}

+ (id)value:(id)object path:(NSString *)keyPath {
	if (!keyPath.length) return object;
	id cur = object;
	for (NSString *key in [keyPath componentsSeparatedByString:@"."]) {
		if (![cur isKindOfClass:[NSDictionary class]]) return nil;
		cur = cur[key];
		if (cur == [NSNull null]) return nil;
	}
	return cur;
}

+ (NSString *)str:(id)value {
	if (!value || value == [NSNull null]) return @"";
	if ([value isKindOfClass:[NSString class]]) return value;
	if ([value respondsToSelector:@selector(stringValue)]) return [value stringValue];
	return [value description];
}

@end
