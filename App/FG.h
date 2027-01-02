// Free Grind Retro — shared declarations.
// Native UIKit client (iOS 12+) on top of fgcore (grindr crate, Open Grind).
#import <UIKit/UIKit.h>
#import <CoreLocation/CoreLocation.h>
#import <UserNotifications/UserNotifications.h>

// User-facing text: the English string is the key; translations live in
// Resources/<lang>.lproj/Localizable.strings (en fr de es it pt ru zh-Hans).
// The language is the one chosen in Me, else the iPhone's, else English.
#define L(s) FGLocalized(s)

NS_ASSUME_NONNULL_BEGIN

NSString *FGLocalized(NSString *key);

typedef void (^FGJSONBlock)(id _Nullable json, NSInteger status, NSError *_Nullable error);
typedef void (^FGDoneBlock)(NSError *_Nullable error);

static const NSUInteger FGMaxPhotos = 10;           // photos sent at once

extern NSString *const FGWSEventNotification;      // userInfo: type, payload
extern NSString *const FGSignedOutNotification;
extern NSString *const FGInboxChangedNotification;
extern NSString *const FGUnreadMayHaveChangedNotification;
extern NSString *const FGUnreadChangedNotification;
extern NSString *const FGFavoriteChangedNotification;   // userInfo: profileId, on           // the number of unread messages was updated   // a chat was read: count again
extern NSString *const FGAlbumsChangedNotification;
extern NSString *const FGSentTapsChangedNotification;   // the taps I sent were updated   // a shared album expired, was revoked or removed

#pragma mark - Theme

CGFloat FGLuma(UIColor *c);   // 0 black … 1 white

@interface FGTheme : NSObject
// Two palettes: dark (yellow) and light (orange). "auto" follows iOS 13+.
// "custom": a background and a button colour chosen by the person; the rest
// (cards, borders, text) is worked out from them.
+ (NSString *)mode;                   // dark, light, auto
+ (UIColor *)customColor:(NSString *)which;          // "dark.background", "light.accent", "dark.received"…
+ (BOOL)isCustom:(NSString *)side;                    // the dark or light palette was changed
+ (void)setCustomColor:(nullable UIColor *)color for:(NSString *)which;   // nil: back to the default
+ (void)setMode:(NSString *)mode;
+ (BOOL)refresh;                      // works out the palette again; YES if it changed
+ (BOOL)light;
+ (UIBarStyle)barStyle;
+ (UIKeyboardAppearance)keyboard;
+ (UIColor *)background;
+ (BOOL)chatPattern;                  // conversations on a textured background (Me › Theme), on by default
+ (void)setChatPattern:(BOOL)on;
+ (UIColor *)chatBackground;          // the background colour, with the pattern in that same colour
+ (UIColor *)surface;
+ (UIColor *)surface2;
+ (UIColor *)border;
+ (UIColor *)text;
+ (UIColor *)muted;
+ (UIColor *)accent;
+ (UIColor *)accentText;
+ (UIColor *)accentFill;       // big buttons
+ (UIColor *)accentFillText;
+ (UIColor *)received;          // bubbles of the other person
+ (UIColor *)receivedText;
+ (UIColor *)online;
+ (UIColor *)danger;
+ (void)apply;
+ (UIButton *)primaryButton:(NSString *)title;
+ (UIButton *)secondaryButton:(NSString *)title;
+ (UITextField *)field:(NSString *)placeholder;
+ (UILabel *)label:(CGFloat)size weight:(UIFontWeight)weight color:(UIColor *)color;
@end

// Hue, saturation, brightness and opacity sliders, swatches and a hex field.
@interface FGColorPickerViewController : UIViewController
- (instancetype)initWithTitle:(NSString *)title color:(UIColor *)color done:(void (^)(UIColor *color))done;
+ (UIImage *)checker;
@end

#pragma mark - Controls

// Two thumbs on one line. At both ends: no limit.
@interface FGRangeSlider : UIControl
@property (nonatomic) NSInteger minimum, maximum, from, to;
@end

// The slider with its name, the values chosen and the two ends of the line.
@interface FGRangeView : UIView
- (instancetype)initWithTitle:(NSString *)title min:(NSInteger)min max:(NSInteger)max from:(NSInteger)from to:(NSInteger)to show:(NSString *(^)(NSInteger value))show;   // from, to: 0 = not set
@property (nonatomic, readonly) NSInteger from, to;   // 0, 0 when nothing is limited
@property (nonatomic, copy, nullable) void (^onDone)(NSInteger from, NSInteger to);   // the finger is lifted
@property (nonatomic, copy, nullable) void (^onMove)(void);
- (void)clear;                                         // no limit any more
@end

@interface FGRangeViewController : UIViewController
- (instancetype)initWithTitle:(NSString *)title range:(FGRangeView *)range;
@end

// Two or three choices in pills: the one shown is filled with the main colour.
@interface FGPills : UIControl
- (instancetype)initWithItems:(NSArray<NSString *> *)names;
@property (nonatomic) NSInteger selectedSegmentIndex;
@end

