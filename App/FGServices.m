#import "FG.h"
#import <AudioToolbox/AudioToolbox.h>
#import <objc/runtime.h>
#import <UserNotifications/UserNotifications.h>
#import <AVFoundation/AVFoundation.h>
#import <ImageIO/ImageIO.h>

#pragma mark - Image loader (memory + disk cache, CDN through the core)

@interface FGImageLoader ()
@property (nonatomic, strong) NSCache *memory;
@property (nonatomic, copy) NSString *diskDir;
@property (nonatomic, strong) NSMutableDictionary<NSString *, NSMutableArray *> *waiting;
@end

@implementation FGImageLoader

+ (instancetype)shared {
	static FGImageLoader *loader;
	static dispatch_once_t once;
	dispatch_once(&once, ^{ loader = [FGImageLoader new]; });
	return loader;
}

- (instancetype)init {
	if ((self = [super init])) {
		_memory = [NSCache new];
		_memory.totalCostLimit = 40 * 1024 * 1024;   // gentle on 1 GB devices
		_waiting = [NSMutableDictionary dictionary];
		_diskDir = [NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, YES).firstObject
			stringByAppendingPathComponent:@"fg-images"];
		[[NSFileManager defaultManager] createDirectoryAtPath:_diskDir withIntermediateDirectories:YES attributes:nil error:nil];
		[[NSNotificationCenter defaultCenter] addObserver:self selector:@selector(clearMemory)
			name:UIApplicationDidReceiveMemoryWarningNotification object:nil];
	}
	return self;
}

- (void)clearMemory { [self.memory removeAllObjects]; }

- (NSString *)diskPath:(NSString *)url {
	// FNV-1a over the whole address: NSString's own hash skips the middle of
	// long ones, so two photos could share a file.
	uint64_t h = 14695981039346656037ULL;
	for (const char *c = url.UTF8String; *c; c++) { h ^= (uint8_t)*c; h *= 1099511628211ULL; }
	return [self.diskDir stringByAppendingPathComponent:[NSString stringWithFormat:@"%016llx-%lu", h, (unsigned long)url.length]];
}

- (void)loadData:(NSString *)url completion:(void (^)(NSData *))completion {
	if ([url hasPrefix:@"file://"]) {   // an album kept on the iPhone
		dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{ completion([NSData dataWithContentsOfFile:[url substringFromIndex:7]]); });
		return;
	}
	NSString *path = [self diskPath:url];
	if ([[NSFileManager defaultManager] fileExistsAtPath:path]) {
		dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{ completion([NSData dataWithContentsOfFile:path]); });
		return;
	}
	@synchronized (self) {
		NSMutableArray *list = self.waiting[url];
		if (list) { [list addObject:[completion copy]]; return; }
		self.waiting[url] = [NSMutableArray arrayWithObject:[completion copy]];
	}
	BOOL video = [url containsString:@".mp4"] || [url containsString:@"video"];
	[[FGCore shared] fetchMedia:url video:video completion:^(NSData *data) {
		if (data) [data writeToFile:path atomically:YES];
		NSArray *list;
		@synchronized (self) {
			list = self.waiting[url];
			[self.waiting removeObjectForKey:url];
		}
		for (void (^block)(NSData *) in list) block(data);
	}];
}

- (void)load:(NSString *)url completion:(void (^)(UIImage *))completion {
	if (!url.length) { completion(nil); return; }
	UIImage *cached = [self.memory objectForKey:url];
	if (cached) { completion(cached); return; }
	[self loadData:url completion:^(NSData *data) {
		// Decode a downsampled bitmap off the main thread: a full-size chat
		// photo decoded as is takes tens of MB, too much for a 1 GB iPhone.
		UIImage *image = nil;
		if (data.length) {
			CGImageSourceRef src = CGImageSourceCreateWithData((__bridge CFDataRef)data, NULL);
			if (src && CGImageSourceGetCount(src) > 0) {
				NSDictionary *opts = @{
					(id)kCGImageSourceCreateThumbnailFromImageAlways: @YES,
					(id)kCGImageSourceCreateThumbnailWithTransform: @YES,
					(id)kCGImageSourceShouldCacheImmediately: @YES,
					(id)kCGImageSourceThumbnailMaxPixelSize: @1400,
				};
				CGImageRef cg = CGImageSourceCreateThumbnailAtIndex(src, 0, (__bridge CFDictionaryRef)opts);
				if (cg) {
					image = [UIImage imageWithCGImage:cg];
					CGImageRelease(cg);
				}
			}
			if (src) CFRelease(src);
		}
		if (image) {
			[self.memory setObject:image forKey:url cost:(NSUInteger)(image.size.width * image.size.height * 4)];
		}
		dispatch_async(dispatch_get_main_queue(), ^{ completion(image); });
	}];
}

@end

static char FGURLKey;

@implementation UIImageView (FGLoad)

- (void)fg_setURL:(NSString *)url placeholder:(UIImage *)placeholder {
	objc_setAssociatedObject(self, &FGURLKey, url, OBJC_ASSOCIATION_COPY_NONATOMIC);
	self.image = placeholder;
	if (!url.length) return;
	__weak UIImageView *weakSelf = self;
	[[FGImageLoader shared] load:url completion:^(UIImage *image) {
		UIImageView *view = weakSelf;
		if (!view || !image) return;
		if (![objc_getAssociatedObject(view, &FGURLKey) isEqualToString:url]) return;
		view.image = image;
	}];
}

@end

#pragma mark - Location

@interface FGLocation ()
@property (nonatomic, strong) CLLocationManager *manager;
@property (nonatomic, strong) NSMutableArray *pending;
@property (nonatomic, readwrite, nullable) NSString *geohash;
@end

@implementation FGLocation

+ (instancetype)shared {
	static FGLocation *loc;
	static dispatch_once_t once;
	dispatch_once(&once, ^{ loc = [FGLocation new]; });
	return loc;
}

- (instancetype)init {
	if ((self = [super init])) {
		_manager = [CLLocationManager new];
		_manager.delegate = self;
		_manager.desiredAccuracy = kCLLocationAccuracyHundredMeters;
		_pending = [NSMutableArray array];
		NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
		_manual = [d boolForKey:@"fg.loc.manual"];
		_geohash = _manual ? [d stringForKey:@"fg.loc.manualHash"] : [d stringForKey:@"fg.loc.hash"];
	}
	return self;
}

- (NSString *)manualName { return [[NSUserDefaults standardUserDefaults] stringForKey:@"fg.loc.manualName"]; }

- (void)setManualLatitude:(double)lat longitude:(double)lon name:(NSString *)name {
	NSString *hash = [FGUtil geohashForLatitude:lat longitude:lon precision:12];
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	[d setBool:YES forKey:@"fg.loc.manual"];
	[d setObject:hash forKey:@"fg.loc.manualHash"];
	[d setObject:name forKey:@"fg.loc.manualName"];
	self.manual = YES;
	self.geohash = hash;
	[FGAPI updateLocation:hash];
}

- (void)clearManual {
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	[d setBool:NO forKey:@"fg.loc.manual"];
	self.manual = NO;
	self.geohash = [d stringForKey:@"fg.loc.hash"];
}

- (void)refresh:(void (^)(NSString *))completion {
	if (self.manual) { if (completion) completion(self.geohash); return; }
	if (completion) [self.pending addObject:[completion copy]];
	CLAuthorizationStatus status = [CLLocationManager authorizationStatus];
	if (status == kCLAuthorizationStatusNotDetermined) {
		[self.manager requestWhenInUseAuthorization];
	} else if (status == kCLAuthorizationStatusDenied || status == kCLAuthorizationStatusRestricted) {
		[self flush];
	} else {
		[self.manager requestLocation];
	}
}

- (void)flush {
	NSArray *list = [self.pending copy];
	[self.pending removeAllObjects];
	for (void (^b)(NSString *) in list) b(self.geohash);
}

- (void)locationManager:(CLLocationManager *)manager didChangeAuthorizationStatus:(CLAuthorizationStatus)status {
	if (status == kCLAuthorizationStatusAuthorizedWhenInUse || status == kCLAuthorizationStatusAuthorizedAlways) {
		if (self.pending.count) [manager requestLocation];
	} else if (status != kCLAuthorizationStatusNotDetermined) {
		[self flush];
	}
}