// Buttons of a title bar, close together and always the same size: left to
// itself, the navigation bar shrinks its icons when it is short of room.
@interface FGBar : NSObject
+ (UIButton *)button:(NSString *)icon label:(NSString *)label target:(id)target action:(SEL)action;
+ (UIBarButtonItem *)left:(NSArray<UIButton *> *)buttons;
+ (UIBarButtonItem *)right:(NSArray<UIButton *> *)buttons;
@end

@interface FGRoundButton : UIButton
+ (instancetype)icon:(NSString *)icon color:(UIColor *)color symbol:(UIColor *)symbol label:(NSString *)label;
@end

@interface UILabel (FGLongText)
- (void)fg_justify;   // a text of several lines, straight on both sides
@end

#pragma mark - Utilities

@interface FGUtil : NSObject
+ (NSString *)geohashForLatitude:(double)lat longitude:(double)lon precision:(NSInteger)precision;
+ (CLLocationCoordinate2D)coordinateForGeohash:(NSString *)geohash;
// 12-character geohash snapped to a 0.001° grid, as Open Grind sends it.
+ (NSString *)coarseGeohash:(NSString *)geohash;
+ (NSString *)distanceText:(nullable NSNumber *)meters;
+ (NSString *)agoText:(nullable NSNumber *)timestampMs;
+ (BOOL)isOnline:(nullable NSNumber *)onlineUntilMs;
+ (NSString *)uuid;
+ (NSString *)jsonString:(id)object;
+ (nullable id)parseJSON:(NSString *)text;
+ (NSString *)thumbURL:(NSString *)mediaHash;
+ (NSString *)fullURL:(NSString *)mediaHash;
+ (void)alert:(UIViewController *)vc title:(NSString *)title message:(nullable NSString *)message;
+ (nullable id)value:(id)object path:(NSString *)keyPath;
+ (NSString *)str:(nullable id)value;
@end

// Values read from Grindr's answers, whatever their type: a field that turns
// out to be an object instead of a number must not crash the app.
static inline long long FGInt(id _Nullable v) { return [v isKindOfClass:[NSNumber class]] || [v isKindOfClass:[NSString class]] ? [v longLongValue] : 0; }
static inline double FGDbl(id _Nullable v) { return [v isKindOfClass:[NSNumber class]] || [v isKindOfClass:[NSString class]] ? [v doubleValue] : 0; }
static inline BOOL FGFlag(id _Nullable v) { return [v isKindOfClass:[NSNumber class]] || [v isKindOfClass:[NSString class]] ? [v boolValue] : NO; }
// The dictionaries of a list; an empty list for anything else.
NSArray<NSDictionary *> *FGDicts(id _Nullable list);
// contentCount is {imageCount, videoCount} on shared albums, a number elsewhere.
NSInteger FGAlbumCount(id _Nullable contentCount);

#pragma mark - Core bridge

@interface FGCore : NSObject
+ (instancetype)shared;
@property (nonatomic, readonly) BOOL hasSession;
+ (void)rememberAccount:(NSString *)method email:(nullable NSString *)email;
@property (nonatomic, readonly) BOOL wsConnected;
@property (nonatomic, readonly, copy) NSString *profileId;
- (void)start;
- (void)signInEmail:(NSString *)email password:(NSString *)password completion:(void (^)(NSDictionary *result))completion;
- (void)signInProvider:(NSString *)provider token:(NSString *)token completion:(void (^)(NSDictionary *result))completion;
- (void)signOut;
// Refreshes the session with an optional geohash. Called by FGHonduras when
// the Honduras entitlement toggle is on; noop-safe otherwise.
- (void)refreshAtGeohash:(nullable NSString *)geohash completion:(nullable void (^)(NSDictionary *result))completion;
// Opening the same account on another iPhone.
- (nullable NSDictionary *)exportSession;
- (void)importSession:(NSDictionary *)session completion:(void (^)(NSDictionary *result))completion;
- (void)request:(NSString *)method path:(NSString *)path body:(nullable id)body completion:(FGJSONBlock)completion;
// Without the session (signed out).
- (void)publicRequest:(NSString *)method path:(NSString *)path body:(nullable id)body completion:(FGJSONBlock)completion;
- (void)upload:(NSString *)path method:(NSString *)method contentType:(NSString *)type data:(NSData *)data signed:(BOOL)sign completion:(FGJSONBlock)completion;
- (void)fetchMedia:(NSString *)url video:(BOOL)video completion:(void (^)(NSData *_Nullable data))completion;
- (BOOL)sendCommand:(NSString *)type ref:(NSString *)ref payload:(id)payload;
- (void)setActive:(BOOL)active;
- (NSDictionary *)versions;
@end

#pragma mark - Shared pieces (FGKit.m)

@interface FGLanguage : NSObject
+ (NSArray<NSArray<NSString *> *> *)all;   // code, name
+ (NSString *)current;                     // "" = follow the iPhone
+ (void)setCurrent:(NSString *)code;
+ (NSString *)currentName;
+ (NSString *)code;                        // language in use
@end