- (void)locationManager:(CLLocationManager *)manager didUpdateLocations:(NSArray<CLLocation *> *)locations {
	CLLocation *l = locations.lastObject;
	if (l && !self.manual) {
		self.geohash = [FGUtil geohashForLatitude:l.coordinate.latitude longitude:l.coordinate.longitude precision:12];
		[[NSUserDefaults standardUserDefaults] setObject:self.geohash forKey:@"fg.loc.hash"];
		if ([FGCore shared].hasSession) [FGAPI updateLocation:self.geohash];
	}
	[self flush];
}

- (void)locationManager:(CLLocationManager *)manager didFailWithError:(NSError *)error {
	[self flush];
}

@end

#pragma mark - API (paths and bodies follow Open Grind's src/lib/api)

static void FGReq(NSString *method, NSString *path, id body, FGJSONBlock completion) {
	[[FGCore shared] request:method path:path body:body completion:completion ?: ^(id j, NSInteger s, NSError *e) {}];
}

static NSString *FGQuery(NSDictionary *params) {
	NSMutableArray *parts = [NSMutableArray array];
	NSMutableCharacterSet *allowed = [[NSCharacterSet URLQueryAllowedCharacterSet] mutableCopy];
	[allowed removeCharactersInString:@"&=+?,"];
	[params enumerateKeysAndObjectsUsingBlock:^(NSString *key, id value, BOOL *stop) {
		// Booleans as true/false and arrays comma-joined, like Open Grind.
		NSString *v;
		if ([value isKindOfClass:[NSNumber class]] && CFGetTypeID((__bridge CFTypeRef)value) == CFBooleanGetTypeID()) {
			v = [value boolValue] ? @"true" : @"false";
		} else if ([value isKindOfClass:[NSArray class]]) {
			NSMutableArray *items = [NSMutableArray array];
			for (id x in value) [items addObject:[FGUtil str:x]];
			v = [items componentsJoinedByString:@","];
		} else {
			v = [FGUtil str:value];
		}
		[parts addObject:[NSString stringWithFormat:@"%@=%@", key, [v stringByAddingPercentEncodingWithAllowedCharacters:allowed]]];
	}];
	return [parts componentsJoinedByString:@"&"];
}

#pragma mark - Distant profiles

// Since mid-December 2026 Grindr lets a free account favorite, tap and message only the people its
// grid has shown in full (Open Grind #612). A refusal is answered by loading the grid filtered to that
// person's exact age (and genders), which unlocks them if they are among the nearest; then the action
// is tried once more. Someone still out of reach is not asked about again for 5 minutes.
static NSMutableDictionary<NSString *, NSDate *> *FGOutOfReach(void) {
	static NSMutableDictionary *d;
	static dispatch_once_t once;
	dispatch_once(&once, ^{ d = [NSMutableDictionary dictionary]; });
	return d;
}

// Goes up at each grid query of our own (exact age, genders): Grindr may build the following pages
// of the Explorer from the last first page asked, so the Explorer walks its pages again.
static NSInteger FGForeignCascades;

@implementation FGAPI

+ (NSInteger)foreignCascades { return FGForeignCascades; }

+ (BOOL)refusedForDistance:(id)json status:(NSInteger)status {
	if (status != 403) return NO;
	if (![json isKindOfClass:[NSDictionary class]]) return YES;   // empty body
	NSDictionary *d = json;
	return d.count == 0 || [[FGUtil str:d[@"type"]] hasSuffix:@"unauthorized_action"];
}

+ (NSString *)outOfReachMessage {
	return L(@"Too far away for a free Grindr account. It unlocks when they show in your grid, or once you have talked.");
}

+ (void)unlockProfile:(NSString *)profileId done:(void (^)(BOOL unlocked))done {
	NSDate *since = FGOutOfReach()[profileId];
	NSString *hash = [FGLocation shared].geohash;
	if ((since && -since.timeIntervalSinceNow < 300) || !hash.length) { done(NO); return; }
	[self profile:profileId completion:^(id json, NSInteger s, NSError *e) {
		NSDictionary *p = FGDicts([FGUtil value:json path:@"profiles"]).firstObject ?: ([json isKindOfClass:[NSDictionary class]] ? json : nil);
		if (e || !p) { done(NO); return; }
		NSInteger age = (NSInteger)FGInt(p[@"age"]);
		NSMutableArray *genders = [NSMutableArray array];
		for (id g in ([p[@"genders"] isKindOfClass:[NSArray class]] ? p[@"genders"] : @[])) if (FGInt(g) > 0) [genders addObject:@(FGInt(g))];
		NSMutableDictionary *exactAge = [NSMutableDictionary dictionary];
		if (age > 0) { exactAge[@"ageMin"] = @(age); exactAge[@"ageMax"] = @(age); }
		// With the genders first; if that misses them (a gender the grid cannot filter by), the age alone.
		NSMutableArray *tries = [NSMutableArray array];
		if (genders.count) { NSMutableDictionary *t = [exactAge mutableCopy]; t[@"genders"] = genders; [tries addObject:t]; }
		[tries addObject:exactAge];
		[self unlockStep:profileId tries:tries done:done];
	}];
}

+ (void)unlockStep:(NSString *)profileId tries:(NSMutableArray *)tries done:(void (^)(BOOL))done {
	if (!tries.count) { FGOutOfReach()[profileId] = [NSDate date]; done(NO); return; }
	NSDictionary *filters = tries.firstObject;
	[tries removeObjectAtIndex:0];
	FGForeignCascades++;
	[self cascadePage:1 filters:filters completion:^(id json, NSInteger s, NSError *e) {
		if (e) { done(NO); return; }
		NSDictionary *found = nil;
		for (NSDictionary *item in FGDicts([FGUtil value:json path:@"items"]))
			if ([[FGUtil str:[FGUtil value:item path:@"data.profileId"]] isEqualToString:profileId]) { found = item; break; }
		if ([[FGUtil str:found[@"type"]] isEqualToString:@"full_profile_v1"]) { [FGOutOfReach() removeObjectForKey:profileId]; done(YES); return; }
		// Shown in part, or more pages after this one: too far, a wider grid would not help.
		if (found || [[FGUtil value:json path:@"nextPage"] isKindOfClass:[NSNumber class]]) { FGOutOfReach()[profileId] = [NSDate date]; done(NO); return; }
		[self unlockStep:profileId tries:tries done:done];
	}];
}

// Runs the request; on a refusal for distance, unlocks the profile and runs it once more. A last
// refusal comes back with the plain explanation as its error.
+ (void)reach:(NSString *)profileId request:(void (^)(FGJSONBlock done))request completion:(FGJSONBlock)completion {
	FGJSONBlock finish = ^(id json, NSInteger status, NSError *error) {
		if ([self refusedForDistance:json status:status])
			error = [NSError errorWithDomain:@"FG" code:403 userInfo:@{NSLocalizedDescriptionKey: [self outOfReachMessage]}];
		if (completion) completion(json, status, error);
	};
	request(^(id json, NSInteger status, NSError *error) {
		if (![self refusedForDistance:json status:status]) { if (completion) completion(json, status, error); return; }
		[self unlockProfile:profileId done:^(BOOL unlocked) {
			dispatch_async(dispatch_get_main_queue(), ^{
				if (!unlocked) { finish(json, status, error); return; }
				request(finish);
			});
		}];
	});
}

+ (void)updateLocation:(NSString *)geohash {
	[self updateLocation:geohash completion:nil];
}

+ (void)updateLocation:(NSString *)geohash completion:(FGJSONBlock)completion {
	if (!geohash.length) { if (completion) completion(nil, 0, nil); return; }
	// Coarsened like Open Grind (precision 8 ≈ 20 m).
	FGReq(@"PUT", @"/v4/location", @{@"geohash": [FGUtil coarseGeohash:geohash]}, completion);
}

+ (void)cascadePage:(NSInteger)page filters:(NSDictionary *)filters completion:(FGJSONBlock)completion {
	NSString *hash = [FGLocation shared].geohash;
	if (!hash.length) { completion(nil, 0, [NSError errorWithDomain:@"FG" code:1 userInfo:@{NSLocalizedDescriptionKey: @"Location unavailable. Allow location or set one in Me → Location."}]); return; }
	NSMutableDictionary *q = [filters mutableCopy];
	q[@"nearbyGeoHash"] = [FGUtil coarseGeohash:hash];
	q[@"pageNumber"] = @(page);
	FGReq(@"GET", [@"/v4/cascade?" stringByAppendingString:FGQuery(q)], nil, completion);
}

+ (void)profile:(NSString *)profileId completion:(FGJSONBlock)completion {
	FGReq(@"GET", [NSString stringWithFormat:@"/v7/profiles/%@", profileId], nil, completion);
}

+ (void)recordView:(NSString *)profileId {
	FGReq(@"POST", [NSString stringWithFormat:@"/v5/views/%@", profileId], @{@"source": @"UNKNOWN", @"foundVia": [NSNull null]}, nil);
}

+ (void)myProfile:(FGJSONBlock)completion {
	NSString *me = [FGCore shared].profileId;
	[self profile:me completion:completion];
}

+ (void)patchMyProfile:(NSDictionary *)patch completion:(FGJSONBlock)completion {
	FGReq(@"PATCH", @"/v4/me/profile", patch, completion);
}

+ (void)inboxPage:(NSInteger)page completion:(FGJSONBlock)completion {
	[self inboxPage:page filters:nil completion:completion];
}

+ (void)inboxPage:(NSInteger)page filters:(NSDictionary *)filters completion:(FGJSONBlock)completion {
	NSDictionary *body = nil;
	if (filters.count) {
		body = @{@"unreadOnly": @(FGFlag(filters[@"unreadOnly"])), @"favoritesOnly": @(FGFlag(filters[@"favoritesOnly"])),
			@"rightNowOnly": @(FGFlag(filters[@"rightNowOnly"])), @"onlineNowOnly": @(FGFlag(filters[@"onlineNowOnly"])),
			@"distanceMeters": [NSNull null], @"positions": @[]};
	}
	FGReq(@"POST", [NSString stringWithFormat:@"/v4/inbox?page=%ld", (long)page], body, completion);
}

+ (void)profiles:(NSArray *)profileIds completion:(FGJSONBlock)completion {
	NSMutableArray *ids = [NSMutableArray array];
	for (id x in profileIds) [ids addObject:@([[FGUtil str:x] longLongValue])];
	if (!ids.count) { completion(@{@"profiles": @[]}, 200, nil); return; }
	FGReq(@"POST", @"/v3/profiles", @{@"targetProfileIds": [ids subarrayWithRange:NSMakeRange(0, MIN((NSUInteger)30, ids.count))]}, completion);
}

+ (void)drawer:(FGJSONBlock)completion { FGReq(@"GET", @"/v4/chat/media/drawer", nil, completion); }

+ (void)drawerFor:(NSString *)conversationId completion:(FGJSONBlock)completion {
	NSString *cid = [conversationId stringByAddingPercentEncodingWithAllowedCharacters:[NSCharacterSet URLPathAllowedCharacterSet]];
	FGReq(@"GET", [NSString stringWithFormat:@"/v4/chat/media/drawer/%@", cid], nil, completion);
}

+ (void)saveToDrawer:(NSNumber *)mediaId completion:(FGJSONBlock)completion {
	FGReq(@"PUT", [NSString stringWithFormat:@"/v4/chat/media/drawer/%@", mediaId], nil, completion);
}

+ (void)deleteFromDrawer:(NSNumber *)mediaId completion:(FGJSONBlock)completion {
	FGReq(@"DELETE", [NSString stringWithFormat:@"/v4/chat/media/drawer/%@", mediaId], nil, completion);
}

+ (void)hidden:(FGJSONBlock)completion { FGReq(@"GET", @"/v1/hides", nil, completion); }

+ (void)hide:(NSString *)profileId on:(BOOL)on completion:(FGJSONBlock)completion {
	if (on) FGReq(@"POST", [NSString stringWithFormat:@"/v1/me/hides/%@", profileId], nil, completion);
	else FGReq(@"DELETE", [NSString stringWithFormat:@"/v1/hides/%@", profileId], nil, completion);
}

+ (void)genders:(FGJSONBlock)completion { FGReq(@"GET", @"/public/v2/genders", nil, completion); }

+ (void)messages:(NSString *)conversationId pageKey:(NSString *)pageKey completion:(FGJSONBlock)completion {
	NSMutableDictionary *q = [@{@"profile": @"true"} mutableCopy];
	if (pageKey.length) q[@"pageKey"] = pageKey;
	FGReq(@"GET", [NSString stringWithFormat:@"/v5/chat/conversation/%@/message?%@", conversationId, FGQuery(q)], nil, completion);
}

+ (void)markRead:(NSString *)conversationId messageId:(NSString *)messageId {
	NSString *mid = messageId.length ? messageId : @"0:00000000-0000-0000-0000-000000000000";
	FGReq(@"POST", [NSString stringWithFormat:@"/v4/chat/conversation/%@/read/%@", conversationId, mid], nil, nil);
}

// One message, with the single-use address of a view-once photo.
+ (void)message:(NSString *)messageId in:(NSString *)conversationId completion:(FGJSONBlock)completion {
	FGReq(@"GET", [NSString stringWithFormat:@"/v4/chat/conversation/%@/message/%@", conversationId, messageId], nil, completion);
}

+ (void)receivedPhotos:(NSString *)conversationId completion:(FGJSONBlock)completion {
	FGReq(@"GET", [NSString stringWithFormat:@"/v5/chat/media/shared/images/with-me/%@", conversationId], nil, completion);
}

// Body read in Grindr 26.28.0 (TypingRequest, TranslationRequest).
+ (void)translate:(NSString *)conversationId messageId:(NSString *)messageId to:(NSString *)language completion:(FGJSONBlock)completion {
	FGReq(@"POST", @"/v5/chat/translate", @{@"conversationId": conversationId, @"messageId": messageId, @"targetLanguageCode": language}, completion);
}

+ (void)sendMessage:(NSDictionary *)message to:(NSString *)profileId completion:(FGJSONBlock)completion {
	NSString *ref = [FGUtil uuid];
	NSDictionary *body = @{
		@"type": message[@"type"],
		@"target": @{@"type": @"Direct", @"targetId": @(profileId.longLongValue)},
		@"body": message[@"body"],
		@"ref": ref,
	};
	[self reach:profileId request:^(FGJSONBlock done) { FGReq(@"POST", @"/v4/chat/message/send", body, done); } completion:completion];
}

+ (void)deleteConversation:(NSString *)cid completion:(FGJSONBlock)completion {
	FGReq(@"DELETE", [NSString stringWithFormat:@"/v4/chat/conversation/%@", cid], nil, completion);
}

+ (void)pinConversation:(NSString *)cid pinned:(BOOL)pinned completion:(FGJSONBlock)completion {
	FGReq(@"POST", [NSString stringWithFormat:@"/v4/chat/conversation/%@/%@", cid, pinned ? @"pin" : @"unpin"], nil, completion);
}

+ (void)muteConversation:(NSString *)cid muted:(BOOL)muted completion:(FGJSONBlock)completion {
	FGReq(@"POST", [NSString stringWithFormat:@"/v1/push/conversation/%@/%@", cid, muted ? @"mute" : @"unmute"], nil, completion);
}

+ (void)unsendMessage:(NSString *)cid messageId:(NSString *)mid completion:(FGJSONBlock)completion {
	FGReq(@"POST", @"/v4/chat/message/unsend", @{@"conversationId": cid, @"messageId": mid}, completion);
}

+ (void)deleteMessage:(NSString *)cid messageId:(NSString *)mid completion:(FGJSONBlock)completion {
	FGReq(@"POST", @"/v4/chat/message/delete", @{@"conversationId": cid, @"messageId": mid}, completion);
}

+ (void)react:(NSString *)cid messageId:(NSString *)mid completion:(FGJSONBlock)completion {
	FGReq(@"POST", @"/v4/chat/message/reaction", @{@"conversationId": cid, @"messageId": mid, @"reactionType": @1}, completion);
}