// Row with a square picture (always 56 pt), title, detail, unread badge and an
// optional square photo on the right. The picture has its own tap.
@interface FGRowCell : UITableViewCell
@property (nonatomic, strong, readonly) UIImageView *picture;
@property (nonatomic, strong, readonly) UIView *online;
@property (nonatomic) BOOL favorite;       // star at the top left of the picture
@property (nonatomic) BOOL rightNow;       // splash at the top right
- (void)showOnline:(BOOL)online visiting:(BOOL)visiting;   // green dot, or a plane (gray offline)
@property (nonatomic, strong, readonly) UILabel *title;
@property (nonatomic, strong, readonly) UILabel *detail;
@property (nonatomic, strong, readonly) UILabel *badge;
@property (nonatomic, strong, readonly) UIImageView *media;
@property (nonatomic, copy, nullable) void (^onPicture)(void);
@property (nonatomic, copy, nullable) void (^onMedia)(void);
+ (instancetype)dequeue:(UITableView *)table;
+ (CGFloat)heightForDetail:(NSString *)detail width:(CGFloat)width media:(BOOL)media;
@end

// Horizontal bar of filters: {icon, title, on, label}.
@interface FGChipBar : UIView
@property (nonatomic, copy) NSArray<NSDictionary *> *chips;
@property (nonatomic, copy, nullable) void (^onTap)(NSInteger index);
@end

@interface FGActions : NSObject
+ (void)openChat:(nullable UINavigationController *)nav profile:(NSString *)profileId name:(nullable NSString *)name;
+ (void)openProfile:(nullable UINavigationController *)nav profile:(NSString *)profileId;
+ (void)present:(UIAlertController *)alert from:(UIViewController *)vc;
+ (void)confirm:(NSString *)title message:(nullable NSString *)message button:(NSString *)button from:(UIViewController *)vc action:(void (^)(void))action;
+ (void)block:(NSString *)profileId name:(nullable NSString *)name from:(UIViewController *)vc done:(nullable void (^)(void))done;
+ (void)hide:(NSString *)profileId name:(nullable NSString *)name from:(UIViewController *)vc;
+ (void)report:(NSString *)profileId from:(UIViewController *)vc;
+ (void)report:(NSString *)profileId name:(nullable NSString *)name from:(UIViewController *)vc inChat:(BOOL)inChat;   // in steps
@end

// What the lists do not all say about a person, learnt from the others.
@interface FGPeople : NSObject
// When an account was made, guessed from its number (ids grow with time). nil if unknown.
+ (nullable NSDate *)createdEstimate:(NSString *)profileId;
+ (void)learn:(NSArray<NSDictionary *> *)profiles;
+ (BOOL)visiting:(NSString *)profileId;
+ (BOOL)favorite:(NSString *)profileId;
+ (BOOL)rightNow:(NSString *)profileId;
+ (nullable NSNumber *)knownFavorite:(NSString *)profileId;   // nil: not seen yet
// Whether an answer of Grindr says that this person is in Right Now; nil when it does not say.
+ (nullable NSNumber *)rightNowIn:(NSDictionary *)answer;
+ (void)forget;
+ (void)setFavorite:(BOOL)favorite of:(NSString *)profileId;
+ (UIImage *)planeOnline:(BOOL)online;
@end

// Taps I sent. Grindr allows one tap per person every 24 hours and answers
// 425 before that; until then the tap stays lit, as in Grindr.
@interface FGSentTaps : NSObject
+ (void)refresh;                                        // GET /v1/interactions/taps/sent
+ (NSInteger)typeTo:(NSString *)profileId;              // -1: no tap running
+ (nullable NSDate *)expiryTo:(NSString *)profileId;    // nil: no tap running
+ (void)sent:(NSInteger)tapType to:(NSString *)profileId;
+ (void)forget;
@end

@interface FGPhrases : NSObject
+ (NSArray<NSString *> *)all;
+ (void)save:(NSArray<NSString *> *)list;
+ (void)add:(NSString *)phrase;
+ (void)used:(NSString *)phrase;
+ (NSInteger)uses:(NSString *)phrase;
// Two-way, through the phrases Grindr keeps on the account (seen in its own app too):
// both lists joined; a phrase deleted here is deleted there.
+ (void)sync;
+ (void)syncIfDue;   // at most every 10 minutes
@end

@interface FGPhrasesViewController : UITableViewController
@end

// From a chat: the phrases at the bottom of the screen, the explanation and
// the order above them; the chat stays visible over the rest.
@interface FGReportViewController : UITableViewController
@property (nonatomic, copy) NSString *profileId;
@property (nonatomic, copy, nullable) NSString *name;
@property (nonatomic) BOOL inChat;   // "Messages" ticked already
@end

@interface FGPhraseSheet : UIViewController
@property (nonatomic, copy, nullable) void (^onPick)(NSString *phrase);
@property (nonatomic, copy, nullable) void (^onManage)(void);
@end

@interface FGLibraryPicker : UICollectionViewController
+ (void)presentFrom:(UIViewController *)vc limit:(NSInteger)limit completion:(void (^)(NSArray<NSData *> *jpegs))completion;
@end

@interface FGSystemSignIn : NSObject
+ (instancetype)shared;
// provider: google or facebook. error "" = cancelled.
- (void)signIn:(NSString *)provider completion:(void (^)(NSArray<NSString *> *_Nullable tokens, NSString *_Nullable error))completion;
@end

@interface FGTransferViewController : UIViewController
@end

@interface FGScanViewController : UIViewController
@property (nonatomic, copy, nullable) void (^onResult)(NSDictionary *result);
@end