+ (void)uploadChatImage:(NSData *)jpeg completion:(FGJSONBlock)completion {
	[[FGCore shared] upload:@"/v5/chat/media/upload?takenOnGrindr=false" method:@"POST" contentType:@"image/jpeg" data:jpeg signed:YES completion:completion];
}

+ (void)taps:(FGJSONBlock)completion { FGReq(@"GET", @"/v2/taps/received", nil, completion); }

+ (void)sendTap:(NSString *)profileId type:(NSInteger)tapType completion:(FGJSONBlock)completion {
	[self reach:profileId request:^(FGJSONBlock done) {
		FGReq(@"POST", @"/v2/taps/add", @{@"recipientId": @(profileId.longLongValue), @"tapType": @(tapType)}, done);
	} completion:completion];
}

// [{senderId, receiverId, tapType, sentOn, readOn, deleted}], as Grindr's own app reads them.
+ (void)sentTaps:(FGJSONBlock)completion { FGReq(@"GET", @"/v1/interactions/taps/sent", nil, completion); }

+ (void)views:(FGJSONBlock)completion { FGReq(@"GET", @"/v7/views/list", nil, completion); }

+ (void)favorite:(NSString *)profileId on:(BOOL)on completion:(FGJSONBlock)completion {
	[self reach:profileId request:^(FGJSONBlock done) {
		FGReq(on ? @"POST" : @"DELETE", [NSString stringWithFormat:@"/v3/me/favorites/%@", profileId], nil, done);
	} completion:completion];
}

+ (void)block:(NSString *)profileId on:(BOOL)on completion:(FGJSONBlock)completion {
	FGReq(on ? @"POST" : @"DELETE", [NSString stringWithFormat:@"/v3/me/blocks/%@", profileId], nil, completion);
}

+ (void)unblockAll:(FGJSONBlock)completion { FGReq(@"DELETE", @"/v3/me/blocks", nil, completion); }
+ (void)unhideAll:(FGJSONBlock)completion { FGReq(@"DELETE", @"/v1/hides", nil, completion); }

+ (void)blocks:(FGJSONBlock)completion { FGReq(@"GET", @"/v3.1/me/blocks", nil, completion); }

// The single-note address was withdrawn by Grindr: the whole list is read.
+ (void)note:(NSString *)profileId completion:(void (^)(NSDictionary *, NSError *))completion {
	FGReq(@"GET", @"/v1/favorites/notes", nil, ^(id json, NSInteger status, NSError *error) {
		NSArray *list = [json isKindOfClass:[NSArray class]] ? json : [FGUtil value:json path:@"notes"];
		for (NSDictionary *n in FGDicts(list)) if ([[FGUtil str:n[@"counterpartyId"]] isEqualToString:profileId]) { completion(n, error); return; }
		completion(nil, error);
	});
}

+ (void)setNote:(NSString *)profileId text:(NSString *)text phone:(NSString *)phone completion:(FGJSONBlock)completion {
	NSString *path = [@"/v1/favorites/notes/" stringByAppendingString:profileId];
	if (!text.length && !phone.length) FGReq(@"DELETE", path, nil, completion);
	else FGReq(@"PUT", path, @{@"notes": text, @"phoneNumber": phone}, completion);
}

+ (void)home:(FGJSONBlock)completion { FGReq(@"GET", @"/v1/visiting/home", nil, completion); }
+ (void)setHomeLatitude:(double)lat longitude:(double)lon completion:(FGJSONBlock)completion {
	FGReq(@"PUT", @"/v1/visiting/home", @{@"lat": @(lat), @"lon": @(lon)}, completion);
}
+ (void)travelStatus:(FGJSONBlock)completion { FGReq(@"GET", @"/v1/visiting/settings", nil, completion); }
+ (void)setTravelStatus:(NSString *)status completion:(FGJSONBlock)completion { FGReq(@"PUT", @"/v1/visiting/settings", @{@"setting": status}, completion); }

// reason: SPAM, HARASSMENT_BULLYING, HATE_DISCRIMINATION, NUDITY_PORNOGRAPHY,
// UNDERAGE, IMPERSONATION, ILLEGAL_ACTIVITY, SEXUAL_SOLICITATION,
// SERIOUS_IN_PERSON_INCIDENT.
+ (void)report:(NSString *)profileId reason:(NSString *)reason comment:(NSString *)comment completion:(FGJSONBlock)completion {
	[self report:profileId reason:reason comment:comment locations:@[@"PROFILE_INFORMATION"] completion:completion];
}

// v3.1, as Open Grind sends it (v5 asks for a reCAPTCHA token the app does not make).
+ (void)report:(NSString *)profileId reason:(NSString *)reason comment:(NSString *)comment locations:(NSArray<NSString *> *)locations completion:(FGJSONBlock)completion {
	FGReq(@"POST", [NSString stringWithFormat:@"/v3.1/flags/%@", profileId],
		@{@"reason": reason, @"comment": comment ?: @"", @"locations": locations.count ? locations : @[@"PROFILE_INFORMATION"]}, completion);
}

// Albums a profile shared with me (Free Grind feature, absent from Open Grind).
+ (void)sharedAlbumsOf:(NSString *)profileId completion:(FGJSONBlock)completion {
	FGReq(@"GET", [NSString stringWithFormat:@"/v2/albums/shares/%@", profileId], nil, completion);
}

// Every album shared with me, newest first (Free Grind's "Shared albums").
+ (void)albumsSharedWithMe:(FGJSONBlock)completion {
	FGReq(@"POST", @"/v3/pressie-albums/feed", @{}, completion);
}

// Removes my access to someone else's album. 403 means already gone.
+ (void)removeShareFromMe:(NSString *)albumId completion:(FGJSONBlock)completion {
	FGReq(@"PUT", [NSString stringWithFormat:@"/v1/albums/%@/shares/remove", albumId], nil, completion);
}

// Loads the album's content, then marks it as opened (the server counts views). In that order:
// after the view of a view-once album, Grindr refuses everything else (403), so the other way
// round showed nothing.
+ (void)openAlbum:(NSString *)albumId completion:(FGJSONBlock)completion {
	FGReq(@"GET", [NSString stringWithFormat:@"/v2/albums/%@", albumId], nil, ^(id j, NSInteger s, NSError *e) {
		if (completion) completion(j, s, e);
		if (!e) FGReq(@"GET", [NSString stringWithFormat:@"/v3/albums/%@/view", albumId], nil, nil);
	});
}

+ (void)myAlbums:(FGJSONBlock)completion { FGReq(@"GET", @"/v1/albums", nil, completion); }

+ (void)createAlbum:(NSString *)name completion:(FGJSONBlock)completion {
	FGReq(@"POST", @"/v2/albums", @{@"albumName": name}, completion);
}

+ (void)renameAlbum:(NSString *)albumId name:(NSString *)name completion:(FGJSONBlock)completion {
	FGReq(@"PUT", [NSString stringWithFormat:@"/v2/albums/%@", albumId], @{@"albumName": name}, completion);
}

+ (void)deleteAlbum:(NSString *)albumId completion:(FGJSONBlock)completion {
	FGReq(@"DELETE", [NSString stringWithFormat:@"/v1/albums/%@", albumId], nil, completion);
}

+ (void)deleteAlbumContent:(NSString *)albumId contentId:(NSString *)contentId completion:(FGJSONBlock)completion {
	FGReq(@"DELETE", [NSString stringWithFormat:@"/v1/albums/%@/content/%@", albumId, contentId], nil, completion);
}

+ (void)addImage:(NSData *)jpeg toAlbum:(NSString *)albumId completion:(FGJSONBlock)completion {
	// Multipart form with a single "content" part, as Open Grind sends it.
	NSString *path = [NSString stringWithFormat:@"/v1/albums/%@/content?isFresh=false", albumId];
	NSString *boundary = [FGUtil uuid];
	NSMutableData *body = [NSMutableData data];
	[body appendData:[[NSString stringWithFormat:@"--%@\r\nContent-Disposition: form-data; name=\"content\"; filename=\"\"\r\nContent-Type: image/jpeg\r\n\r\n", boundary] dataUsingEncoding:NSUTF8StringEncoding]];
	[body appendData:jpeg];
	[body appendData:[[NSString stringWithFormat:@"\r\n--%@--\r\n", boundary] dataUsingEncoding:NSUTF8StringEncoding]];
	[[FGCore shared] upload:path method:@"POST" contentType:[@"multipart/form-data; boundary=" stringByAppendingString:boundary]
		data:body signed:NO completion:completion];
}