@interface FGCalls : NSObject
+ (void)start;
+ (void)call:(NSString *)profileId name:(nullable NSString *)name from:(UIViewController *)vc;
@end

@interface FGCallViewController : UIViewController
// channel: of an incoming call; nil to call.
- (instancetype)initWithProfile:(NSString *)profileId name:(nullable NSString *)name channel:(nullable NSString *)channel;
@end

@interface FGJournalViewController : UITableViewController
@end

@interface FGJournal : NSObject
+ (NSString *)report;                      // the lines, with the versions of the app and of iOS
+ (void)record:(NSString *)type payload:(nullable id)payload;
+ (BOOL)expects:(NSInteger)status path:(NSString *)path;   // an answer that is no trouble
+ (void)startOver;                         // emptied by a new version
+ (NSArray<NSString *> *)lines;
+ (void)clear;
@end

#pragma mark - Images

@interface FGImageLoader : NSObject
+ (instancetype)shared;
- (void)load:(NSString *)url completion:(void (^)(UIImage *_Nullable image))completion;
- (void)loadData:(NSString *)url completion:(void (^)(NSData *_Nullable data))completion;
- (void)clearMemory;
@end

@interface UIImageView (FGLoad)
- (void)fg_setURL:(nullable NSString *)url placeholder:(nullable UIImage *)placeholder;
@end

#pragma mark - Location

@interface FGLocation : NSObject <CLLocationManagerDelegate>
+ (instancetype)shared;
@property (nonatomic, readonly, nullable) NSString *geohash;
@property (nonatomic) BOOL manual;                 // manual location chosen in settings
- (void)refresh:(nullable void (^)(NSString *_Nullable geohash))completion;
- (void)setManualLatitude:(double)lat longitude:(double)lon name:(NSString *)name;
- (void)clearManual;
- (nullable NSString *)manualName;
@end

#pragma mark - API

@interface FGAPI : NSObject
+ (void)updateLocation:(NSString *)geohash;
+ (void)updateLocation:(NSString *)geohash completion:(nullable FGJSONBlock)completion;
+ (NSInteger)foreignCascades;   // grid queries of our own so far (see FGServices.m)
+ (void)cascadePage:(NSInteger)page filters:(NSDictionary *)filters completion:(FGJSONBlock)completion;
+ (void)profile:(NSString *)profileId completion:(FGJSONBlock)completion;
+ (void)recordView:(NSString *)profileId;
+ (void)myProfile:(FGJSONBlock)completion;
+ (void)patchMyProfile:(NSDictionary *)patch completion:(FGJSONBlock)completion;
+ (void)inboxPage:(NSInteger)page completion:(FGJSONBlock)completion;
+ (void)inboxPage:(NSInteger)page filters:(nullable NSDictionary *)filters completion:(FGJSONBlock)completion;
+ (void)profiles:(NSArray *)profileIds completion:(FGJSONBlock)completion;
+ (void)drawer:(FGJSONBlock)completion;
+ (void)drawerFor:(NSString *)conversationId completion:(FGJSONBlock)completion;   // "used": sent in this conversation
+ (void)saveToDrawer:(NSNumber *)mediaId completion:(FGJSONBlock)completion;
+ (void)deleteFromDrawer:(NSNumber *)mediaId completion:(FGJSONBlock)completion;
+ (void)hidden:(FGJSONBlock)completion;
+ (void)hide:(NSString *)profileId on:(BOOL)on completion:(FGJSONBlock)completion;
+ (void)genders:(FGJSONBlock)completion;
+ (void)messages:(NSString *)conversationId pageKey:(nullable NSString *)pageKey completion:(FGJSONBlock)completion;
+ (void)markRead:(NSString *)conversationId messageId:(nullable NSString *)messageId;
+ (void)translate:(NSString *)conversationId messageId:(NSString *)messageId to:(NSString *)language completion:(FGJSONBlock)completion;
+ (void)sendMessage:(NSDictionary *)message to:(NSString *)profileId completion:(FGJSONBlock)completion;
+ (void)deleteConversation:(NSString *)conversationId completion:(FGJSONBlock)completion;
+ (void)pinConversation:(NSString *)conversationId pinned:(BOOL)pinned completion:(FGJSONBlock)completion;
+ (void)muteConversation:(NSString *)conversationId muted:(BOOL)muted completion:(FGJSONBlock)completion;
+ (void)unsendMessage:(NSString *)conversationId messageId:(NSString *)messageId completion:(FGJSONBlock)completion;
+ (void)deleteMessage:(NSString *)conversationId messageId:(NSString *)messageId completion:(FGJSONBlock)completion;
+ (void)react:(NSString *)conversationId messageId:(NSString *)messageId completion:(FGJSONBlock)completion;
+ (void)uploadChatImage:(NSData *)jpeg completion:(FGJSONBlock)completion;
+ (void)taps:(FGJSONBlock)completion;
+ (void)sendTap:(NSString *)profileId type:(NSInteger)tapType completion:(FGJSONBlock)completion;
+ (void)sentTaps:(FGJSONBlock)completion;
+ (void)rightNowPostOf:(NSString *)profileId completion:(FGJSONBlock)completion;
+ (void)savedPhrases:(FGJSONBlock)completion;
+ (void)addSavedPhrase:(NSString *)text completion:(nullable FGJSONBlock)completion;
+ (void)deleteSavedPhrase:(NSString *)phraseId;
+ (void)views:(FGJSONBlock)completion;
+ (void)favorite:(NSString *)profileId on:(BOOL)on completion:(FGJSONBlock)completion;
// Distant profiles (free accounts): unlocked through a filtered grid, then tried again.
+ (BOOL)refusedForDistance:(nullable id)json status:(NSInteger)status;
+ (NSString *)outOfReachMessage;
+ (void)unlockProfile:(NSString *)profileId done:(void (^)(BOOL unlocked))done;
+ (void)block:(NSString *)profileId on:(BOOL)on completion:(FGJSONBlock)completion;
+ (void)blocks:(FGJSONBlock)completion;
// {notes, phoneNumber} of a favorite, kept by Grindr; nil when there is none.
+ (void)note:(NSString *)profileId completion:(void (^)(NSDictionary *_Nullable note, NSError *_Nullable error))completion;
+ (void)setNote:(NSString *)profileId text:(NSString *)text phone:(NSString *)phone completion:(FGJSONBlock)completion;
+ (void)unblockAll:(FGJSONBlock)completion;
+ (void)unhideAll:(FGJSONBlock)completion;
// Home and travel status: OFF, ON or AUTO.
+ (void)home:(FGJSONBlock)completion;
+ (void)setHomeLatitude:(double)lat longitude:(double)lon completion:(FGJSONBlock)completion;
+ (void)travelStatus:(FGJSONBlock)completion;
+ (void)setTravelStatus:(NSString *)status completion:(FGJSONBlock)completion;
+ (void)report:(NSString *)profileId reason:(NSString *)reason comment:(NSString *)comment locations:(NSArray<NSString *> *)locations completion:(FGJSONBlock)completion;
+ (void)report:(NSString *)profileId reason:(NSString *)reason comment:(NSString *)comment completion:(FGJSONBlock)completion;
+ (void)sharedAlbumsOf:(NSString *)profileId completion:(FGJSONBlock)completion;
+ (void)albumsSharedWithMe:(FGJSONBlock)completion;
+ (void)message:(NSString *)messageId in:(NSString *)conversationId completion:(FGJSONBlock)completion;
+ (void)receivedPhotos:(NSString *)conversationId completion:(FGJSONBlock)completion;
+ (void)removeShareFromMe:(NSString *)albumId completion:(FGJSONBlock)completion;
+ (void)openAlbum:(NSString *)albumId completion:(FGJSONBlock)completion;
+ (void)myAlbums:(FGJSONBlock)completion;
+ (void)createAlbum:(NSString *)name completion:(FGJSONBlock)completion;
+ (void)renameAlbum:(NSString *)albumId name:(NSString *)name completion:(FGJSONBlock)completion;
+ (void)deleteAlbum:(NSString *)albumId completion:(FGJSONBlock)completion;
+ (void)deleteAlbumContent:(NSString *)albumId contentId:(NSString *)contentId completion:(FGJSONBlock)completion;
+ (void)addImage:(NSData *)jpeg toAlbum:(NSString *)albumId completion:(FGJSONBlock)completion;
// expiration: INDEFINITE, ONCE, TEN_MINUTES, ONE_HOUR, ONE_DAY
+ (void)shareAlbum:(NSString *)albumId with:(NSString *)profileId expiration:(NSString *)expiration completion:(FGJSONBlock)completion;
+ (void)unshareAlbum:(NSString *)albumId with:(NSString *)profileId completion:(FGJSONBlock)completion;
+ (void)uploadProfilePhoto:(NSData *)jpeg completion:(FGJSONBlock)completion;
+ (void)saveProfilePhotos:(NSArray<NSString *> *)hashes completion:(FGJSONBlock)completion;
+ (void)rightNowFeed:(NSDictionary *)filters completion:(FGJSONBlock)completion;
+ (void)activeRightNowPost:(FGJSONBlock)completion;
+ (void)rightNowEntitlements:(FGJSONBlock)completion;   // {type: UNLIMITED | GRANTED, count}
+ (void)createRightNowPost:(NSDictionary *)post completion:(FGJSONBlock)completion;
+ (void)updateRightNowPost:(NSString *)postId changes:(NSDictionary *)changes completion:(FGJSONBlock)completion;
+ (void)hideRightNowPost:(NSString *)postId hidden:(BOOL)hidden completion:(FGJSONBlock)completion;
+ (void)uploadRightNowPhoto:(NSData *)jpeg completion:(FGJSONBlock)completion;
+ (void)uploadVoice:(NSData *)aac length:(NSInteger)milliseconds completion:(FGJSONBlock)completion;
+ (void)deleteAccount:(FGJSONBlock)completion;
// The whole profile at once: the only way Grindr keeps the name and the text.
+ (void)replaceMyProfile:(NSDictionary *)profile completion:(FGJSONBlock)completion;
+ (void)trips:(FGJSONBlock)completion;
+ (void)addTrip:(NSDictionary *)trip completion:(FGJSONBlock)completion;
+ (void)removeTrip:(NSString *)tripId completion:(FGJSONBlock)completion;
+ (void)placesSearch:(NSString *)query completion:(FGJSONBlock)completion;
+ (void)settings:(FGJSONBlock)completion;
+ (void)putSettings:(NSDictionary *)settings completion:(FGJSONBlock)completion;
+ (void)changePassword:(NSString *)oldPassword to:(NSString *)newPassword completion:(FGJSONBlock)completion;
+ (void)changeEmail:(NSString *)newEmail password:(NSString *)password completion:(FGJSONBlock)completion;
+ (void)forgotPassword:(NSString *)email completion:(FGJSONBlock)completion;   // works signed out
@end