+ (void)shareAlbum:(NSString *)albumId with:(NSString *)profileId expiration:(NSString *)expiration completion:(FGJSONBlock)completion {
	FGReq(@"POST", [NSString stringWithFormat:@"/v4/albums/%@/shares", albumId],
		@{@"profiles": @[@{@"profileId": @(profileId.longLongValue), @"expirationType": expiration}]}, completion);
}

+ (void)unshareAlbum:(NSString *)albumId with:(NSString *)profileId completion:(FGJSONBlock)completion {
	FGReq(@"PUT", [NSString stringWithFormat:@"/v1/albums/%@/unshares", albumId],
		@{@"profiles": @[@{@"profileId": @(profileId.longLongValue)}]}, completion);
}

+ (void)uploadProfilePhoto:(NSData *)jpeg completion:(FGJSONBlock)completion {
	[[FGCore shared] upload:@"/v4/media/upload?takenOnGrindr=false" method:@"POST" contentType:@"image/jpeg" data:jpeg signed:NO completion:completion];
}

+ (void)saveProfilePhotos:(NSArray<NSString *> *)hashes completion:(FGJSONBlock)completion {
	FGReq(@"PUT", @"/v3/me/profile/images", @{
		@"primaryImageHash": hashes.firstObject ?: [NSNull null],
		@"secondaryImageHashes": hashes.count > 1 ? [hashes subarrayWithRange:NSMakeRange(1, hashes.count - 1)] : @[],
	}, completion);
}

+ (void)rightNowFeed:(NSDictionary *)filters completion:(FGJSONBlock)completion {
	FGReq(@"GET", [@"/v4/rightnow/feed?" stringByAppendingString:FGQuery(filters)], nil, completion);
}

// The phrases Grindr keeps on the account, as its own app reads and writes them.
+ (void)savedPhrases:(FGJSONBlock)completion { FGReq(@"GET", @"/v3/me/prefs", nil, completion); }
+ (void)addSavedPhrase:(NSString *)text completion:(FGJSONBlock)completion { FGReq(@"POST", @"/v3/me/prefs/phrases", @{@"phrase": text}, completion); }
+ (void)deleteSavedPhrase:(NSString *)phraseId {
	FGReq(@"DELETE", [NSString stringWithFormat:@"/v3/me/prefs/phrases/%@", [phraseId stringByAddingPercentEncodingWithAllowedCharacters:[NSCharacterSet URLPathAllowedCharacterSet]]], nil, nil);
}

// Someone's Right Now post, shown on their profile: {post: {...}}, 404 when there is none.
+ (void)rightNowPostOf:(NSString *)profileId completion:(FGJSONBlock)completion {
	FGReq(@"GET", [NSString stringWithFormat:@"/v3/rightnow/profiles/%@", profileId], nil, completion);
}

+ (void)activeRightNowPost:(FGJSONBlock)completion { FGReq(@"GET", @"/v3/rightnow/active-post", nil, completion); }
+ (void)rightNowEntitlements:(FGJSONBlock)completion { FGReq(@"GET", @"/v1/rightnow/entitlements/posts", nil, completion); }

+ (void)createRightNowPost:(NSDictionary *)post completion:(FGJSONBlock)completion {
	FGReq(@"POST", @"/v3/rightnow/posts", post, completion);
}

+ (void)updateRightNowPost:(NSString *)postId changes:(NSDictionary *)changes completion:(FGJSONBlock)completion {
	FGReq(@"PATCH", [NSString stringWithFormat:@"/v4/rightnow/posts/%@", postId], changes, completion);
}

+ (void)hideRightNowPost:(NSString *)postId hidden:(BOOL)hidden completion:(FGJSONBlock)completion {
	FGReq(@"PATCH", [NSString stringWithFormat:@"/v1/rightnow/posts/%@/settings", postId], @{@"hidden": @(hidden)}, completion);
}

+ (void)uploadRightNowPhoto:(NSData *)jpeg completion:(FGJSONBlock)completion {
	[[FGCore shared] upload:@"/v2/media/upload" method:@"POST" contentType:@"image/jpeg" data:jpeg signed:NO completion:completion];
}

// Voice notes are recorded in the app, so they go through the signed
// "taken on Grindr" upload, as in Open Grind.
// Voice messages are raw AAC (ADTS), 16 kHz, one channel, with their length.
+ (void)uploadVoice:(NSData *)aac length:(NSInteger)milliseconds completion:(FGJSONBlock)completion {
	[[FGCore shared] upload:[NSString stringWithFormat:@"/v5/chat/media/upload?length=%ld&takenOnGrindr=false", (long)milliseconds]
		method:@"POST" contentType:@"audio/aac" data:aac signed:NO completion:completion];
}

+ (void)replaceMyProfile:(NSDictionary *)profile completion:(FGJSONBlock)completion { FGReq(@"PUT", @"/v3.1/me/profile", profile, completion); }

+ (void)trips:(FGJSONBlock)completion { FGReq(@"GET", [@"/v6/profiles/travel/" stringByAppendingString:[FGCore shared].profileId], nil, completion); }
+ (void)addTrip:(NSDictionary *)trip completion:(FGJSONBlock)completion { FGReq(@"POST", @"/v6/profiles/travel", trip, completion); }
+ (void)removeTrip:(NSString *)tripId completion:(FGJSONBlock)completion { FGReq(@"DELETE", [@"/v6/profiles/travel/" stringByAppendingString:tripId], nil, completion); }

+ (void)deleteAccount:(FGJSONBlock)completion { FGReq(@"DELETE", @"/v3/me/profile", nil, completion); }

+ (void)placesSearch:(NSString *)query completion:(FGJSONBlock)completion {
	FGReq(@"GET", [@"/v3/places/search?" stringByAppendingString:FGQuery(@{@"placeName": query})], nil, completion);
}

+ (void)settings:(FGJSONBlock)completion { FGReq(@"GET", @"/v3/me/prefs/settings", nil, completion); }

+ (void)putSettings:(NSDictionary *)settings completion:(FGJSONBlock)completion {
	FGReq(@"PUT", @"/v3/me/prefs/settings", @{@"settings": settings}, completion);
}

// Account: bodies read in Grindr 26.28.0.
+ (void)changePassword:(NSString *)oldPassword to:(NSString *)newPassword completion:(FGJSONBlock)completion {
	FGReq(@"POST", @"/v3/users/update-password", @{@"oldPassword": oldPassword, @"newPassword": newPassword}, completion);
}

+ (void)changeEmail:(NSString *)newEmail password:(NSString *)password completion:(FGJSONBlock)completion {
	FGReq(@"POST", @"/v3/users/email", @{@"newEmail": newEmail, @"password": password}, completion);
}

+ (void)forgotPassword:(NSString *)email completion:(FGJSONBlock)completion {
	[[FGCore shared] publicRequest:@"POST" path:@"/v3/users/forgot-password" body:@{@"email": email} completion:completion];
}

@end

#pragma mark - Notifier
// Grindr only pushes to its own app. Here iOS wakes the app for background
// fetch (roughly every 15 min or more, at the system's discretion), the app
// checks the inbox and posts a local notification for new unread messages.

@interface FGNotifier ()
@property (nonatomic, strong) AVAudioPlayer *silence;
@property (nonatomic) BOOL inBackground;
@property (nonatomic, strong) NSTimer *poll;
@end

@implementation FGNotifier

+ (instancetype)shared {
	static FGNotifier *n;
	static dispatch_once_t once;
	dispatch_once(&once, ^{
		n = [FGNotifier new];
		[[NSNotificationCenter defaultCenter] addObserver:n selector:@selector(wsEvent:) name:FGWSEventNotification object:nil];
		[[NSNotificationCenter defaultCenter] addObserver:n selector:@selector(audioInterrupted:)
			name:AVAudioSessionInterruptionNotification object:nil];
	});
	return n;
}

- (BOOL)realtime { return [[NSUserDefaults standardUserDefaults] boolForKey:@"fg.notify.realtime"]; }

- (void)setRealtime:(BOOL)realtime {
	[[NSUserDefaults standardUserDefaults] setBool:realtime forKey:@"fg.notify.realtime"];
	if (realtime) { self.enabled = YES; [self requestPermission]; }
}

- (void)rememberName:(NSString *)name forProfile:(NSString *)profileId {
	if (!name.length || !profileId.length) return;
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	NSMutableDictionary *names = [[d dictionaryForKey:@"fg.names"] mutableCopy] ?: [NSMutableDictionary dictionary];
	if ([names[profileId] isEqualToString:name]) return;
	names[profileId] = name;
	[d setObject:names forKey:@"fg.names"];
}

// One second of silence (8 kHz mono 16-bit WAV), looped while in background.
- (NSData *)silentWav {
	uint32_t rate = 8000, samples = 8000, dataBytes = samples * 2;
	NSMutableData *d = [NSMutableData dataWithCapacity:44 + dataBytes];
	uint32_t u32; uint16_t u16;
	[d appendBytes:"RIFF" length:4]; u32 = 36 + dataBytes; [d appendBytes:&u32 length:4];
	[d appendBytes:"WAVEfmt " length:8]; u32 = 16; [d appendBytes:&u32 length:4];
	u16 = 1; [d appendBytes:&u16 length:2]; u16 = 1; [d appendBytes:&u16 length:2];
	[d appendBytes:&rate length:4]; u32 = rate * 2; [d appendBytes:&u32 length:4];
	u16 = 2; [d appendBytes:&u16 length:2]; u16 = 16; [d appendBytes:&u16 length:2];
	[d appendBytes:"data" length:4]; [d appendBytes:&dataBytes length:4];
	[d increaseLengthBy:dataBytes];
	return d;
}

- (void)startSilence {
	AVAudioSession *session = [AVAudioSession sharedInstance];
	[session setCategory:AVAudioSessionCategoryPlayback withOptions:AVAudioSessionCategoryOptionMixWithOthers error:nil];
	[session setActive:YES error:nil];
	if (!self.silence) {
		self.silence = [[AVAudioPlayer alloc] initWithData:[self silentWav] error:nil];
		self.silence.numberOfLoops = -1;
		self.silence.volume = 0;
	}
	[self.silence play];
}

- (void)stopSilence {
	[self.silence stop];
	[[AVAudioSession sharedInstance] setActive:NO withOptions:AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation error:nil];
}

- (void)audioInterrupted:(NSNotification *)note {
	NSUInteger type = [note.userInfo[AVAudioSessionInterruptionTypeKey] unsignedIntegerValue];
	if (type == AVAudioSessionInterruptionTypeEnded && self.inBackground && self.realtime) [self startSilence];
}

- (void)enterBackground {
	self.inBackground = YES;
	if (self.realtime && [FGCore shared].hasSession) {
		[self startSilence];
		// Safety net: check the inbox every minute in case the socket dropped
		// silently (mobile network changes). Already notified messages are skipped.
		[self.poll invalidate];
		self.poll = [NSTimer scheduledTimerWithTimeInterval:60 target:self selector:@selector(pollInbox) userInfo:nil repeats:YES];
		self.poll.tolerance = 5;
	}
}

- (void)enterForeground {
	self.inBackground = NO;
	[self.poll invalidate];
	self.poll = nil;
	[self stopSilence];
}

- (void)enterForegroundAudio {
	if (self.inBackground && self.realtime) [self startSilence];
	else [[AVAudioSession sharedInstance] setCategory:AVAudioSessionCategoryAmbient error:nil];
}

- (void)pollInbox {
	if (!self.inBackground || !self.realtime) return;
	[self backgroundFetch:^(UIBackgroundFetchResult result) {}];
}

// Marks a conversation as notified up to this time, so the inbox check does
// not notify the same message again.
- (void)markSeen:(NSString *)conversationId at:(NSNumber *)timestamp {
	if (!conversationId.length || !timestamp) return;
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	NSMutableDictionary *seen = [[d dictionaryForKey:@"fg.notify.seen"] mutableCopy] ?: [NSMutableDictionary dictionary];
	if ([seen[conversationId] doubleValue] >= timestamp.doubleValue) return;
	seen[conversationId] = timestamp;
	[d setObject:seen forKey:@"fg.notify.seen"];
}

// While in background (real time on), notify each incoming message.
- (void)wsEvent:(NSNotification *)note {
	if (self.inBackground && !self.realtime) return;
	NSString *type = note.userInfo[@"type"];
	if (![type isEqualToString:@"chat.v1.message_sent"]) return;
	NSDictionary *payload = note.userInfo[@"payload"];
	if (![payload isKindOfClass:[NSDictionary class]]) return;
	NSDictionary *m = [payload[@"payload"] isKindOfClass:[NSDictionary class]] ? payload[@"payload"] : payload;
	if ([m[@"message"] isKindOfClass:[NSDictionary class]]) m = m[@"message"];
	NSString *sender = [FGUtil str:m[@"senderId"]];
	NSString *mid = [FGUtil str:m[@"messageId"]];
	if (!sender.length || !mid.length || [sender isEqualToString:[FGCore shared].profileId]) return;
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	if ([[d stringArrayForKey:@"fg.muted"] containsObject:[FGUtil str:m[@"conversationId"]]]) return;
	// App open: nothing to announce for the conversation on screen.
	if (!self.inBackground && [[FGChatViewController openConversation] isEqualToString:[FGUtil str:m[@"conversationId"]]]) return;
	NSString *last = [d stringForKey:@"fg.notify.lastMessage"];
	if ([last isEqualToString:mid]) return;
	[d setObject:mid forKey:@"fg.notify.lastMessage"];
	[self markSeen:[FGUtil str:m[@"conversationId"]] at:m[@"timestamp"]];

	if (!self.inBackground) [FGNotifier inAppAlert];
	if (!self.enabled) return;   // app open, notifications off: no banner

	NSString *msgType = [FGUtil str:m[@"type"]];
	NSString *text = [FGUtil str:[FGUtil value:m path:@"body.text"]];
	if (!text.length) {
		NSDictionary *labels = @{@"Image": @"📷 Photo", @"ExpiringImage": @"📷 View-once photo", @"Album": @"🗂 Album",
			@"Audio": @"🎤 Voice message", @"Video": @"🎬 Video", @"Location": @"📍 Location", @"Giphy": @"GIF", @"Gaymoji": @"Gaymoji"};
		text = L(labels[msgType] ?: @"New message");
	}
	NSString *name = [d dictionaryForKey:@"fg.names"][sender];
	UNMutableNotificationContent *content = [UNMutableNotificationContent new];
	content.title = name.length ? name : L(@"Free Grind");
	content.body = text;
	content.sound = self.inBackground ? [FGNotifier sound] : nil;   // app open: inAppAlert did it
	content.threadIdentifier = [FGUtil str:m[@"conversationId"]];
	content.userInfo = @{@"conversationId": [FGUtil str:m[@"conversationId"]]};
	[[UNUserNotificationCenter currentNotificationCenter] addNotificationRequest:
		[UNNotificationRequest requestWithIdentifier:mid content:content trigger:nil] withCompletionHandler:nil];
	NSUserDefaults *dd = [NSUserDefaults standardUserDefaults];
	[self setUnreadMessages:[dd integerForKey:@"fg.badge.messages"] + 1];
}

- (void)rememberMuted:(BOOL)muted conversation:(NSString *)conversationId {
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	NSArray *known = [d stringArrayForKey:@"fg.muted"] ?: @[];
	if (!conversationId.length || [known containsObject:conversationId] == muted) return;
	NSMutableArray *list = [known mutableCopy];
	if (muted) [list addObject:conversationId]; else [list removeObject:conversationId];
	[d setObject:list forKey:@"fg.muted"];
}

#pragma mark Sound

+ (NSArray<NSArray<NSString *> *> *)sounds { return @[@[@"", @"iOS sound"], @[@"freegrind", @"Free Grind sound"], @[@"none", @"Silent"]]; }