#pragma mark - Notifications (background fetch → local notifications)

@interface FGNotifier : NSObject
+ (instancetype)shared;
@property (nonatomic) BOOL enabled;
// Real time: keeps the app running in the background (silent audio session)
// so the WebSocket stays open and every message is notified at once.
@property (nonatomic) BOOL realtime;
- (void)enterBackground;
- (void)enterForeground;
- (void)enterForegroundAudio;              // after a voice message: back to the usual sound
- (void)rememberName:(NSString *)name forProfile:(NSString *)profileId;
- (void)rememberMuted:(BOOL)muted conversation:(NSString *)conversationId;
// Sound: @"" iOS's, @"freegrind" Free Grind's, @"none".
+ (NSArray<NSArray<NSString *> *> *)sounds;
+ (NSString *)soundName;
+ (void)inAppAlert;
- (void)clearAll;   // signed out: no notification nor number left                        // sound and vibration while the app is open, as chosen
+ (nullable UNNotificationSound *)sound;
+ (void)useSound:(NSString *)sound;        // stores it and plays it once
// App icon badge = unread messages + taps received since Interest was last opened.
- (void)setUnreadMessages:(NSInteger)count;
- (void)updateTaps:(NSArray *)taps;
- (void)markTapsSeen;
- (void)requestPermission;
- (void)backgroundFetch:(void (^)(UIBackgroundFetchResult result))completion;
- (void)resetBadge;
@end

#pragma mark - Honduras entitlement (optional, off by default)

// Opt-in: at unsend time, briefly refreshes the session with a Honduras
// geohash (Grindr grants paid-tier features to that region), sends the
// unsend, then refreshes back with no geohash. Mirrors Open Grind: the
// spoofing window is ~1 second, not persistent. Violates Grindr's Terms of
// Service; the account can be flagged if it already pays a subscription
// tied to another region.
// Messages on their way, kept on the phone until Grindr has them (see FGChat.m).
NSString *FGTimeLeft(double ms);   // 45 min, 5 h, 3 d
extern NSString *const FGOutboxChangedNotification;   // userInfo: conversation, ref, stored (when one left)
@interface FGOutbox : NSObject
+ (instancetype)shared;
- (NSArray<NSDictionary *> *)itemsFor:(NSString *)conversationId;   // oldest first; state: sending, waiting, failed
- (void)send:(NSDictionary *)item;   // ref, conversation, profile, type, body, preview?, quoted?, timestamp
- (void)retry:(NSString *)ref then:(nullable void (^)(void))then;
- (void)remove:(NSString *)ref;
- (void)resume;   // what waits for the network
- (void)watch;    // once, at launch
@end

@interface FGHonduras : NSObject
+ (instancetype)shared;
@property (nonatomic) BOOL enabled;                   // persisted in NSUserDefaults
+ (NSString *)geohash;                                // the Honduras geohash used
+ (BOOL)active;                                      // a Honduras session is on (send as a normal request)
// Refresh(Honduras) → run work → refresh(nil). `work` runs on the main thread
// after the first refresh completes; `then` runs on the main thread after the
// final refresh completes (or at once if the toggle is off: work is run
// straight away, then `then`).
- (void)wrap:(void (^)(void (^done)(void)))work then:(nullable void (^)(void))then;
@end

#pragma mark - Screens

@interface FGAppDelegate : UIResponder <UIApplicationDelegate>
@property (nonatomic, strong) UIWindow *window;
- (void)showMain;
- (void)showSignIn;
- (void)themeChanged:(BOOL)backToDisplay;
@end

@interface FGSignInViewController : UIViewController
@end

@interface FGWebAuthViewController : UIViewController
- (instancetype)initWithProvider:(NSString *)provider completion:(void (^)(NSString *_Nullable token, NSString *_Nullable error))completion;
@end

@interface FGGridViewController : UIViewController
@end

@interface FGProfileViewController : UIViewController
- (instancetype)initWithProfileId:(NSString *)profileId;
@property (nonatomic, copy, readonly) NSString *profileId;
@property (nonatomic) BOOL startBlocked;   // just blocked from the chat: the Blocked page, with Unblock
- (void)showBlocked;
@end

// The profiles of the grid, swiped from one to the next.
@interface FGProfilePager : UIViewController
+ (UIViewController *)openerFor:(NSString *)profileId among:(NSArray<NSDictionary *> *)people;
- (nullable FGProfileViewController *)shownPage;
@end

// Messages tab: conversations and albums shared with me.
@interface FGMessagesViewController : UIViewController
@end

@interface FGInboxViewController : UITableViewController
@property (nonatomic, copy, nullable) void (^onCount)(NSUInteger shown, BOOL more);   // after each filter
@property (nonatomic, copy, nullable) void (^onPicked)(NSUInteger picked);               // selection mode
@property (nonatomic, readonly) BOOL selecting;
- (void)toggleSelect;
@end