+ (NSString *)soundName {
	NSString *now = [[NSUserDefaults standardUserDefaults] stringForKey:@"fg.sound"] ?: @"";
	for (NSArray *s in [self sounds]) if ([s[0] isEqualToString:now]) return L(s[1]);
	return @"";
}

+ (nullable UNNotificationSound *)sound {
	NSString *now = [[NSUserDefaults standardUserDefaults] stringForKey:@"fg.sound"];
	if ([now isEqualToString:@"none"]) return nil;
	if ([now isEqualToString:@"freegrind"]) return [UNNotificationSound soundNamed:@"free_grind_message.caf"];
	return [UNNotificationSound defaultSound];
}

+ (void)useSound:(NSString *)sound {
	[[NSUserDefaults standardUserDefaults] setObject:sound forKey:@"fg.sound"];
	[self play:sound];
}

+ (SystemSoundID)systemSound:(NSString *)sound {
	static SystemSoundID ours;
	if (![sound isEqualToString:@"freegrind"]) return 1007;   // iOS's usual message sound
	if (!ours) {
		NSURL *file = [[NSBundle mainBundle] URLForResource:@"free_grind_message" withExtension:@"caf"];
		if (file) AudioServicesCreateSystemSoundID((__bridge CFURLRef)file, &ours);
	}
	return ours;
}

+ (void)play:(NSString *)sound {
	if (![sound isEqualToString:@"none"]) AudioServicesPlayAlertSound([self systemSound:sound]);
}

+ (void)inAppAlert {
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	[FGSounds play:@"received"];
	if (![d boolForKey:@"fg.inapp.vibration.off"]) AudioServicesPlaySystemSound(kSystemSoundID_Vibrate);
}

- (BOOL)enabled { return [[NSUserDefaults standardUserDefaults] boolForKey:@"fg.notify"]; }

- (void)setEnabled:(BOOL)enabled {
	[[NSUserDefaults standardUserDefaults] setBool:enabled forKey:@"fg.notify"];
	[[UIApplication sharedApplication] setMinimumBackgroundFetchInterval:
		enabled ? UIApplicationBackgroundFetchIntervalMinimum : UIApplicationBackgroundFetchIntervalNever];
	if (enabled) [self requestPermission];
}

- (void)requestBadgePermission {
	[[UNUserNotificationCenter currentNotificationCenter] requestAuthorizationWithOptions:
		// All at once: iOS only asks the first time.
		(UNAuthorizationOptionAlert | UNAuthorizationOptionSound | UNAuthorizationOptionBadge)
		completionHandler:^(BOOL granted, NSError *error) {}];
}

- (void)requestPermission {
	[[UNUserNotificationCenter currentNotificationCenter] requestAuthorizationWithOptions:
		(UNAuthorizationOptionAlert | UNAuthorizationOptionSound | UNAuthorizationOptionBadge)
		completionHandler:^(BOOL granted, NSError *error) {}];
}

- (void)resetBadge {
	[self refreshBadge];
}

// Signed out: nothing of the account stays on the lock screen, in the
// notification center or on the icon.
- (void)clearAll {
	UNUserNotificationCenter *center = [UNUserNotificationCenter currentNotificationCenter];
	[center removeAllDeliveredNotifications];
	[center removeAllPendingNotificationRequests];
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	for (NSString *k in @[@"fg.badge.messages", @"fg.badge.taps", @"fg.names"]) [d removeObjectForKey:k];
	[UIApplication sharedApplication].applicationIconBadgeNumber = 0;
}

- (void)refreshBadge {
	// An answer that arrives after signing out must not bring the number back.
	if (![FGCore shared].hasSession) { [UIApplication sharedApplication].applicationIconBadgeNumber = 0; return; }
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	NSInteger total = [d integerForKey:@"fg.badge.messages"] + [d integerForKey:@"fg.badge.taps"];
	[UIApplication sharedApplication].applicationIconBadgeNumber = total;
}

- (void)setUnreadMessages:(NSInteger)count {
	[[NSUserDefaults standardUserDefaults] setInteger:MAX(0, count) forKey:@"fg.badge.messages"];
	[self refreshBadge];
	[[NSNotificationCenter defaultCenter] postNotificationName:FGUnreadChangedNotification object:nil];
}

- (void)updateTaps:(NSArray *)taps {
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	double seen = [d doubleForKey:@"fg.taps.seenAt"];
	NSInteger fresh = 0;
	for (NSDictionary *t in FGDicts(taps)) {
		if ([t isKindOfClass:[NSDictionary class]] && FGDbl(t[@"timestamp"]) > seen) fresh++;
	}
	[d setInteger:fresh forKey:@"fg.badge.taps"];
	[self refreshBadge];
}

- (void)markTapsSeen {
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	[d setDouble:[[NSDate date] timeIntervalSince1970] * 1000 forKey:@"fg.taps.seenAt"];
	[d setInteger:0 forKey:@"fg.badge.taps"];
	[self refreshBadge];
}

- (void)backgroundFetch:(void (^)(UIBackgroundFetchResult))completion {
	if (!self.enabled || ![FGCore shared].hasSession) { completion(UIBackgroundFetchResultNoData); return; }
	[FGAPI inboxPage:1 completion:^(id json, NSInteger status, NSError *error) {
		if (error) { completion(UIBackgroundFetchResultFailed); return; }
		NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
		NSDictionary *seen = [d dictionaryForKey:@"fg.notify.seen"] ?: @{};
		NSMutableDictionary *next = [seen mutableCopy];
		NSInteger unreadTotal = 0, fresh = 0;
		for (NSDictionary *entry in FGDicts([FGUtil value:json path:@"entries"])) {
			NSDictionary *data = entry[@"data"];
			NSString *cid = [FGUtil str:data[@"conversationId"]];
			NSInteger unread = FGInt(data[@"unreadCount"]);
			NSNumber *activity = data[@"lastActivityTimestamp"];
			if (!cid.length) continue;
			if (FGDbl(activity) > [next[cid] doubleValue]) next[cid] = activity;
			unreadTotal += unread;
			if (unread > 0 && FGFlag(data[@"muted"]) == NO &&
				FGDbl(activity) > [seen[cid] doubleValue]) {
				fresh++;
				UNMutableNotificationContent *content = [UNMutableNotificationContent new];
				content.title = [FGUtil str:data[@"name"]].length ? [FGUtil str:data[@"name"]] : L(@"Free Grind Retro");
				NSString *text = [FGUtil str:[FGUtil value:data path:@"preview.text"]];
				content.body = text.length ? text : L(@"New message");
				content.sound = [FGNotifier sound];
				content.threadIdentifier = cid;
				content.userInfo = @{@"conversationId": cid};
				UNNotificationRequest *req = [UNNotificationRequest requestWithIdentifier:[NSString stringWithFormat:@"%@-%@", cid, activity]
					content:content trigger:nil];
				[[UNUserNotificationCenter currentNotificationCenter] addNotificationRequest:req withCompletionHandler:nil];
			}
		}
		[d setObject:next forKey:@"fg.notify.seen"];
		[self setUnreadMessages:unreadTotal];
		[FGAPI taps:^(id tj, NSInteger ts, NSError *te) {
			if (!te) [self updateTaps:[FGUtil value:tj path:@"profiles"]];
		}];
		completion(fresh ? UIBackgroundFetchResultNewData : UIBackgroundFetchResultNoData);
	}];
}

@end


#pragma mark - Sounds

@implementation FGSounds

static NSString *const FGUISounds = @"/System/Library/Audio/UISounds";

// iOS's sounds, by file: listed only when this iPhone has them.
+ (NSArray<NSArray<NSString *> *> *)system {
	return @[@[@"SentMessage.caf", @"Message sent"], @[@"ReceivedMessage.caf", @"Message received"], @[@"sms-received1.caf", @"Tri-tone"],
		@[@"sms-received2.caf", @"Chime"], @[@"sms-received3.caf", @"Glass"], @[@"sms-received4.caf", @"Horn"], @[@"sms-received5.caf", @"Bell"],
		@[@"sms-received6.caf", @"Electronic"], @[@"new-mail.caf", @"New mail"], @[@"mail-sent.caf", @"Mail sent"], @[@"Tink.caf", @"Tink"],
		@[@"Tock.caf", @"Tock"], @[@"short_low_high.caf", @"Pop"], @[@"photoShutter.caf", @"Shutter"]];
}