@interface FGSharedAlbumsViewController : UICollectionViewController
@property (nonatomic, copy, nullable) void (^onCount)(NSUInteger shown, BOOL more);
@property (nonatomic, copy, nullable) void (^onPicked)(NSUInteger picked);
- (void)toggleSelect;
@end

@interface FGChatViewController : UIViewController
@property (nonatomic, copy, readonly) NSString *profileId;
+ (nullable NSString *)openConversation;   // the one on screen
- (instancetype)initWithConversationId:(nullable NSString *)conversationId profileId:(NSString *)profileId name:(nullable NSString *)name;
@end

@interface FGInterestViewController : UITableViewController
@end

@interface FGRightNowViewController : UITableViewController
@end

@interface FGMeViewController : UITableViewController
// nil: the Me page; "account", "notifications" or "display": one of its submenus.
- (instancetype)initWithMenu:(nullable NSString *)menu;
@end

@interface FGEditProfileViewController : UITableViewController
@end

// The fields of a Grindr profile: names, choices and texts.
@interface FGProfileFields : NSObject
+ (NSArray<NSArray *> *)optionsFor:(NSString *)key;                 // value, label
+ (nullable NSString *)textOf:(nullable id)value key:(NSString *)key; // number or list of numbers -> names
+ (void)prepare:(nullable void (^)(void))done;                      // genders, pronouns and tags come from Grindr
+ (NSArray<NSArray<NSString *> *> *)linesFor:(NSDictionary *)profile; // section, name, text: what the profile shows
@end

@interface FGTripsViewController : UITableViewController
@end

@interface FGMyPhotosViewController : UICollectionViewController
@end

@interface FGAlbumsViewController : UITableViewController
// When shareTarget is set, picking an album shares it in that chat.
@property (nonatomic, copy, nullable) NSString *shareTarget;
@property (nonatomic, copy, nullable) void (^onShared)(void);
@end

@interface FGAlbumViewController : UICollectionViewController
- (instancetype)initWithAlbumId:(NSString *)albumId title:(nullable NSString *)title mine:(BOOL)mine;
// Someone else's album: shortcuts to the conversation and the profile.
@property (nonatomic, copy, nullable) NSString *ownerId;
@property (nonatomic, copy, nullable) NSString *ownerName;
// An ephemeral album (ExpiringAlbum, or a share with an end): said on screen, kept on the iPhone until then.
@property (nonatomic) BOOL ephemeral;
@property (nonatomic) double expires;   // ms since 1970, 0 unknown
@end

@interface FGBlockedViewController : UITableViewController
@end

// Map: tap or long-press to place a pin, then use it as your location;
// or go back to GPS. Saved places are kept for quick reuse.
@interface FGLocationViewController : UIViewController
// Set: chooses a place without moving there (home).
@property (nonatomic, copy, nullable) void (^onPick)(CLLocationCoordinate2D place, NSString *name);
@property (nonatomic, copy, nullable) void (^onChange)(void);
@end

@interface FGFiltersViewController : UITableViewController
@property (nonatomic, copy) void (^onChange)(void);
@property (nonatomic) BOOL inbox;           // the filters of Messages instead of the grid
+ (NSDictionary *)currentFilters;          // cascade query parameters
+ (NSDictionary *)active:(NSDictionary *)filters;   // only what filters something
+ (NSMutableDictionary *)stored;            // raw stored filters
+ (void)store:(NSDictionary *)filters;
+ (NSArray *)lists;                         // key, title, options (value, label)
@end

// Multi-choice list (genders, positions, tribes…).
@interface FGChecklistViewController : UITableViewController
@property (nonatomic) NSInteger limit;              // most choices; 0 = any number, 1 = the new one replaces the old
@property (nonatomic, copy, nullable) NSString *note;
- (instancetype)initWithTitle:(NSString *)title options:(NSArray<NSArray *> *)options selected:(NSArray *)selected
	onChange:(void (^)(NSArray *selected))onChange;
@end

// Command center, as in Open Grind: #ID profile, ?filters, /screen, @geohash.
@interface FGTerminalViewController : UIViewController
@end

// "Private photos": Grindr's chat media drawer, synced with the account.
// In picker mode, tapping a photo sends it in the chat.
@interface FGPrivatePhotosViewController : UICollectionViewController
@property (nonatomic, copy, nullable) void (^onPick)(NSArray<NSDictionary *> *media, BOOL viewOnce);
// From a chat: that conversation's drawer, where Grindr marks the photos already sent in it.
@property (nonatomic, copy, nullable) NSString *conversationId;
@end

@interface FGHiddenViewController : UITableViewController
@end

@interface FGDisplaySettingsViewController : UITableViewController
@end