+ (NSString *)defaultFor:(NSString *)role {
	if ([role isEqualToString:@"sent"]) return @"SentMessage.caf";
	if ([role isEqualToString:@"received"]) return @"ReceivedMessage.caf";
	return @"freegrind";
}

+ (NSArray<NSArray<NSString *> *> *)choicesFor:(NSString *)role {
	NSMutableArray *list = [NSMutableArray arrayWithObject:@[@"none", @"None"]];
	NSFileManager *fm = [NSFileManager defaultManager];
	if ([role isEqualToString:@"ring"]) {
		// The ringtones of the iPhone, when the system lets the app read them.
		NSArray *tones = [[fm contentsOfDirectoryAtPath:@"/Library/Ringtones" error:nil] sortedArrayUsingSelector:@selector(localizedStandardCompare:)];
		for (NSString *f in tones) if ([f.pathExtension isEqualToString:@"m4r"]) [list addObject:@[[@"/Library/Ringtones/" stringByAppendingString:f], f.stringByDeletingPathExtension]];
	}
	[list addObject:@[@"freegrind", @"Free Grind"]];
	for (NSArray *s in [self system]) if ([fm fileExistsAtPath:[FGUISounds stringByAppendingPathComponent:s[0]]]) [list addObject:s];
	return list;
}

+ (NSString *)keyFor:(NSString *)role {
	return [[NSUserDefaults standardUserDefaults] stringForKey:[@"fg.sound." stringByAppendingString:role]] ?: [self defaultFor:role];
}

+ (NSString *)nameFor:(NSString *)role {
	NSString *key = [self keyFor:role];
	for (NSArray *c in [self choicesFor:role]) if ([c[0] isEqualToString:key]) return L(c[1]);
	return L(@"None");
}

+ (void)choose:(NSString *)key for:(NSString *)role { [[NSUserDefaults standardUserDefaults] setObject:key forKey:[@"fg.sound." stringByAppendingString:role]]; }

+ (NSURL *)urlFor:(NSString *)key {
	if ([key isEqualToString:@"none"] || !key.length) return nil;
	if ([key isEqualToString:@"freegrind"]) return [[NSBundle mainBundle] URLForResource:@"free_grind_message" withExtension:@"caf"];
	NSString *path = [key hasPrefix:@"/"] ? key : [FGUISounds stringByAppendingPathComponent:key];
	return [[NSFileManager defaultManager] fileExistsAtPath:path] ? [NSURL fileURLWithPath:path] : nil;
}

static AVAudioPlayer *FGPreviewPlayer;

// In the picker: one sound at a time, stopped by the next one or by leaving.
+ (void)preview:(NSString *)key {
	[self stopPreview];
	NSURL *url = [self urlFor:key];
	if (!url) return;
	FGPreviewPlayer = [[AVAudioPlayer alloc] initWithContentsOfURL:url error:nil];
	[FGPreviewPlayer play];
}

+ (void)stopPreview {
	[FGPreviewPlayer stop];
	FGPreviewPlayer = nil;
}

// In use (sent, received): short system sounds, mixed with what plays.
+ (void)play:(NSString *)role {
	if ([[NSUserDefaults standardUserDefaults] boolForKey:@"fg.inapp.sound.off"]) return;
	static NSMutableDictionary<NSString *, NSNumber *> *made;
	if (!made) made = [NSMutableDictionary dictionary];
	NSString *key = [self keyFor:role];
	NSURL *url = [self urlFor:key];
	if (!url) return;
	SystemSoundID sound = (SystemSoundID)made[key].unsignedIntValue;
	if (!sound && AudioServicesCreateSystemSoundID((__bridge CFURLRef)url, &sound) == noErr) made[key] = @(sound);
	if (sound) AudioServicesPlaySystemSound(sound);
}

@end

#pragma mark - Honduras entitlement
//
// Opt-in: NSUserDefaults key "fg.honduras.enabled".
//
// Mechanism (opengrind.org/guides/bypasses, confirmed Sep 2026): Grindr
// re-reads tiered entitlements at every session refresh, keyed on the
// geohash sent in that refresh. A Honduras geohash maps the account to a
// region where UnsentMessage is free. Open Grind only applies this at the
// moment of unsend — refresh(Honduras), send the unsend, refresh(nil) — so
// the account is never shown as being in Honduras for more than one call.
// We do the same.
//
// Precision-10 geohash in central Tegucigalpa (same granularity the grindr
// crate uses in its tests).

// Inland Honduras, south/north/west/east (the areas Open Grind rc.3 draws from): a random point
// inside each time, weighted by area, rather than always the same spot in the capital.
static const double FGHondurasInland[4][4] = {{14.24, 15.49, -88.22, -85.61}, {15.0, 15.59, -85.6, -84.41}, {14.3, 15.09, -88.74, -88.23}, {13.62, 14.23, -87.52, -86.97}};
static BOOL FGHondurasActive;

static NSString *FGHondurasRandomGeohash(void) {
	double total = 0;
	for (int i = 0; i < 4; i++) total += (FGHondurasInland[i][1] - FGHondurasInland[i][0]) * (FGHondurasInland[i][3] - FGHondurasInland[i][2]);
	double left = total * arc4random_uniform(1000000) / 1e6;
	int b = 0;
	for (int i = 0; i < 4; i++) { left -= (FGHondurasInland[i][1] - FGHondurasInland[i][0]) * (FGHondurasInland[i][3] - FGHondurasInland[i][2]); if (left <= 0) { b = i; break; } }
	double lat = FGHondurasInland[b][0] + (FGHondurasInland[b][1] - FGHondurasInland[b][0]) * arc4random_uniform(1000000) / 1e6;
	double lon = FGHondurasInland[b][2] + (FGHondurasInland[b][3] - FGHondurasInland[b][2]) * arc4random_uniform(1000000) / 1e6;
	return [FGUtil coarseGeohash:[FGUtil geohashForLatitude:lat longitude:lon precision:12]];
}
static NSString *const FGHondurasEnabledKey = @"fg.honduras.enabled";

@implementation FGHonduras

+ (instancetype)shared {
	static FGHonduras *h;
	static dispatch_once_t once;
	dispatch_once(&once, ^{ h = [FGHonduras new]; });
	return h;
}

+ (NSString *)geohash { return FGHondurasRandomGeohash(); }

// While a Honduras session is on: messages go as normal requests, because the live connection
// keeps the entitlements of the session it was opened with.
+ (BOOL)active { return FGHondurasActive; }

- (BOOL)enabled { return [[NSUserDefaults standardUserDefaults] boolForKey:FGHondurasEnabledKey]; }

- (void)setEnabled:(BOOL)enabled {
	[[NSUserDefaults standardUserDefaults] setBool:enabled forKey:FGHondurasEnabledKey];
}

- (void)wrap:(void (^)(void (^)(void)))work then:(nullable void (^)(void))then {
	if (!self.enabled || ![FGCore shared].hasSession) {
		// Run the work directly; nothing to restore afterwards.
		work(^{ if (then) then(); });
		return;
	}
	// The entitlement is granted on the account's *location*, not just the
	// session's geohash, so — like Open Grind — we move the location to
	// Honduras (PUT /v4/location) AND refresh the session before the gated
	// call, then move both back to the real location afterwards. The real
	// geohash is captured now; if anything below fails, the app's normal
	// periodic location updates put it back on their own.
	NSString *home = [FGLocation shared].geohash;
	NSString *there = FGHondurasRandomGeohash();
	FGHondurasActive = YES;
	[FGAPI updateLocation:there completion:^(id j, NSInteger s, NSError *e) {
		[[FGCore shared] refreshAtGeohash:there completion:^(NSDictionary *r) {
			work(^{
				[[FGCore shared] refreshAtGeohash:nil completion:^(NSDictionary *r2) {
					FGHondurasActive = NO;
					if (home.length) [FGAPI updateLocation:home];
					if (then) then();
				}];
			});
		}];
	}];
}

@end