// Phosphor icons kept as pictures (no SF Symbols on iOS 12).
@interface FGIcons : NSObject
+ (UIImage *)named:(NSString *)name;
+ (UIImage *)named:(NSString *)name color:(UIColor *)color;
+ (NSAttributedString *)text:(NSString *)name color:(UIColor *)color font:(UIFont *)font;   // inside a text
+ (UIImage *)pin;                          // location
+ (UIImage *)sliders;
+ (UIImage *)terminal;
+ (UIImage *)up;
+ (UIImage *)bubble;
+ (UIImage *)person;
+ (UIImage *)pushpin:(BOOL)crossed;
+ (UIImage *)bell:(BOOL)crossed;
+ (UIImage *)trash;
+ (UIImage *)star:(BOOL)filled;
+ (UIImage *)dot:(UIColor *)color;
+ (UIImage *)hiddenPhoto;
+ (UIImage *)noPhoto;   // a silhouette for profiles without a photo
+ (UIImage *)jet:(nullable UIColor *)color;   // Right Now
+ (UIImage *)envelope:(UIColor *)color;   // unread
+ (UIImage *)checks:(UIColor *)color;     // read by the other person
+ (UIImage *)house:(UIColor *)color;      // can host
+ (UIImage *)slidersColored:(UIColor *)color;
+ (UIColor *)rightNowColor;
+ (UIColor *)readColor;
@end

// Optional app lock (Touch ID / passcode) when the app comes back.
@interface FGAppLock : NSObject
+ (BOOL)enabled;
+ (void)setEnabled:(BOOL)enabled;
+ (void)lockIfNeeded:(UIWindow *)window;
@end

@interface FGAccountSettingsViewController : UITableViewController
@end

@interface FGRightNowComposer : UITableViewController
@property (nonatomic, copy, nullable) void (^onDone)(void);
@end

// Chat extras: each calls back with an outbound message {type, body}.
@interface FGGifPicker : UIViewController
- (instancetype)initWithCompletion:(void (^)(NSDictionary *message))completion;
@end

@interface FGGaymojiPicker : UICollectionViewController
- (instancetype)initWithCompletion:(void (^)(NSDictionary *message))completion;
@end

@interface FGVoiceRecorder : UIViewController
- (instancetype)initWithCompletion:(void (^)(NSData *m4a, NSInteger durationMs))completion;
@end

@interface FGAppIconViewController : UICollectionViewController
+ (NSString *)currentName;
@end

// Change the password or the email of the Grindr account.
@interface FGCredentialsViewController : UITableViewController
- (instancetype)initForEmail:(BOOL)email;
@end

// Private note on a favorite, kept by Grindr.
@interface FGNoteViewController : UIViewController
- (instancetype)initWithProfileId:(NSString *)profileId name:(nullable NSString *)name;
@property (nonatomic, copy, nullable) void (^onSaved)(NSDictionary *note);
@end

// Photos received in a conversation, and the albums that person shares.
@interface FGReceivedPhotosViewController : UICollectionViewController
- (instancetype)initWithConversationId:(NSString *)conversationId profileId:(NSString *)profileId name:(nullable NSString *)name;
@end

// Opens at once with a spinner, then plays the file that load gives (nil: failed).
@interface FGVideoViewer : UIViewController
- (instancetype)initWithLoader:(void (^)(void (^done)(NSURL *_Nullable file)))loader allowShare:(BOOL)allowShare;
@end

// New versions on GitHub (Me › Check for updates, and once a day by itself unless turned off).
@interface FGUpdates : NSObject
+ (void)checkFrom:(UIViewController *)vc;              // by hand: says when up to date
+ (void)autoFrom:(UIViewController *)vc;               // at opening: offers a version once
+ (void)backgroundCheck:(void (^)(void))done;          // background fetch: a notification
@end

// Places: opened in the maps app chosen in Me, Google Maps first.
@interface FGMaps : NSObject
+ (NSArray<NSArray<NSString *> *> *)choices;   // key, name
+ (NSString *)choiceName;
+ (void)choose:(NSString *)key;
+ (void)open:(CLLocationCoordinate2D)place name:(nullable NSString *)name from:(UIViewController *)vc;
@end

// Sounds of the app: iOS's own (read from the system, nothing copied) and Free Grind's.
// role: "sent", "received", "ring".
@interface FGSounds : NSObject
+ (NSArray<NSArray<NSString *> *> *)choicesFor:(NSString *)role;   // key, name
+ (NSString *)nameFor:(NSString *)role;
+ (void)choose:(NSString *)key for:(NSString *)role;
+ (void)play:(NSString *)role;          // short sounds, if "Sound in the app" is on
+ (void)stopPreview;
+ (void)preview:(NSString *)key;
+ (nullable NSURL *)urlFor:(NSString *)key;
@end

@interface FGSoundPickerViewController : UITableViewController
- (instancetype)initWithRole:(NSString *)role;
@end

@interface FGPhotoViewer : UIViewController
- (instancetype)initWithImage:(UIImage *)image;   // shown only, never saved
// allowSave: only for photos the sender did not limit (no view-once, no album).
- (instancetype)initWithURLs:(NSArray<NSString *> *)urls index:(NSInteger)index allowSave:(BOOL)allowSave;
// Asked near the first photo: gives the older ones, to put before it (nil when there are none left).
@property (nonatomic, copy, nullable) void (^older)(void (^found)(NSArray<NSString *> *_Nullable urls));
// Same order as the URLs, empty for a photo: that page is a video, its picture then the player.
@property (nonatomic, copy, nullable) NSArray<NSString *> *videos;
@end

NS_ASSUME_NONNULL_END
