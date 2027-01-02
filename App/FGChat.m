#import "FG.h"
#import <Photos/Photos.h>
#import <AVKit/AVKit.h>

static NSString *const FGState = @"fgState";   // on messages on their way (FGOutbox): "sending", "waiting" or "failed"

#pragma mark - Message cell

@interface FGMessageCell : UITableViewCell
@property (nonatomic, strong) UIView *bubble;
@property (nonatomic, strong) UILabel *body;
@property (nonatomic, strong) UIImageView *photo;
@property (nonatomic, strong) UILabel *time;
@property (nonatomic, strong) UILabel *day;       // date above the first message of a day
@property (nonatomic, strong) UILabel *quote;     // the message this one answers
@property (nonatomic, strong) UIView *quoteBar;
// Voice message
@property (nonatomic, strong) UIImageView *playIcon;
@property (nonatomic, strong) UIProgressView *playBar;
@property (nonatomic, strong) UILabel *playTime;
@end

@implementation FGMessageCell

- (instancetype)initWithStyle:(UITableViewCellStyle)style reuseIdentifier:(NSString *)reuseIdentifier {
	if ((self = [super initWithStyle:style reuseIdentifier:reuseIdentifier])) {
		self.backgroundColor = [UIColor clearColor];
		self.selectionStyle = UITableViewCellSelectionStyleNone;
		_bubble = [UIView new];
		_bubble.layer.cornerRadius = 16;
		_bubble.clipsToBounds = YES;
		[self.contentView addSubview:_bubble];
		_photo = [UIImageView new];
		_photo.contentMode = UIViewContentModeScaleAspectFill;
		_photo.clipsToBounds = YES;
		[_bubble addSubview:_photo];
		_body = [UILabel new];
		[_body fg_justify];
		_body.font = [UIFont systemFontOfSize:16];
		[_bubble addSubview:_body];
		_time = [UILabel new];
		_time.font = [UIFont systemFontOfSize:10];
		_time.textColor = [FGTheme muted];
		[self.contentView addSubview:_time];
		_day = [UILabel new];
		_day.font = [UIFont systemFontOfSize:12 weight:UIFontWeightMedium];
		_day.textColor = [FGTheme muted];
		_day.textAlignment = NSTextAlignmentCenter;
		[self.contentView addSubview:_day];
		_quote = [UILabel new];
		_quote.numberOfLines = 2;
		_quote.font = [UIFont systemFontOfSize:13];
		[_bubble addSubview:_quote];
		_playIcon = [UIImageView new];
		_playIcon.contentMode = UIViewContentModeCenter;
		[_bubble addSubview:_playIcon];
		_playBar = [[UIProgressView alloc] initWithProgressViewStyle:UIProgressViewStyleDefault];
		[_bubble addSubview:_playBar];
		_playTime = [UILabel new];
		_playTime.font = [UIFont monospacedDigitSystemFontOfSize:12 weight:UIFontWeightRegular];
		_playTime.textAlignment = NSTextAlignmentRight;
		[_bubble addSubview:_playTime];
		_quoteBar = [UIView new];
		_quoteBar.layer.cornerRadius = 1.5;
		[_bubble addSubview:_quoteBar];
	}
	return self;
}

@end

#pragma mark - Chat

@interface FGChatViewController () <UITableViewDataSource, UITableViewDelegate, UITextViewDelegate, UIGestureRecognizerDelegate>
@property (nonatomic, copy) NSString *conversationId;
@property (nonatomic, copy) NSString *profileId;
@property (nonatomic, copy) NSString *name;
@property (nonatomic, strong) NSMutableArray<NSDictionary *> *messages;   // oldest first
@property (nonatomic, strong) NSMutableSet<NSString *> *settled;   // messages on their way already replaced by what Grindr kept
// When each album shared here stops being shared (ms, 0: permanent), from Grindr's list of the
// albums this person shares with me: the message's own date is not that.
@property (nonatomic, strong) NSMutableDictionary<NSString *, NSNumber *> *albumEnds;
@property (nonatomic) BOOL sharesAsked;
@property (nonatomic) BOOL stayNext;   // the next reload keeps the place (back in the app, connection back)
@property (nonatomic, copy) NSString *myId;
@property (nonatomic, strong) UITableView *table;
@property (nonatomic, strong) UIView *composer;
@property (nonatomic, strong) UITextView *input;
@property (nonatomic, strong) NSLayoutConstraint *composerBottom;
@property (nonatomic, copy) NSString *pageKey;
@property (nonatomic) BOOL loadingOlder;
@property (nonatomic) BOOL noMore;
@property (nonatomic) double lastRead;                     // the other person read up to here (ms)
@property (nonatomic) BOOL theyType;
@property (nonatomic, strong) NSMutableDictionary<NSString *, NSString *> *translations;
@property (nonatomic, strong) UIDocumentInteractionController *doc;
// View-once photos already opened: in memory only, forgotten when this
// conversation is closed.
@property (nonatomic, strong) NSMutableDictionary<NSString *, UIImage *> *opened;
@property (nonatomic, strong) NSMutableDictionary<NSString *, NSString *> *onceURLs;   // view-once addresses given, while open
@property (nonatomic, strong) NSMutableSet<NSString *> *opening;
@property (nonatomic, strong, nullable) NSDictionary *replyingTo;
@property (nonatomic, strong) UIPanGestureRecognizer *swipe;
@property (nonatomic, strong) NSLayoutConstraint *inputHeight;
@property (nonatomic, strong) UIButton *star;
@property (nonatomic) BOOL favorite;
@property (nonatomic, strong, nullable) UITableViewCell *swiped;
@property (nonatomic, strong) UIImageView *swipeArrow;
@property (nonatomic) BOOL swipeArmed;
@property (nonatomic, strong) UIView *replyBar;
@property (nonatomic, strong) UILabel *replyLabel;
@property (nonatomic, strong) NSLayoutConstraint *replyHeight;
@property (nonatomic, strong) UIView *headView;
@property (nonatomic, strong) UIImageView *headPicture;
@property (nonatomic, strong) UIImageView *headPlane;
@property (nonatomic, strong) UIButton *sendButton;
@property (nonatomic, strong) UILabel *headTitle;
@property (nonatomic, strong) UILabel *headState;
@property (nonatomic, strong) UIView *headDot;
@property (nonatomic, copy) NSString *busy;
@property (nonatomic, strong) NSDictionary *person;        // profile summary sent with the messages
@property (nonatomic, strong) NSDateFormatter *dayFormat;
@property (nonatomic, strong) NSDateFormatter *timeFormat;   // the exact time under each message, as the app's language writes it
@property (nonatomic, strong) AVAudioPlayer *voice;        // voice message being played
@property (nonatomic, copy) NSString *voiceId;
@property (nonatomic, strong) NSTimer *voiceTimer;
@property (nonatomic, strong) NSMutableDictionary<NSString *, NSData *> *voices;
@property (nonatomic, strong) NSTimer *readTimer;
@end

static __weak FGChatViewController *FGOpenChat;

@implementation FGChatViewController

- (instancetype)initWithConversationId:(NSString *)conversationId profileId:(NSString *)profileId name:(NSString *)name {
	if ((self = [super init])) {
		_profileId = [profileId copy];
		_name = [name copy];
		_myId = [FGCore shared].profileId;
		// Direct conversations are named "<lower id>:<higher id>".
		if (!conversationId.length && _myId.length) {
			long long a = _myId.longLongValue, b = profileId.longLongValue;
			conversationId = [NSString stringWithFormat:@"%lld:%lld", MIN(a, b), MAX(a, b)];
		}
		_conversationId = [conversationId copy];
		_messages = [NSMutableArray array];
		_translations = [NSMutableDictionary dictionary];
		_opened = [NSMutableDictionary dictionary];
		_onceURLs = [NSMutableDictionary dictionary];
		_opening = [NSMutableSet set];
		_dayFormat = [NSDateFormatter new];
		_dayFormat.locale = [NSLocale localeWithLocaleIdentifier:[FGLanguage code]];
		_dayFormat.dateStyle = NSDateFormatterMediumStyle;
		_dayFormat.timeStyle = NSDateFormatterNoStyle;
		_dayFormat.doesRelativeDateFormatting = YES;   // "Today", "Yesterday"
		_timeFormat = [NSDateFormatter new];
		_timeFormat.locale = [NSLocale localeWithLocaleIdentifier:[FGLanguage code]];
		_timeFormat.dateStyle = NSDateFormatterNoStyle;
		_timeFormat.timeStyle = NSDateFormatterShortStyle;   // 14:05, 2:05 PM…; the day is in the thread
		self.hidesBottomBarWhenPushed = YES;
	}
	return self;
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.view.backgroundColor = [FGTheme background];
	// Right against the back arrow.
	self.headView = [self header];
	self.navigationItem.leftBarButtonItem = [[UIBarButtonItem alloc] initWithCustomView:self.headView];
	self.navigationItem.leftItemsSupplementBackButton = YES;
	// Favourite, photos and albums, call, menu: four buttons of fixed width in
	// one group, so none is squeezed by the name.
	self.favorite = [FGPeople favorite:self.profileId];
	UIView *buttons = [[UIView alloc] initWithFrame:CGRectMake(0, 0, 4 * 34, 40)];
	[buttons.widthAnchor constraintEqualToConstant:4 * 34].active = YES;
	[buttons.heightAnchor constraintEqualToConstant:40].active = YES;
	NSArray *specs = @[@[@"star", @"Favorite", @"toggleFavorite"], @[@"images", @"Photos and albums", @"openMedia"],
		@[@"call", @"Video call", @"videoCall"], @[@"", @"More", @"menu"]];
	for (NSUInteger i = 0; i < specs.count; i++) {
		UIButton *b = [UIButton buttonWithType:UIButtonTypeSystem];
		b.frame = CGRectMake(i * 34, 0, 34, 40);
		if ([specs[i][0] length]) [b setImage:i == 0 ? [[FGIcons star:self.favorite] imageWithRenderingMode:UIImageRenderingModeAlwaysOriginal] : [FGIcons named:specs[i][0]] forState:UIControlStateNormal];
		else { [b setTitle:@"•••" forState:UIControlStateNormal]; b.titleLabel.font = [UIFont systemFontOfSize:15 weight:UIFontWeightBold]; }
		b.accessibilityLabel = L(specs[i][1]);
		[b addTarget:self action:NSSelectorFromString(specs[i][2]) forControlEvents:UIControlEventTouchUpInside];
		[buttons addSubview:b];
		if (i == 0) self.star = b;
	}
	self.navigationItem.rightBarButtonItem = [[UIBarButtonItem alloc] initWithCustomView:buttons];
	// Changed on the profile (or anywhere else): the star follows at once.
	[[NSNotificationCenter defaultCenter] addObserver:self selector:@selector(favoriteChanged:) name:FGFavoriteChangedNotification object:nil];
	[self refreshHeader];

	self.table = [UITableView new];
	self.table.translatesAutoresizingMaskIntoConstraints = NO;
	self.table.backgroundColor = [FGTheme background];
	// Textured, in the background's colour (Me › Theme); a view of its own so that it stays put while the messages scroll.
	self.table.backgroundView = [UIView new];
	self.table.backgroundView.backgroundColor = [FGTheme chatBackground];
	self.table.separatorStyle = UITableViewCellSeparatorStyleNone;
	self.table.dataSource = self;
	self.table.delegate = self;
	self.table.keyboardDismissMode = UIScrollViewKeyboardDismissModeInteractive;
	self.table.estimatedRowHeight = 60;
	[self.table registerClass:[FGMessageCell class] forCellReuseIdentifier:@"m"];
	[self.table addGestureRecognizer:[[UILongPressGestureRecognizer alloc] initWithTarget:self action:@selector(longPress:)]];
	// A message pulled to the right is answered, as in Messages and WhatsApp.
	self.swipe = [[UIPanGestureRecognizer alloc] initWithTarget:self action:@selector(swiped:)];
	self.swipe.delegate = self;
	[self.table addGestureRecognizer:self.swipe];
	self.swipeArrow = [[UIImageView alloc] initWithImage:[[FGIcons named:@"reply"] imageWithRenderingMode:UIImageRenderingModeAlwaysTemplate]];
	self.swipeArrow.tintColor = [FGTheme muted];
	self.swipeArrow.frame = CGRectMake(0, 0, 24, 24);
	self.swipeArrow.alpha = 0;
	// Two quick taps on a received message react to it.
	UITapGestureRecognizer *twice = [[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(doubleTapped:)];
	twice.numberOfTapsRequired = 2;
	twice.delaysTouchesBegan = YES;
	[self.table addGestureRecognizer:twice];
	[self.view addSubview:self.table];

	self.composer = [UIView new];
	self.composer.translatesAutoresizingMaskIntoConstraints = NO;
	self.composer.backgroundColor = [FGTheme surface];
	[self.view addSubview:self.composer];

	self.replyBar = [UIView new];
	self.replyBar.translatesAutoresizingMaskIntoConstraints = NO;
	self.replyBar.clipsToBounds = YES;
	[self.composer addSubview:self.replyBar];
	self.replyLabel = [FGTheme label:13 weight:UIFontWeightRegular color:[FGTheme muted]];
	[self.replyBar addSubview:self.replyLabel];
	UIButton *noReply = [UIButton buttonWithType:UIButtonTypeSystem];
	noReply.translatesAutoresizingMaskIntoConstraints = NO;
	[noReply setTitle:@"✕" forState:UIControlStateNormal];
	noReply.accessibilityLabel = L(@"Cancel");
	[noReply addTarget:self action:@selector(cancelReply) forControlEvents:UIControlEventTouchUpInside];
	[self.replyBar addSubview:noReply];
	self.replyHeight = [self.replyBar.heightAnchor constraintEqualToConstant:0];

	// Everything that can be sent, in one row above the text.
	UIStackView *tools = [UIStackView new];
	tools.translatesAutoresizingMaskIntoConstraints = NO;
	tools.distribution = UIStackViewDistributionFillEqually;
	void (^tool)(NSString *, NSString *, SEL) = ^(NSString *icon, NSString *label, SEL action) {
		UIButton *b = [UIButton buttonWithType:UIButtonTypeSystem];
		[b setImage:[FGIcons named:icon] forState:UIControlStateNormal];
		b.tintColor = [FGTheme muted];
		b.accessibilityLabel = label;
		[b addTarget:self action:action forControlEvents:UIControlEventTouchUpInside];
		[tools addArrangedSubview:b];
	};
	tool(@"image", L(@"Photo"), @selector(attachPhoto));
	tool(@"album", L(@"Share an album"), @selector(attachAlbum));
	if (![[NSUserDefaults standardUserDefaults] boolForKey:@"fg.giphy.off"]) tool(@"gif", L(@"GIF"), @selector(attachGif));
	tool(@"sticker", L(@"Gaymoji"), @selector(attachGaymoji));
	tool(@"phrases", L(@"Saved phrases"), @selector(attachPhrase));
	tool(@"here", L(@"My location"), @selector(attachLocation));
	tool(@"mic-line", L(@"Voice message"), @selector(attachVoice));
	[self.composer addSubview:tools];

	self.input = [UITextView new];
	self.input.translatesAutoresizingMaskIntoConstraints = NO;
	self.input.backgroundColor = [FGTheme surface2];
	self.input.textColor = [FGTheme text];
	self.input.tintColor = [FGTheme accent];
	self.input.font = [UIFont systemFontOfSize:16];
	self.input.layer.cornerRadius = 18;
	self.input.textContainerInset = UIEdgeInsetsMake(9, 10, 9, 10);
	self.input.scrollEnabled = NO;
	self.inputHeight = [self.input.heightAnchor constraintEqualToConstant:36];
	self.input.keyboardAppearance = [FGTheme keyboard];
	self.input.delegate = self;
	[self.composer addSubview:self.input];

	UIButton *send = [UIButton buttonWithType:UIButtonTypeSystem];
	send.translatesAutoresizingMaskIntoConstraints = NO;
	[send setImage:[FGIcons named:@"send"] forState:UIControlStateNormal];
	send.tintColor = [FGTheme accentText];
	send.backgroundColor = [FGTheme accent];
	send.layer.cornerRadius = 18;
	send.accessibilityLabel = L(@"Send");
	send.alpha = 0.45;
	self.sendButton = send;
	[send addTarget:self action:@selector(sendText) forControlEvents:UIControlEventTouchUpInside];
	[self.composer addSubview:send];

	UILayoutGuide *safe = self.view.safeAreaLayoutGuide;
	self.composerBottom = [self.composer.bottomAnchor constraintEqualToAnchor:safe.bottomAnchor];
	[NSLayoutConstraint activateConstraints:@[
		[self.table.topAnchor constraintEqualToAnchor:safe.topAnchor],
		[self.table.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor],
		[self.table.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor],
		[self.table.bottomAnchor constraintEqualToAnchor:self.composer.topAnchor],
		[self.composer.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor],
		[self.composer.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor],
		self.composerBottom,
		[tools.topAnchor constraintEqualToAnchor:self.replyBar.bottomAnchor constant:2],
		[tools.leadingAnchor constraintEqualToAnchor:self.composer.leadingAnchor constant:4],
		[tools.trailingAnchor constraintEqualToAnchor:self.composer.trailingAnchor constant:-4],
		[tools.heightAnchor constraintEqualToConstant:40],
		[self.input.leadingAnchor constraintEqualToAnchor:self.composer.leadingAnchor constant:10],
		[self.replyBar.topAnchor constraintEqualToAnchor:self.composer.topAnchor],
		[self.replyBar.leadingAnchor constraintEqualToAnchor:self.composer.leadingAnchor],
		[self.replyBar.trailingAnchor constraintEqualToAnchor:self.composer.trailingAnchor],
		self.replyHeight,
		[self.replyLabel.leadingAnchor constraintEqualToAnchor:self.replyBar.leadingAnchor constant:16],
		[self.replyLabel.trailingAnchor constraintEqualToAnchor:noReply.leadingAnchor constant:-6],
		[self.replyLabel.centerYAnchor constraintEqualToAnchor:self.replyBar.centerYAnchor],
		[noReply.trailingAnchor constraintEqualToAnchor:self.replyBar.trailingAnchor constant:-8],
		[noReply.centerYAnchor constraintEqualToAnchor:self.replyBar.centerYAnchor],
		[noReply.widthAnchor constraintEqualToConstant:40],
		[self.input.topAnchor constraintEqualToAnchor:tools.bottomAnchor constant:2],
		[self.input.bottomAnchor constraintEqualToAnchor:self.composer.bottomAnchor constant:-8],
		self.inputHeight,
		[send.leadingAnchor constraintEqualToAnchor:self.input.trailingAnchor constant:8],
		[send.trailingAnchor constraintEqualToAnchor:self.composer.trailingAnchor constant:-10],
		[send.bottomAnchor constraintEqualToAnchor:self.composer.bottomAnchor constant:-8],
		[send.widthAnchor constraintEqualToConstant:36],
		[send.heightAnchor constraintEqualToConstant:36],
	]];

	NSNotificationCenter *nc = [NSNotificationCenter defaultCenter];
	[nc addObserver:self selector:@selector(keyboard:) name:UIKeyboardWillChangeFrameNotification object:nil];
	[nc addObserver:self selector:@selector(wsEvent:) name:FGWSEventNotification object:nil];
	[nc addObserver:self selector:@selector(outboxChanged:) name:FGOutboxChangedNotification object:nil];
	// Back in the app: what came meanwhile, without holes.
	[nc addObserver:self selector:@selector(refreshLatest) name:UIApplicationDidBecomeActiveNotification object:nil];
	self.settled = [NSMutableSet set];
	[self showOutbox];
	[self loadLatest];
}

- (void)dealloc {
	[[NSNotificationCenter defaultCenter] removeObserver:self];
	for (NSString *ext in @[@"mp4", @"m4a"]) {
		[[NSFileManager defaultManager] removeItemAtPath:[NSTemporaryDirectory() stringByAppendingPathComponent:[@"fg-play." stringByAppendingString:ext]] error:nil];
	}
}

+ (NSString *)openConversation { return FGOpenChat.conversationId; }

- (void)viewDidAppear:(BOOL)animated {
	[super viewDidAppear:animated];
	FGOpenChat = self;
	// Grindr announces "read" only to its subscribers; asked again, the
	// conversation always says it.
	[self.readTimer invalidate];
	__weak typeof(self) me = self;
	self.readTimer = [NSTimer scheduledTimerWithTimeInterval:8 repeats:YES block:^(NSTimer *t) { [me askRead]; }];
}

- (void)askRead {
	NSDictionary *last = self.newestStored;
	if (!last || [UIApplication sharedApplication].applicationState != UIApplicationStateActive) return;
	if (![[FGUtil str:last[@"senderId"]] isEqualToString:self.myId] || FGDbl(last[@"timestamp"]) <= self.lastRead) return;
	[FGAPI messages:self.conversationId pageKey:nil completion:^(id json, NSInteger status, NSError *error) {
		double read = FGDbl([FGUtil value:json path:@"lastReadTimestamp"]);
		if (error || read <= self.lastRead) return;
		self.lastRead = read;
		[self.table reloadData];
	}];
}

- (void)viewWillDisappear:(BOOL)animated {
	[super viewWillDisappear:animated];
	if (FGOpenChat == self) FGOpenChat = nil;
	[self.readTimer invalidate];
	self.readTimer = nil;
	[self stopVoice];
}

#pragma mark Typing and read receipts
// Both directions as in the official app. Grindr sends "typing" and "read"
// events only to accounts whose plan includes them.

- (NSString *)idleTitle { return self.name.length ? self.name : L(@"Chat"); }

// Picture, name and state; a tap on it opens the profile.
- (UIView *)header {
	CGFloat w = MIN(240, [UIScreen mainScreen].bounds.size.width - 4 * 34 - 76);   // back arrow and the four buttons
	UIView *v = [[UIView alloc] initWithFrame:CGRectMake(0, 0, w, 40)];
	[v.widthAnchor constraintEqualToConstant:w].active = YES;
	[v.heightAnchor constraintEqualToConstant:40].active = YES;
	self.headPicture = [[UIImageView alloc] initWithFrame:CGRectMake(0, 3, 34, 34)];
	self.headPicture.layer.cornerRadius = 6;
	self.headPicture.clipsToBounds = YES;
	self.headPicture.contentMode = UIViewContentModeScaleAspectFill;
	self.headPicture.backgroundColor = [FGTheme surface2];
	[v addSubview:self.headPicture];
	self.headDot = [[UIView alloc] initWithFrame:CGRectMake(25, 27, 10, 10)];
	self.headDot.layer.cornerRadius = 5;
	self.headDot.backgroundColor = [FGTheme online];
	[v addSubview:self.headDot];
	self.headPlane = [[UIImageView alloc] initWithFrame:CGRectMake(22, 24, 16, 16)];
	self.headPlane.contentMode = UIViewContentModeScaleAspectFit;
	[v addSubview:self.headPlane];
	self.headTitle = [[UILabel alloc] init];
	self.headTitle.font = [UIFont systemFontOfSize:16 weight:UIFontWeightSemibold];
	self.headTitle.textColor = [FGTheme text];
	[v addSubview:self.headTitle];
	self.headState = [[UILabel alloc] init];
	self.headState.font = [UIFont systemFontOfSize:12];
	self.headState.textColor = [FGTheme muted];
	[v addSubview:self.headState];
	[v addGestureRecognizer:[[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(openProfile)]];
	v.isAccessibilityElement = YES;
	v.accessibilityTraits = UIAccessibilityTraitButton;
	return v;
}

- (void)refreshHeader {
	BOOL online = [FGUtil isOnline:self.person[@"onlineUntil"]];
	NSString *hash = [FGUtil str:self.person[@"mediaHash"]];
	[self.headPicture fg_setURL:hash.length ? [FGUtil thumbURL:hash] : nil placeholder:hash.length ? nil : [FGIcons noPhoto]];
	BOOL visiting = [FGPeople visiting:self.profileId];
	self.headDot.hidden = !online || visiting;
	self.headPlane.hidden = !visiting;
	if (visiting) self.headPlane.image = [FGPeople planeOnline:online];
	self.headTitle.text = self.idleTitle;
	NSMutableArray *state = [NSMutableArray array];
	if (self.busy.length) [state addObject:self.busy];
	else if (self.theyType) [state addObject:L(@"typing…")];
	else {
		if (online) [state addObject:L(@"Online")];
		NSString *distance = [FGUtil distanceText:self.person[@"distance"]];
		if (distance.length) [state addObject:distance];
	}
	self.headState.text = [state componentsJoinedByString:@" · "];
	self.headState.textColor = self.theyType || self.busy.length ? [FGTheme accent] : [FGTheme muted];
	CGFloat w = self.headView.bounds.size.width - 42;
	BOOL two = self.headState.text.length > 0;
	self.headTitle.frame = CGRectMake(42, two ? 2 : 10, w, 20);
	self.headState.frame = CGRectMake(42, 21, w, 16);
	self.headView.accessibilityLabel = [NSString stringWithFormat:@"%@, %@", self.idleTitle, self.headState.text];
	// Used by the back button of the next screen.
	self.navigationItem.backBarButtonItem = [[UIBarButtonItem alloc] initWithTitle:@"" style:UIBarButtonItemStylePlain target:nil action:nil];
}

- (void)setBusy:(NSString *)busy { _busy = [busy copy]; [self refreshHeader]; }

- (void)openMedia {
	[self.view endEditing:YES];
	[self.navigationController pushViewController:[[FGReceivedPhotosViewController alloc] initWithConversationId:self.conversationId profileId:self.profileId name:self.name] animated:YES];
}

- (void)videoCall {
	[self.view endEditing:YES];
	[FGCalls call:self.profileId name:self.name from:self];
}

- (void)menu {
	[self.view endEditing:YES];
	UIAlertController *a = [UIAlertController alertControllerWithTitle:nil message:nil preferredStyle:UIAlertControllerStyleActionSheet];
	void (^item)(NSString *, UIAlertActionStyle, void (^)(void)) = ^(NSString *title, UIAlertActionStyle style, void (^run)(void)) {
		[a addAction:[UIAlertAction actionWithTitle:title style:style handler:^(UIAlertAction *x) { run(); }]];
	};
	item(L(@"Hide from my grid"), UIAlertActionStyleDefault, ^{ [FGActions hide:self.profileId name:self.name from:self]; });
	item(L(@"Block"), UIAlertActionStyleDestructive, ^{
		[FGActions block:self.profileId name:self.name from:self done:^{
			[[NSNotificationCenter defaultCenter] postNotificationName:FGInboxChangedNotification object:nil];
			[self backToBlockedProfile];
		}];
	});
	item(L(@"Report"), UIAlertActionStyleDestructive, ^{ [FGActions report:self.profileId name:self.name from:self inChat:YES]; });
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[FGActions present:a from:self];
}

// Just blocked: back to their profile, now the Blocked page with Unblock, so it can be
// undone at once. The one below if it is open, otherwise in the place of the chat.
- (void)backToBlockedProfile {
	UINavigationController *nav = self.navigationController;
	for (UIViewController *vc in nav.viewControllers.reverseObjectEnumerator) {
		FGProfileViewController *page = [vc isKindOfClass:[FGProfileViewController class]] ? (FGProfileViewController *)vc
			: [vc isKindOfClass:[FGProfilePager class]] ? [(FGProfilePager *)vc shownPage] : nil;
		if (!page || ![page.profileId isEqualToString:self.profileId]) continue;
		[nav popToViewController:vc animated:YES];
		[page showBlocked];
		return;
	}
	FGProfileViewController *profile = [[FGProfileViewController alloc] initWithProfileId:self.profileId];
	profile.startBlocked = YES;
	NSMutableArray *stack = [nav.viewControllers mutableCopy];
	[stack removeObject:self];
	[stack addObject:profile];
	[nav setViewControllers:stack animated:YES];
}

- (void)favoriteChanged:(NSNotification *)note {
	if (![[FGUtil str:note.userInfo[@"profileId"]] isEqualToString:self.profileId]) return;
	dispatch_async(dispatch_get_main_queue(), ^{
		self.favorite = FGFlag(note.userInfo[@"on"]);
		[self.star setImage:[[FGIcons star:self.favorite] imageWithRenderingMode:UIImageRenderingModeAlwaysOriginal] forState:UIControlStateNormal];
	});
}

// Filled star: a favourite. Tapping switches it.
- (void)toggleFavorite {
	BOOL on = !self.favorite;
	self.star.enabled = NO;
	[FGAPI favorite:self.profileId on:on completion:^(id j, NSInteger s, NSError *e) {
		self.star.enabled = YES;
		if (e) { [FGUtil alert:self title:L(@"Could not update favorites") message:e.localizedDescription]; return; }
		self.favorite = on;
		[FGPeople setFavorite:on of:self.profileId];
		[self.star setImage:[[FGIcons star:on] imageWithRenderingMode:UIImageRenderingModeAlwaysOriginal] forState:UIControlStateNormal];
	}];
}

- (void)setTheyType:(BOOL)typing {
	_theyType = typing;
	[self refreshHeader];
	[NSObject cancelPreviousPerformRequestsWithTarget:self selector:@selector(typingExpired) object:nil];
	if (typing) [self performSelector:@selector(typingExpired) withObject:nil afterDelay:10];   // the "stopped" event can be lost
}

- (void)typingExpired { self.theyType = NO; }

// My own typing is not announced: Grindr refuses it in many conversations (403), and it told the
// other side what I was doing. Theirs is still shown.

- (void)reportRead:(NSString *)messageId {
	if ([[NSUserDefaults standardUserDefaults] boolForKey:@"fg.reads.off"]) return;
	[FGAPI markRead:self.conversationId messageId:messageId];
	[[NSNotificationCenter defaultCenter] postNotificationName:FGUnreadMayHaveChangedNotification object:nil];
}

// "Read" goes under my newest message only.
- (BOOL)showsReadAt:(NSInteger)row {
	if (row != (NSInteger)self.messages.count - 1 || self.lastRead <= 0) return NO;
	NSDictionary *m = self.messages[row];
	return [[FGUtil str:m[@"senderId"]] isEqualToString:self.myId] && !FGFlag(m[@"unsent"]) && FGDbl(m[@"timestamp"]) <= self.lastRead;
}

- (void)openProfile {
	[self.navigationController pushViewController:[[FGProfileViewController alloc] initWithProfileId:self.profileId] animated:YES];
}

- (void)keyboard:(NSNotification *)note {
	CGRect end = [note.userInfo[UIKeyboardFrameEndUserInfoKey] CGRectValue];
	CGRect local = [self.view convertRect:end fromView:nil];
	CGFloat overlap = MAX(0, CGRectGetMaxY(self.view.bounds) - local.origin.y - self.view.safeAreaInsets.bottom);
	self.composerBottom.constant = -overlap;
	[UIView animateWithDuration:[note.userInfo[UIKeyboardAnimationDurationUserInfoKey] doubleValue] animations:^{
		[self.view layoutIfNeeded];
	} completion:^(BOOL f) { [self scrollToBottom:YES]; }];
}

// The field grows with the text up to about a third of the screen, then
// scrolls inside, keeping that height (no text is ever cut or limited).
- (void)textViewDidChange:(UITextView *)textView {
	CGFloat max = MAX(120, MIN(260, self.view.bounds.size.height * 0.33));
	CGFloat fit = [textView sizeThatFits:CGSizeMake(textView.bounds.size.width > 0 ? textView.bounds.size.width : self.view.bounds.size.width - 70, CGFLOAT_MAX)].height;
	self.inputHeight.constant = MIN(MAX(36, ceil(fit)), max);
	textView.scrollEnabled = fit > max;
	self.sendButton.alpha = textView.text.length ? 1 : 0.45;
}

#pragma mark Data

- (void)ingest:(NSArray *)list { [self ingest:list settle:YES]; }

// API returns newest first; keep oldest first, one per messageId. A new
// message of mine replaces the oldest one of its type still being sent.
- (void)ingest:(NSArray *)list settle:(BOOL)settle {
	NSMutableDictionary *byId = [NSMutableDictionary dictionary];
	for (NSDictionary *m in FGDicts(self.messages)) byId[[FGUtil str:m[@"messageId"]]] = m;
	for (NSDictionary *m in FGDicts(list).reverseObjectEnumerator) {
		NSString *mid = [FGUtil str:m[@"messageId"]];
		if (!mid.length) continue;
		if (settle && !byId[mid] && [[FGUtil str:m[@"senderId"]] isEqualToString:self.myId]) {
			for (NSDictionary *l in [self.messages copy]) {
				if (![l[FGState] isEqual:@"sending"] || !byId[l[@"messageId"]] || ![l[@"type"] isEqual:m[@"type"]] || FGDbl(m[@"timestamp"]) < FGDbl(l[@"timestamp"]) - 60000) continue;
				[self.settled addObject:[FGUtil str:l[@"messageId"]]];
				[byId removeObjectForKey:l[@"messageId"]];
				break;
			}
		}
		byId[mid] = m;
	}
	NSArray *sorted = [byId.allValues sortedArrayUsingComparator:^NSComparisonResult(NSDictionary *a, NSDictionary *b) {
		double ta = FGDbl(a[@"timestamp"]), tb = FGDbl(b[@"timestamp"]);
		return ta < tb ? NSOrderedAscending : ta > tb ? NSOrderedDescending : NSOrderedSame;
	}];
	[self.messages setArray:sorted];
}

- (NSDictionary *)newestStored {
	for (NSDictionary *m in self.messages.reverseObjectEnumerator) if (!m[FGState]) return m;
	return nil;
}

- (void)loadLatest {
	[FGAPI messages:self.conversationId pageKey:nil completion:^(id json, NSInteger status, NSError *error) {
		if (error && status != 404) {
			if (status == 403) [FGUtil alert:self title:L(@"Conversation unavailable") message:nil];
			return;
		}
		NSArray *list = [FGUtil value:json path:@"messages"];
		if (![list isKindOfClass:[NSArray class]]) list = @[];
		BOOL stay = self.stayNext;
		self.stayNext = NO;
		// More came meanwhile than one page holds: the newest page does not meet what is shown, so
		// what is shown is dropped and the thread starts again from this page (older ones come back
		// by scrolling up) rather than keeping a hole in the middle.
		if (stay && list.count) {
			NSMutableSet *known = [NSMutableSet set];
			double newest = 0, oldestGot = DBL_MAX;
			for (NSDictionary *m in self.messages) if (!m[FGState]) { [known addObject:[FGUtil str:m[@"messageId"]]]; newest = MAX(newest, FGDbl(m[@"timestamp"])); }
			BOOL meets = NO;
			for (NSDictionary *g in FGDicts(list)) { if ([known containsObject:[FGUtil str:g[@"messageId"]]]) meets = YES; oldestGot = MIN(oldestGot, FGDbl(g[@"timestamp"])); }
			if (known.count && !meets && oldestGot > newest) {
				for (NSDictionary *m in [self.messages copy]) if (!m[FGState]) [self.messages removeObject:m];
				self.noMore = NO;
			}
		}
		[self ingest:list];
		[self askShares];
		self.pageKey = [self oldestPageKey];
		self.noMore = list.count == 0;
		self.lastRead = MAX(self.lastRead, FGDbl([FGUtil value:json path:@"lastReadTimestamp"]));
		NSDictionary *person = [FGUtil value:json path:@"profile"];
		if ([person isKindOfClass:[NSDictionary class]]) {
			self.person = person;
			if (!self.name.length) self.name = [FGUtil str:person[@"name"]];
			[self refreshHeader];
		}
		[self.table reloadData];
		if (!stay) [self scrollToBottom:NO];
		if (self.newestStored) [self reportRead:[FGUtil str:self.newestStored[@"messageId"]]];
		[[NSNotificationCenter defaultCenter] postNotificationName:FGInboxChangedNotification object:nil];
	}];
}

- (void)refreshLatest { self.stayNext = YES; [self loadLatest]; }

- (NSString *)oldestPageKey {
	for (NSDictionary *m in self.messages) if (!m[FGState]) return [FGUtil str:m[@"messageId"]];
	return @"";
}

// Ordinary photos of the conversation sent by the same person, oldest first.
// View-once photos stay apart: they are opened one by one.
- (NSArray<NSDictionary *> *)photosFrom:(NSString *)sender {
	NSMutableArray *photos = [NSMutableArray array];
	for (NSDictionary *m in self.messages) {
		if (m[FGState] || FGFlag(m[@"unsent"]) || ![[FGUtil str:m[@"type"]] isEqualToString:@"Image"] || ![[FGUtil str:m[@"senderId"]] isEqualToString:sender]) continue;
		if ([FGUtil str:[FGUtil value:m path:@"body.url"]].length) [photos addObject:m];
	}
	return photos;
}

- (void)openPhoto:(NSDictionary *)m {
	NSString *sender = [FGUtil str:m[@"senderId"]];
	NSArray *photos = [self photosFrom:sender];
	NSUInteger index = [photos indexOfObjectIdenticalTo:m];
	if (index == NSNotFound) { photos = @[m]; index = 0; }
	FGPhotoViewer *viewer = [[FGPhotoViewer alloc] initWithURLs:[photos valueForKeyPath:@"body.url"] index:index allowSave:YES];
	__block NSString *first = [FGUtil str:[photos.firstObject objectForKey:@"messageId"]];
	__weak typeof(self) weak = self;
	viewer.older = ^(void (^found)(NSArray<NSString *> *)) {
		[weak photosBefore:first from:sender tries:8 found:^(NSArray<NSDictionary *> *more) {
			if (more.count) first = [FGUtil str:more.firstObject[@"messageId"]];
			found([more valueForKeyPath:@"body.url"]);
		}];
	};
	[self presentViewController:viewer animated:YES completion:nil];
}

// Goes back through the conversation until it meets older photos.
- (void)photosBefore:(NSString *)messageId from:(NSString *)sender tries:(NSInteger)tries found:(void (^)(NSArray<NSDictionary *> *))found {
	NSMutableArray *more = [NSMutableArray array];
	for (NSDictionary *m in [self photosFrom:sender]) {
		if ([[FGUtil str:m[@"messageId"]] isEqualToString:messageId]) break;
		[more addObject:m];
	}
	if (more.count || !tries || self.noMore || !self.pageKey.length) { found(more); return; }
	[self loadOlder:^{ [self photosBefore:messageId from:sender tries:tries - 1 found:found]; }];
}

- (void)loadOlder { [self loadOlder:nil]; }

- (void)loadOlder:(void (^)(void))done {
	if (self.loadingOlder && done) {   // already on its way: look again shortly
		dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (int64_t)(0.4 * NSEC_PER_SEC)), dispatch_get_main_queue(), done);
		return;
	}
	if (self.loadingOlder || self.noMore || !self.pageKey.length) return;
	self.loadingOlder = YES;
	[FGAPI messages:self.conversationId pageKey:self.pageKey completion:^(id json, NSInteger status, NSError *error) {
		self.loadingOlder = NO;
		NSArray *list = [FGUtil value:json path:@"messages"];
		if (error || ![list isKindOfClass:[NSArray class]] || !list.count) { self.noMore = YES; if (done) done(); return; }
		NSUInteger before = self.messages.count;
		CGFloat fromBottom = self.table.contentSize.height - self.table.contentOffset.y;
		[self ingest:list];
		if (self.messages.count == before) { self.noMore = YES; if (done) done(); return; }
		self.pageKey = [self oldestPageKey];
		[self.table reloadData];
		[self.table layoutIfNeeded];
		self.table.contentOffset = CGPointMake(0, self.table.contentSize.height - fromBottom);
		if (done) done();
	}];
}

- (void)scrollToBottom:(BOOL)animated {
	if (!self.messages.count) return;
	[self.table scrollToRowAtIndexPath:[NSIndexPath indexPathForRow:self.messages.count - 1 inSection:0]
		atScrollPosition:UITableViewScrollPositionBottom animated:animated];
}

- (void)wsEvent:(NSNotification *)note {
	NSString *type = note.userInfo[@"type"];
	NSDictionary *payload = note.userInfo[@"payload"];
	if (![payload isKindOfClass:[NSDictionary class]]) return;
	// The live connection back after a cut: messages sent during it are asked for (as in Open Grind rc.3).
	if ([type isEqualToString:@"fg.ws_state"]) { if (FGFlag(payload[@"connected"])) [self refreshLatest]; return; }
	// Message events carry the message under "payload" (or are the message).
	NSDictionary *message = [payload[@"payload"] isKindOfClass:[NSDictionary class]] ? payload[@"payload"] : payload;
	if ([message[@"message"] isKindOfClass:[NSDictionary class]]) message = message[@"message"];
	NSString *cid = [FGUtil str:message[@"conversationId"]];
	if (![cid isEqualToString:self.conversationId]) return;
	BOOL fromMe = [[FGUtil str:message[@"profileId"]] isEqualToString:self.myId];
	if ([type isEqualToString:@"chat.v1.typing_status"]) {
		if (!fromMe) self.theyType = [[FGUtil str:message[@"status"]] isEqualToString:@"Typing"];
		return;
	}
	if ([type isEqualToString:@"chat.v1.conversation_read"]) {
		if (!fromMe) { self.lastRead = MAX(self.lastRead, FGDbl(message[@"timestamp"])); [self.table reloadData]; }
		return;
	}
	if ([type isEqualToString:@"chat.v1.message_deleted"]) {
		NSString *gone = [FGUtil str:message[@"messageId"]];
		for (NSDictionary *m in [self.messages copy]) if ([[FGUtil str:m[@"messageId"]] isEqualToString:gone]) [self.messages removeObject:m];
		[self.table reloadData];
		[self loadLatest];
		return;
	}
	if ([type hasPrefix:@"chat.v1.message"]) {
		[self ingest:@[message]];
		[self.table reloadData];
		[self scrollToBottom:YES];
		if (![[FGUtil str:message[@"senderId"]] isEqualToString:self.myId]) {
			[FGSounds play:@"received"];
			self.theyType = NO;
			[self reportRead:[FGUtil str:message[@"messageId"]]];
		}
	}
}

#pragma mark Sending

- (void)send:(NSDictionary *)outbound { [self send:outbound preview:nil]; }

// The message shows at once as "Sending…", then the outbox takes it: it goes on after the
// conversation is closed, and a message that could not leave (offline) leaves by itself later.
// The stored one takes its place.
- (NSMutableDictionary *)outboxItem:(NSDictionary *)outbound preview:(nullable NSDictionary *)preview delay:(double)delay {
	NSMutableDictionary *item = [@{@"ref": [FGUtil uuid], @"conversation": self.conversationId ?: @"", @"profile": self.profileId ?: @"",
		@"type": outbound[@"type"] ?: @"", @"body": outbound[@"body"] ?: @{}, @"timestamp": @(floor(([[NSDate date] timeIntervalSince1970] + delay) * 1000))} mutableCopy];
	if (preview) item[@"preview"] = preview;
	return item;
}

- (void)send:(NSDictionary *)outbound preview:(nullable NSDictionary *)preview {
	NSMutableDictionary *item = [self outboxItem:outbound preview:preview delay:0];
	if (self.replyingTo) item[@"quoted"] = self.replyingTo;
	[self cancelReply];
	[FGSounds play:@"sent"];
	[[FGOutbox shared] send:item];
	[self scrollToBottom:YES];
}

// The outbox's messages for this conversation, as rows (in place of those shown before).
- (void)showOutbox {
	for (NSDictionary *m in [self.messages copy]) if (m[FGState]) [self.messages removeObject:m];
	for (NSDictionary *o in [[FGOutbox shared] itemsFor:self.conversationId ?: @""]) {
		NSString *ref = [FGUtil str:o[@"ref"]];
		if ([self.settled containsObject:ref]) continue;
		NSMutableDictionary *row = [@{@"messageId": ref, @"senderId": self.myId ?: @"", @"type": o[@"type"] ?: @"", @"body": o[@"preview"] ?: o[@"body"] ?: @{},
			@"timestamp": o[@"timestamp"] ?: @0, FGState: o[@"state"] ?: @"sending"} mutableCopy];
		if ([o[@"quoted"] isKindOfClass:[NSDictionary class]]) row[@"replyToMessage"] = o[@"quoted"];
		if (o[@"why"]) row[@"fgWhy"] = o[@"why"];
		if (o[@"status"]) row[@"fgStatus"] = o[@"status"];
		[self.messages addObject:row];
	}
	[self.messages sortUsingComparator:^NSComparisonResult(NSDictionary *a, NSDictionary *b) {
		double ta = FGDbl(a[@"timestamp"]), tb = FGDbl(b[@"timestamp"]);
		return ta < tb ? NSOrderedAscending : ta > tb ? NSOrderedDescending : NSOrderedSame;
	}];
	[self.table reloadData];
}

- (void)outboxChanged:(NSNotification *)note {
	if (![[FGUtil str:note.userInfo[@"conversation"]] isEqualToString:self.conversationId]) return;
	NSDictionary *stored = note.userInfo[@"stored"];
	if (!stored) { [self showOutbox]; [self scrollToBottom:YES]; return; }
	NSString *ref = [FGUtil str:note.userInfo[@"ref"]];
	[self.settled removeObject:ref];
	[self drop:ref];
	if (![FGUtil str:stored[@"messageId"]].length) { [self loadLatest]; return; }
	[self ingest:@[stored] settle:NO];
	[self.table reloadData];
	[self scrollToBottom:YES];
}

- (NSUInteger)rowOf:(NSString *)messageId {
	return [self.messages indexOfObjectPassingTest:^BOOL(NSDictionary *m, NSUInteger i, BOOL *stop) { return [[FGUtil str:m[@"messageId"]] isEqualToString:messageId]; }];
}

- (void)drop:(NSString *)ref {
	NSUInteger i = [self rowOf:ref];
	if (i != NSNotFound) [self.messages removeObjectAtIndex:i];
}

// Not sent yet: refused by Grindr (the way to send it again), or waiting for the network (it
// leaves by itself; it can also be sent now, or deleted).
- (void)retry:(NSDictionary *)m {
	NSString *ref = [FGUtil str:m[@"messageId"]];
	BOOL waiting = [m[FGState] isEqual:@"waiting"];
	UIAlertController *a = [UIAlertController alertControllerWithTitle:waiting ? L(@"Waiting for the network") : L(@"Not sent")
		message:waiting ? L(@"It will be sent by itself as soon as the phone is back online.") : m[@"fgWhy"] preferredStyle:UIAlertControllerStyleAlert];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Send again") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
		// 402 on a view-once: Grindr limits them on free accounts; the Honduras bypass is offered.
		if (FGInt(m[@"fgStatus"]) == 402 && [[FGUtil str:m[@"type"]] isEqualToString:@"ExpiringImage"]) [self offerHondurasForViewOnce:ref];
		else [[FGOutbox shared] retry:ref then:nil];
	}]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Delete") style:UIAlertActionStyleDestructive handler:^(UIAlertAction *x) {
		[[FGOutbox shared] remove:ref];
	}]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[self presentViewController:a animated:YES completion:nil];
}

- (void)reply:(NSDictionary *)m {
	self.replyingTo = m;
	BOOL mine = [[FGUtil str:m[@"senderId"]] isEqualToString:self.myId];
	NSString *text = [[self originalTextFor:m] stringByReplacingOccurrencesOfString:@"\n" withString:@" "];
	self.replyLabel.text = [NSString stringWithFormat:@"↩︎ %@ : %@", mine ? L(@"You") : self.idleTitle, text];
	self.replyHeight.constant = 34;
	[self.input becomeFirstResponder];
}

- (void)cancelReply {
	self.replyingTo = nil;
	self.replyHeight.constant = 0;
}

// Grindr returned 402 on an ExpiringImage send. Propose to turn Honduras on
// (if off) and resend wrapped so the entitlements include view-once for
// exactly that one call. iOS mirror of ChatActivity.offerHondurasForViewOnce
// on Android.
- (void)offerHondurasForViewOnce:(NSString *)ref {
	BOOL alreadyOn = [FGHonduras shared].enabled;
	NSString *message = alreadyOn
		? L(@"Grindr returned 402 even with Honduras on. Retry?")
		: L(@"Grindr limits view-once photos on free accounts. Turn on \"Unsend for everyone (Honduras)\" for this send and retry? It violates Grindr's Terms of Service; the switch warns about it in Me → Privacy.");
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"View-once limited") message:message preferredStyle:UIAlertControllerStyleAlert];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[a addAction:[UIAlertAction actionWithTitle:alreadyOn ? L(@"Retry") : L(@"Turn on and retry") style:UIAlertActionStyleDestructive handler:^(UIAlertAction *x) {
		if (!alreadyOn) [FGHonduras shared].enabled = YES;
		// Sent again wrapped: refresh(Honduras) → send → refresh(nil), the same message in the outbox.
		[[FGHonduras shared] wrap:^(void (^done)(void)) { [[FGOutbox shared] retry:ref then:done]; } then:nil];
	}]];
	[self presentViewController:a animated:YES completion:nil];
}

// Up to ten photos, one message each, in the order they were picked. All handed to the outbox at
// once (0.6 s apart, to keep their order): they go on even if the conversation is closed meanwhile.
- (void)sendPhotos:(NSArray<NSDictionary *> *)media viewOnce:(BOOL)viewOnce {
	NSInteger n = 0;
	for (NSDictionary *m in media) {
		if (!m[@"id"]) continue;
		NSString *url = [FGUtil str:m[@"url"]];
		NSDictionary *out = viewOnce ? @{@"type": @"ExpiringImage", @"body": @{@"mediaId": m[@"id"], @"expiring": @YES}}
			: @{@"type": @"Image", @"body": @{@"mediaId": m[@"id"]}};
		if (n == 0) { [self send:out preview:viewOnce ? nil : @{@"mediaId": m[@"id"], @"url": url}]; n++; continue; }
		NSMutableDictionary *item = [self outboxItem:out preview:viewOnce ? nil : @{@"mediaId": m[@"id"], @"url": url} delay:0.6 * n];
		dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (int64_t)(0.6 * n * NSEC_PER_SEC)), dispatch_get_main_queue(), ^{ [[FGOutbox shared] send:item]; });
		n++;
	}
}

- (void)sendText {
	NSString *text = [self.input.text stringByTrimmingCharactersInSet:[NSCharacterSet whitespaceAndNewlineCharacterSet]];
	if (!text.length) return;
	self.input.text = @"";
	[self textViewDidChange:self.input];
	[self send:@{@"type": @"Text", @"body": @{@"text": text}}];
}

- (void)attachPhoto {
	// Grindr's saved chat photos ("private photos"), with an Add tile.
	FGPrivatePhotosViewController *picker = [FGPrivatePhotosViewController new];
	picker.conversationId = self.conversationId;
	__weak typeof(self) me = self;
	picker.onPick = ^(NSArray<NSDictionary *> *media, BOOL viewOnce) { [me sendPhotos:media viewOnce:viewOnce]; };
	[self.navigationController pushViewController:picker animated:YES];
}

- (void)attachPhrase {
	// A sheet rising from the bottom, only as tall as the phrases need.
	// The phrase chosen replaces the text being written.
	__weak typeof(self) me = self;
	FGPhraseSheet *sheet = [FGPhraseSheet new];
	sheet.onPick = ^(NSString *phrase) {
		UITextView *input = me.input;
		// The phrase replaces what was being written, ready to send.
		input.text = phrase;
		[me textViewDidChange:input];
		[input becomeFirstResponder];
		input.selectedRange = NSMakeRange(phrase.length, 0);
	};
	sheet.onManage = ^{ [me.navigationController pushViewController:[[FGPhrasesViewController alloc] initWithStyle:UITableViewStyleGrouped] animated:YES]; };
	[self.view endEditing:YES];
	[self presentViewController:sheet animated:NO completion:nil];
}

- (void)attachVoice {
	__weak typeof(self) me = self;
	[self.navigationController pushViewController:[[FGVoiceRecorder alloc] initWithCompletion:^(NSData *aac, NSInteger ms) { [me sendVoice:aac length:ms]; }] animated:YES];
}

- (void)attachGif {
	__weak typeof(self) me = self;
	[self.navigationController pushViewController:[[FGGifPicker alloc] initWithCompletion:^(NSDictionary *m) { [me send:m]; }] animated:YES];
}

- (void)attachGaymoji {
	__weak typeof(self) me = self;
	[self.navigationController pushViewController:[[FGGaymojiPicker alloc] initWithCompletion:^(NSDictionary *m) { [me send:m]; }] animated:YES];
}

- (void)attachAlbum {
	FGAlbumsViewController *albums = [[FGAlbumsViewController alloc] initWithStyle:UITableViewStylePlain];
	albums.shareTarget = self.profileId;
	__weak typeof(self) me = self;
	albums.onShared = ^{ [me loadLatest]; };
	[self.navigationController pushViewController:albums animated:YES];
}

// One tap away from the text now: asks before giving the exact position.
- (void)attachLocation {
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Send your exact location?") message:nil preferredStyle:UIAlertControllerStyleAlert];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Send") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { [self sendLocation]; }]];
	[self presentViewController:a animated:YES completion:nil];
}

- (void)sendVoice:(NSData *)aac length:(NSInteger)length {
	self.busy = L(@"Uploading…");
	[FGAPI uploadVoice:aac length:length completion:^(id json, NSInteger status, NSError *error) {
		self.busy = nil;
		NSNumber *mediaId = [FGUtil value:json path:@"mediaId"];
		if (error || !mediaId) { [FGUtil alert:self title:L(@"Upload failed") message:error.localizedDescription]; return; }
		[self send:@{@"type": @"Audio", @"body": @{@"mediaId": mediaId}} preview:@{@"mediaId": mediaId, @"length": @(length)}];
	}];
}

- (void)sendLocation {
	CLLocationManager *m = [CLLocationManager new];
	CLLocation *l = m.location;
	if (!l) { [FGUtil alert:self title:L(@"Location unavailable") message:nil]; return; }
	[self send:@{@"type": @"Location", @"body": @{@"lat": @(l.coordinate.latitude), @"lon": @(l.coordinate.longitude)}}];
}

#pragma mark Table

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return self.messages.count; }

- (void)askShares {
	if (self.sharesAsked || !self.profileId.length) return;
	BOOL any = NO;
	for (NSDictionary *m in self.messages) if ([self isAlbum:[FGUtil str:m[@"type"]]]) { any = YES; break; }
	if (!any) return;
	self.sharesAsked = YES;
	[FGAPI sharedAlbumsOf:self.profileId completion:^(id json, NSInteger status, NSError *error) {
		dispatch_async(dispatch_get_main_queue(), ^{
			NSMutableDictionary *ends = [NSMutableDictionary dictionary];
			for (NSDictionary *a in FGDicts([FGUtil value:json path:@"albums"])) {
				double end = FGDbl(a[@"expiresAt"]);
				if (end <= 0) end = FGDbl(a[@"shareExpiresAt"]);
				ends[[FGUtil str:a[@"albumId"]]] = @(end);
			}
			self.albumEnds = ends;
			[self.table reloadData];
		});
	}];
}

// The album's end if known (from the list of shares), nil otherwise.
- (NSNumber *)albumEnd:(NSDictionary *)m { return self.albumEnds[[FGUtil str:[FGUtil value:m path:@"body.albumId"]]]; }

// Album, ExpiringAlbum, ExpiringAlbumV2: a shared album. AlbumContentReply and
// AlbumContentReaction are answers to one of its photos, not albums.
- (BOOL)isAlbum:(NSString *)type {
	return ([type hasPrefix:@"Album"] || [type hasPrefix:@"ExpiringAlbum"]) && ![type hasPrefix:@"AlbumContent"];
}

- (NSString *)textFor:(NSDictionary *)m {
	NSString *text = [self originalTextFor:m];
	NSString *translated = self.translations[[FGUtil str:m[@"messageId"]]];
	return translated.length ? [NSString stringWithFormat:@"%@\n\n🌐 %@", text, translated] : text;
}

- (NSString *)originalTextFor:(NSDictionary *)m {
	NSString *type = [FGUtil str:m[@"type"]];
	NSDictionary *b = [m[@"body"] isKindOfClass:[NSDictionary class]] ? m[@"body"] : @{};
	if (FGFlag(m[@"unsent"]) || [type isEqualToString:@"Retract"]) return L(@"Message unsent");
	if ([type isEqualToString:@"Text"]) return [FGUtil str:b[@"text"]];
	if ([type isEqualToString:@"ExpiringImage"]) {
		// Own view-once photos can always be reopened (no viewsRemaining server-side
		// limit for the sender), same as Grindr's official app lets you.
		if (self.opened[[FGUtil str:m[@"messageId"]]]) return L(@"📷 View-once photo — tap to view again");
		if ([[FGUtil str:m[@"senderId"]] isEqualToString:self.myId]) return L(@"📷 View-once photo — tap to view");
		return [self canOpen:m] ? L(@"📷 View-once photo — tap to view") : L(@"📷 View-once photo (opened)");
	}
	if ([type isEqualToString:@"AlbumContentReply"]) return [@"🗂 " stringByAppendingString:[FGUtil str:b[@"albumContentReply"]]];
	if ([type isEqualToString:@"AlbumContentReaction"]) return L(@"🔥 Reacted to an album photo");
	if ([self isAlbum:type]) {
		// Its real time left, from the list of shares, before it is opened.
		NSNumber *end = [self albumEnd:m];
		double rest = end.doubleValue - [[NSDate date] timeIntervalSince1970] * 1000;
		if (end && rest > 0) return [@"⏳ " stringByAppendingString:[NSString stringWithFormat:L(@"Ephemeral album: %@ left — tap to open"), FGTimeLeft(rest)]];
		if (!end && [type hasPrefix:@"ExpiringAlbum"]) return L(@"⏳ Ephemeral album — tap to open");
		return FGFlag(b[@"isViewable"]) == NO && b[@"isViewable"] ? L(@"🗂 Album (no longer shared)") : L(@"🗂 Album — tap to open");
	}
	if ([type isEqualToString:@"Location"]) return L(@"📍 Location — tap to open in Maps");
	if ([type isEqualToString:@"Audio"]) return L(@"🎤 Voice message — tap to play");
	if ([type isEqualToString:@"Video"] || [type isEqualToString:@"NonExpiringVideo"]) return L(@"🎬 Video — tap to play");
	if ([type isEqualToString:@"Giphy"]) return @"GIF";
	if ([type isEqualToString:@"Image"]) return L(@"📷 Photo");
	if ([type isEqualToString:@"Gaymoji"]) return @"Gaymoji";
	if ([type isEqualToString:@"ProfilePhotoReply"]) return [FGUtil str:b[@"photoContentReply"]];
	if ([type isEqualToString:@"RightNowRequest"]) return L(@"💦 Right Now request");
	if ([type isEqualToString:@"VideoCall"]) {
		NSInteger s = (NSInteger)FGDbl(b[@"videoCallDuration"]);
		return s > 0 ? [NSString stringWithFormat:@"%@ · %ld:%02ld", L(@"📹 Video call"), (long)s / 60, (long)s % 60] : L(@"📹 Video call");
	}
	if ([type isEqualToString:@"PrivateVideo"]) return L(@"🎬 Private video");
	if ([type isEqualToString:@"ProfileLink"]) return L(@"👤 Shared profile");
	if ([type isEqualToString:@"StoryReply"]) return [NSString stringWithFormat:@"%@ %@", L(@"Replied to a story:"), [FGUtil str:b[@"text"]]];
	if ([type isEqualToString:@"StoryReaction"]) return L(@"Reacted to a story");
	return L(@"Message not supported yet");
}

// Lists never carry the address of a view-once photo; "viewed" and
// "viewsRemaining" say whether it can still be asked for.
- (BOOL)canOpen:(NSDictionary *)m {
	NSDictionary *b = [m[@"body"] isKindOfClass:[NSDictionary class]] ? m[@"body"] : @{};
	if (FGFlag(b[@"viewed"])) return NO;
	return ![b[@"viewsRemaining"] isKindOfClass:[NSNumber class]] || FGInt(b[@"viewsRemaining"]) > 0;
}

- (NSString *)imageFor:(NSDictionary *)m {
	NSString *type = [FGUtil str:m[@"type"]];
	NSDictionary *b = [m[@"body"] isKindOfClass:[NSDictionary class]] ? m[@"body"] : @{};
	if (FGFlag(m[@"unsent"])) return nil;
	if ([type isEqualToString:@"Image"]) return [FGUtil str:b[@"url"]];
	if ([type isEqualToString:@"Giphy"]) {
		NSString *still = [FGUtil str:b[@"stillPath"]];
		return still.length ? still : [FGUtil str:b[@"urlPath"]];
	}
	if ([type isEqualToString:@"Gaymoji"] || [type isEqualToString:@"ProfilePhotoReply"]) {
		NSString *hash = [FGUtil str:b[@"imageHash"]];
		if ([type isEqualToString:@"Gaymoji"]) {
			NSString *gid = [hash hasPrefix:@"gaymoji/"] ? [hash substringFromIndex:8] : hash;
			return [@"https://cdns.grindr.com/grindr/chat/gaymoji/" stringByAppendingString:
				[gid stringByAddingPercentEncodingWithAllowedCharacters:[NSCharacterSet URLPathAllowedCharacterSet]]];
		}
		return hash.length ? [FGUtil thumbURL:hash] : nil;
	}
	if ([self isAlbum:type]) {
		NSString *cover = [FGUtil str:b[@"coverUrl"]];
		return cover.length ? cover : nil;
	}
	return nil;
}

- (nullable NSString *)dayAt:(NSInteger)row {
	NSDate *d = [NSDate dateWithTimeIntervalSince1970:FGDbl(self.messages[row][@"timestamp"]) / 1000];
	if (row > 0) {
		NSDate *before = [NSDate dateWithTimeIntervalSince1970:FGDbl(self.messages[row - 1][@"timestamp"]) / 1000];
		if ([[NSCalendar currentCalendar] isDate:d inSameDayAsDate:before]) return nil;
	}
	return [self.dayFormat stringFromDate:d];
}

- (nullable NSString *)quoteFor:(NSDictionary *)m {
	NSDictionary *q = m[@"replyToMessage"];
	if (![q isKindOfClass:[NSDictionary class]] || FGFlag(m[@"unsent"])) return nil;
	NSString *who = [[FGUtil str:q[@"senderId"]] isEqualToString:self.myId] ? L(@"You") : self.idleTitle;
	return [NSString stringWithFormat:@"%@ : %@", who, [self originalTextFor:q]];
}

// Sizes of one message: day line, quote, text, bubble.
- (void)measure:(NSInteger)row width:(CGFloat)W day:(CGFloat *)day quote:(CGSize *)quote text:(CGSize *)text bubble:(CGSize *)bubble {
	NSDictionary *m = self.messages[row];
	CGFloat inner = W * 0.72 - 24;
	*day = [self dayAt:row] ? 28 : 0;
	NSString *q = [self quoteFor:m];
	*quote = CGSizeZero;
	if (q) {
		CGRect r = [q boundingRectWithSize:CGSizeMake(inner - 10, 34) options:NSStringDrawingUsesLineFragmentOrigin
			attributes:@{NSFontAttributeName: [UIFont systemFontOfSize:13]} context:nil];
		*quote = CGSizeMake(MIN(inner - 10, ceil(r.size.width)), MIN(33, ceil(r.size.height)));
	}
	CGFloat above = q ? quote->height + 14 : 0;
	if ([[FGUtil str:m[@"type"]] isEqualToString:@"Audio"] && !FGFlag(m[@"unsent"])) {
		*text = CGSizeZero;
		*bubble = CGSizeMake(MIN(220, W * 0.72), above + 46);
		return;
	}
	if ([self imageFor:m]) {
		BOOL withText = [[FGUtil str:m[@"type"]] isEqualToString:@"ProfilePhotoReply"] || [self isAlbum:[FGUtil str:m[@"type"]]];
		*text = withText ? CGSizeMake(176, 28) : CGSizeZero;
		*bubble = CGSizeMake(200, above + 200 + (withText ? 34 : 0));
		return;
	}
	CGRect r = [[self textFor:m] boundingRectWithSize:CGSizeMake(inner, CGFLOAT_MAX) options:NSStringDrawingUsesLineFragmentOrigin
		attributes:@{NSFontAttributeName: [UIFont systemFontOfSize:16]} context:nil];
	*text = CGSizeMake(ceil(r.size.width), ceil(r.size.height));
	*bubble = CGSizeMake(MAX(text->width, q ? quote->width + 10 : 0) + 24, above + text->height + 20);
}

- (CGFloat)tableView:(UITableView *)tableView heightForRowAtIndexPath:(NSIndexPath *)indexPath {
	CGFloat day; CGSize quote, text, bubble;
	[self measure:indexPath.row width:tableView.bounds.size.width day:&day quote:&quote text:&text bubble:&bubble];
	return day + bubble.height + 22;
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
	FGMessageCell *cell = [tableView dequeueReusableCellWithIdentifier:@"m" forIndexPath:indexPath];
	NSDictionary *m = self.messages[indexPath.row];
	BOOL mine = [[FGUtil str:m[@"senderId"]] isEqualToString:self.myId];
	CGFloat W = tableView.bounds.size.width, day;
	CGSize quote, text, bubble;
	[self measure:indexPath.row width:W day:&day quote:&quote text:&text bubble:&bubble];
	NSString *image = [self imageFor:m];

	cell.day.hidden = day == 0;
	cell.day.text = day ? [self dayAt:indexPath.row] : nil;
	cell.day.frame = CGRectMake(10, 6, W - 20, 18);

	UIColor *ink = mine ? [FGTheme accentText] : [FGTheme receivedText];
	cell.bubble.backgroundColor = mine ? [FGTheme accent] : [FGTheme received];
	cell.bubble.alpha = m[FGState] ? 0.6 : 1;
	cell.bubble.frame = CGRectMake(mine ? W - bubble.width - 10 : 10, day + 4, bubble.width, bubble.height);
	cell.body.textColor = ink;
	if (FGFlag(m[@"unsent"])) cell.body.textColor = mine ? [[FGTheme accentText] colorWithAlphaComponent:0.6] : [FGTheme muted];

	CGFloat y = 0;
	BOOL quoted = quote.height > 0;
	cell.quote.hidden = cell.quoteBar.hidden = !quoted;
	if (quoted) {
		cell.quote.text = [self quoteFor:m];
		// Tapping the quote goes to the message it answers.
		cell.quote.userInteractionEnabled = YES;
		cell.quote.accessibilityIdentifier = [FGUtil str:m[@"replyToMessage"][@"messageId"]];
		if (!cell.quote.gestureRecognizers.count) [cell.quote addGestureRecognizer:[[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(quoteTapped:)]];
		cell.quote.textColor = [ink colorWithAlphaComponent:0.7];
		cell.quoteBar.backgroundColor = [ink colorWithAlphaComponent:0.5];
		cell.quoteBar.frame = CGRectMake(12, 10, 3, quote.height);
		cell.quote.frame = CGRectMake(22, 10, quote.width, quote.height);
		y = quote.height + 14;
	}
	cell.photo.hidden = image == nil;
	cell.body.hidden = text.height == 0;
	cell.body.text = [self textFor:m];
	if (image) {
		cell.photo.frame = CGRectMake(0, y, 200, 200);
		[cell.photo fg_setURL:image placeholder:nil];
		cell.body.frame = CGRectMake(12, y + 204, 176, 28);
	} else {
		[cell.photo fg_setURL:nil placeholder:nil];
		cell.body.frame = CGRectMake(12, y + 10, text.width, text.height);
	}

	BOOL voice = [[FGUtil str:m[@"type"]] isEqualToString:@"Audio"] && !FGFlag(m[@"unsent"]);
	cell.playIcon.hidden = cell.playBar.hidden = cell.playTime.hidden = !voice;
	if (voice) {
		cell.playIcon.frame = CGRectMake(8, y + 8, 30, 30);
		cell.playBar.frame = CGRectMake(46, y + 22, bubble.width - 46 - 58, 3);
		cell.playTime.frame = CGRectMake(bubble.width - 54, y + 8, 44, 30);
		cell.playIcon.tintColor = cell.playTime.textColor = ink;
		cell.playBar.progressTintColor = ink;
		cell.playBar.trackTintColor = [ink colorWithAlphaComponent:0.25];
		[self showVoice:m in:cell];
	}

	NSMutableString *meta = [NSMutableString stringWithString:[self.timeFormat stringFromDate:[NSDate dateWithTimeIntervalSince1970:FGDbl(m[@"timestamp"]) / 1000]]];
	if ([m[FGState] isEqual:@"sending"]) meta = [L(@"Sending…") mutableCopy];
	if ([m[FGState] isEqual:@"failed"]) meta = [[@"⚠️ " stringByAppendingString:L(@"Not sent, tap to try again")] mutableCopy];
	if ([m[FGState] isEqual:@"waiting"]) meta = [[@"⏳ " stringByAppendingString:L(@"Waiting for the network")] mutableCopy];
	if ([m[@"reactions"] isKindOfClass:[NSArray class]] && [m[@"reactions"] count]) [meta appendString:@"  🔥"];
	UIFont *tiny = [UIFont systemFontOfSize:10];
	NSMutableAttributedString *line = [[NSMutableAttributedString alloc] initWithString:meta attributes:@{NSFontAttributeName: tiny, NSForegroundColorAttributeName: [FGTheme muted]}];
	if ([self showsReadAt:indexPath.row]) {
		[line appendAttributedString:[[NSAttributedString alloc] initWithString:@"  "]];
		[line appendAttributedString:[FGIcons text:@"checks" color:[FGIcons readColor] font:[UIFont systemFontOfSize:12]]];
		[line appendAttributedString:[[NSAttributedString alloc] initWithString:[@" " stringByAppendingString:L(@"Read")]
			attributes:@{NSFontAttributeName: tiny, NSForegroundColorAttributeName: [FGIcons readColor]}]];
	}
	cell.time.attributedText = line;
	cell.time.textAlignment = mine ? NSTextAlignmentRight : NSTextAlignmentLeft;
	cell.time.frame = CGRectMake(14, day + bubble.height + 5, W - 28, 14);

	if (indexPath.row == 0) [self loadOlder];
	return cell;
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)indexPath {
	NSDictionary *m = self.messages[indexPath.row];
	NSString *type = [FGUtil str:m[@"type"]];
	NSDictionary *b = [m[@"body"] isKindOfClass:[NSDictionary class]] ? m[@"body"] : @{};
	if (FGFlag(m[@"unsent"])) return;
	if (m[FGState]) { if ([m[FGState] isEqual:@"failed"] || [m[FGState] isEqual:@"waiting"]) [self retry:m]; return; }
	if ([type isEqualToString:@"Image"]) {
		// Ordinary chat photo: saving allowed (Free Grind feature).
		[self openPhoto:m];
	} else if ([type isEqualToString:@"ExpiringImage"]) {
		[self openOnce:m];
	} else if ([self isAlbum:type]) {
		NSString *albumId = [FGUtil str:b[@"albumId"]];
		if (!albumId.length) return;
		BOOL mine = [[FGUtil str:m[@"senderId"]] isEqualToString:self.myId];
		FGAlbumViewController *vc = [[FGAlbumViewController alloc] initWithAlbumId:albumId title:mine ? L(@"Album") : self.idleTitle mine:mine];
		if (!mine) { vc.ownerId = self.profileId; vc.ownerName = self.name; }
		// Ephemeral from what Grindr says of the share (a permanent album is not, whatever the message's date).
		NSNumber *end = [self albumEnd:m];
		vc.ephemeral = end ? end.doubleValue > 0 : [type hasPrefix:@"ExpiringAlbum"];
		vc.expires = end.doubleValue;
		[self.navigationController pushViewController:vc animated:YES];
	} else if ([type isEqualToString:@"Location"]) {
		if (!b[@"lat"] || !b[@"lon"]) return;
		[FGMaps open:CLLocationCoordinate2DMake(FGDbl(b[@"lat"]), FGDbl(b[@"lon"])) name:self.name from:self];
	} else if ([type isEqualToString:@"Audio"]) {
		[self toggleVoice:m];
	} else if ([type isEqualToString:@"Video"] || [type isEqualToString:@"NonExpiringVideo"]) {
		NSString *url = [FGUtil str:b[@"url"]];
		if (url.length) [self playMedia:url limited:NO];
		else [self openVideo:m];
	}
}

#pragma mark Voice messages

- (void)showVoice:(NSDictionary *)m in:(FGMessageCell *)cell {
	BOOL current = [self.voiceId isEqualToString:[FGUtil str:m[@"messageId"]]];
	NSDictionary *b = [m[@"body"] isKindOfClass:[NSDictionary class]] ? m[@"body"] : @{};
	double total = current && self.voice.duration > 0 ? self.voice.duration : FGDbl(b[@"length"]) / 1000;
	double at = current ? self.voice.currentTime : 0;
	cell.playIcon.image = [FGIcons named:current && self.voice.playing ? @"pause" : @"play"];
	[cell.playBar setProgress:total > 0 ? (float)MIN(1, at / total) : 0 animated:NO];
	NSInteger shown = (NSInteger)round(current && at > 0 ? at : total);
	cell.playTime.text = shown > 0 || current ? [NSString stringWithFormat:@"%ld:%02ld", (long)shown / 60, (long)shown % 60] : @"";
}

- (void)refreshVoice {
	NSUInteger row = self.voiceId ? [self rowOf:self.voiceId] : NSNotFound;
	if (row == NSNotFound) return;
	FGMessageCell *cell = [self.table cellForRowAtIndexPath:[NSIndexPath indexPathForRow:row inSection:0]];
	if (cell) [self showVoice:self.messages[row] in:cell];
}

- (void)stopVoice {
	if (!self.voice) return;
	[self.voice stop];
	self.voice.currentTime = 0;
	[self.voiceTimer invalidate];
	self.voiceTimer = nil;
	[self refreshVoice];
	self.voice = nil;
	self.voiceId = nil;
	[[AVAudioSession sharedInstance] setActive:NO withOptions:AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation error:nil];
	[[FGNotifier shared] enterForegroundAudio];
}

- (void)toggleVoice:(NSDictionary *)m {
	NSString *mid = [FGUtil str:m[@"messageId"]];
	if ([self.voiceId isEqualToString:mid] && self.voice) {
		self.voice.playing ? [self.voice pause] : [self.voice play];
		[self refreshVoice];
		return;
	}
	[self stopVoice];
	[self voiceOf:m done:^(NSData *data) { [self play:data of:mid]; }];
}

// The sound of a voice message: kept once loaded; its address lasts 15 minutes.
- (void)voiceOf:(NSDictionary *)m done:(void (^)(NSData *))done {
	NSString *mid = [FGUtil str:m[@"messageId"]];
	if (self.voices[mid]) { done(self.voices[mid]); return; }
	self.busy = L(@"Loading…");
	void (^fetch)(NSString *) = ^(NSString *url) {
		[[FGCore shared] fetchMedia:url video:NO completion:^(NSData *data) {
			dispatch_async(dispatch_get_main_queue(), ^{
				self.busy = nil;
				if (!data.length) { [FGUtil alert:self title:L(@"Could not load the media") message:nil]; return; }
				if (!self.voices) self.voices = [NSMutableDictionary dictionary];
				self.voices[mid] = data;
				done(data);
			});
		}];
	};
	NSDictionary *b = [m[@"body"] isKindOfClass:[NSDictionary class]] ? m[@"body"] : @{};
	NSString *url = [FGUtil str:b[@"url"]];
	double end = FGDbl(b[@"expiresAt"]) / 1000;
	if (url.length && (end <= 0 || end > [[NSDate date] timeIntervalSince1970] + 10)) { fetch(url); return; }
	[FGAPI message:mid in:self.conversationId completion:^(id json, NSInteger status, NSError *error) {
		NSString *fresh = [FGUtil str:[FGUtil value:json path:@"message.body.url"]];
		if (fresh.length) { fetch(fresh); return; }
		self.busy = nil;
		[FGUtil alert:self title:L(@"Could not load the media") message:error.localizedDescription];
	}];
}

// An ordinary chat photo, straight into Photos (as Android's menu does; same steps as FGPhotoViewer's save).
- (void)savePhoto:(NSDictionary *)m {
	NSString *url = [FGUtil str:[FGUtil value:m path:@"body.url"]];
	[[FGImageLoader shared] loadData:url completion:^(NSData *data) {
		dispatch_async(dispatch_get_main_queue(), ^{
			if (!data) { [FGUtil alert:self title:L(@"Could not load the photo") message:nil]; return; }
			[PHPhotoLibrary requestAuthorization:^(PHAuthorizationStatus status) {
				if (status != PHAuthorizationStatusAuthorized) {
					dispatch_async(dispatch_get_main_queue(), ^{ [FGUtil alert:self title:L(@"No access to Photos") message:L(@"Allow it in Settings → Privacy → Photos.")]; });
					return;
				}
				[[PHPhotoLibrary sharedPhotoLibrary] performChanges:^{
					PHAssetCreationRequest *req = [PHAssetCreationRequest creationRequestForAsset];
					[req addResourceWithType:PHAssetResourceTypePhoto data:data options:nil];
				} completionHandler:^(BOOL success, NSError *error) {
					dispatch_async(dispatch_get_main_queue(), ^{
						[FGUtil alert:self title:success ? L(@"Saved to Photos") : L(@"Not saved") message:error.localizedDescription];
					});
				}];
			}];
		});
	}];
}

// Long press on a voice message: a file, to keep in Files or send elsewhere.
- (void)saveVoice:(NSDictionary *)m {
	[self voiceOf:m done:^(NSData *data) {
		NSDateFormatter *f = [NSDateFormatter new];
		f.dateFormat = @"yyyy-MM-dd HH.mm";
		NSString *who = [[FGUtil str:m[@"senderId"]] isEqualToString:self.myId] ? L(@"Me") : (self.name.length ? self.name : L(@"Someone"));
		who = [[who componentsSeparatedByCharactersInSet:[[NSCharacterSet alphanumericCharacterSet] invertedSet]] componentsJoinedByString:@" "];
		NSString *file = [NSString stringWithFormat:@"%@ %@ %@.aac", L(@"Voice message"), who,
			[f stringFromDate:[NSDate dateWithTimeIntervalSince1970:FGDbl(m[@"timestamp"]) / 1000]]];
		NSURL *url = [NSURL fileURLWithPath:[NSTemporaryDirectory() stringByAppendingPathComponent:file]];
		if (![data writeToURL:url atomically:YES]) { [FGUtil alert:self title:L(@"Not saved") message:nil]; return; }
		UIActivityViewController *share = [[UIActivityViewController alloc] initWithActivityItems:@[url] applicationActivities:nil];
		share.popoverPresentationController.sourceView = self.view;
		share.popoverPresentationController.sourceRect = CGRectMake(CGRectGetMidX(self.view.bounds), CGRectGetMidY(self.view.bounds), 1, 1);
		[self presentViewController:share animated:YES completion:nil];
	}];
}

- (void)play:(NSData *)data of:(NSString *)mid {
	AVAudioSession *session = [AVAudioSession sharedInstance];
	[session setCategory:AVAudioSessionCategoryPlayback error:nil];
	[session setActive:YES error:nil];
	// Raw AAC says nothing about itself: name it from its first bytes.
	const uint8_t *b = data.bytes;
	NSString *hint = data.length > 12 && b[0] == 0xFF && (b[1] & 0xF6) == 0xF0 ? @"public.aac-audio"
		: data.length > 12 && memcmp(b + 4, "ftyp", 4) == 0 ? AVFileTypeAppleM4A : nil;
	NSError *error = nil;
	self.voice = [[AVAudioPlayer alloc] initWithData:data fileTypeHint:hint error:&error];
	if (!self.voice || ![self.voice play]) {
		self.voice = nil;
		[FGJournal record:@"voice.play" payload:@{@"error": error.localizedDescription ?: @"", @"bytes": @(data.length), @"start": [[data subdataWithRange:NSMakeRange(0, MIN((NSUInteger)8, data.length))] description]}];
		[FGUtil alert:self title:L(@"This voice message can't be played") message:error.localizedDescription];
		return;
	}
	self.voiceId = mid;
	__weak typeof(self) me = self;
	self.voiceTimer = [NSTimer scheduledTimerWithTimeInterval:0.2 repeats:YES block:^(NSTimer *t) {
		if (!me) { [t invalidate]; return; }
		if (!me.voice.playing && me.voice.currentTime == 0) [me stopVoice]; else [me refreshVoice];
	}];
	[self refreshVoice];
}

- (void)doubleTapped:(UITapGestureRecognizer *)g {
	NSIndexPath *ip = [self.table indexPathForRowAtPoint:[g locationInView:self.table]];
	if (ip) [self react:self.messages[ip.row]];
}

- (void)react:(NSDictionary *)m {
	if (m[FGState] || FGFlag(m[@"unsent"]) || [[FGUtil str:m[@"senderId"]] isEqualToString:self.myId]) return;
	if ([m[@"reactions"] isKindOfClass:[NSArray class]] && [m[@"reactions"] count]) return;
	[FGAPI react:self.conversationId messageId:[FGUtil str:m[@"messageId"]] completion:^(id j, NSInteger s, NSError *e) { [self loadLatest]; }];
}

// The address is asked once, at the first opening; the picture then stays in
// memory so it can be seen again until this conversation is closed.
- (void)openOnce:(NSDictionary *)m {
	NSString *mid = [FGUtil str:m[@"messageId"]];
	if ([self.opening containsObject:mid]) return;
	if (self.opened[mid]) { [self showOnce:self.opened[mid]]; return; }
	// Own messages always open (no server-side view-count for the sender).
	BOOL mine = [[FGUtil str:m[@"senderId"]] isEqualToString:self.myId];
	if (!mine && ![self canOpen:m]) return;
	[self.opening addObject:mid];
	self.busy = L(@"Loading…");
	void (^failed)(NSString *) = ^(NSString *why) {
		[self.opening removeObject:mid];
		self.busy = nil;
		[FGUtil alert:self title:L(@"Could not load the photo") message:why];
	};
	void (^fetch)(NSString *) = ^(NSString *url) {
		[[FGCore shared] fetchMedia:url video:NO completion:^(NSData *data) {
			UIImage *image = data ? [UIImage imageWithData:data] : nil;
			dispatch_async(dispatch_get_main_queue(), ^{
				if (!image) { failed(L(@"Tap it again to try once more.")); return; }
				[self.opening removeObject:mid];
				self.busy = nil;
				self.opened[mid] = image;
				[self.table reloadData];
				[self showOnce:image];
			});
		}];
	};
	// Grindr counts the opening as soon as it gives the address: kept, so that a photo that fails
	// to load can still be tried again while the conversation is open.
	if (self.onceURLs[mid]) { fetch(self.onceURLs[mid]); return; }
	[FGAPI message:mid in:self.conversationId completion:^(id json, NSInteger status, NSError *error) {
		NSString *url = [FGUtil str:[FGUtil value:json path:@"message.body.url"]];
		if (!url.length) url = [FGUtil str:[FGUtil value:json path:@"body.url"]];
		if (error || !url.length) { failed(error.localizedDescription ?: L(@"It was already opened.")); return; }
		dispatch_async(dispatch_get_main_queue(), ^{ self.onceURLs[mid] = url; fetch(url); });
	}];
}

- (void)showOnce:(UIImage *)image {
	[self presentViewController:[[FGPhotoViewer alloc] initWithImage:image] animated:YES completion:nil];
}

// Received videos have no address in the list either.
- (void)openVideo:(NSDictionary *)m {
	NSDictionary *b = [m[@"body"] isKindOfClass:[NSDictionary class]] ? m[@"body"] : @{};
	if ([[FGUtil str:m[@"senderId"]] isEqualToString:self.myId]) return;
	if ([b[@"viewsRemaining"] isKindOfClass:[NSNumber class]] && FGInt(b[@"viewsRemaining"]) == 0) {
		[FGUtil alert:self title:L(@"No views left for this video") message:nil];
		return;
	}
	BOOL limited = [b[@"maxViews"] isKindOfClass:[NSNumber class]];
	NSString *mid = [FGUtil str:m[@"messageId"]], *cid = self.conversationId;
	[self showVideo:^(void (^done)(NSURL *)) {
		[FGAPI message:mid in:cid completion:^(id json, NSInteger status, NSError *error) {
			NSString *url = [FGUtil str:[FGUtil value:json path:@"message.body.url"]];
			if (!url.length) { done(nil); return; }
			[FGChatViewController fetchVideo:url limited:limited done:done];
		}];
	} share:!limited];
}

// The player opens at once and shows its own loading.
// limited: a video with a number of views is only played, never shared.
- (void)playMedia:(NSString *)url limited:(BOOL)limited {
	[self showVideo:^(void (^done)(NSURL *)) { [FGChatViewController fetchVideo:url limited:limited done:done]; } share:!limited];
}

- (void)showVideo:(void (^)(void (^)(NSURL *)))loader share:(BOOL)share {
	[self presentViewController:[[FGVideoViewer alloc] initWithLoader:loader allowShare:share] animated:YES completion:nil];
}

+ (void)fetchVideo:(NSString *)url limited:(BOOL)limited done:(void (^)(NSURL *))done {
	void (^keep)(NSData *) = ^(NSData *data) {
		// Always a video extension: with .m4a (chosen before from the link, which often has none) AVPlayer
		// treated the file as sound only and the video stayed black. QuickTime files keep their own.
		NSString *ext = @"mp4";
		if (data.length >= 12) {
			char brand[5] = {0};
			[data getBytes:brand range:NSMakeRange(8, 4)];
			if (strncmp(brand, "qt  ", 4) == 0) ext = @"mov";
		}
		NSString *path = [NSTemporaryDirectory() stringByAppendingPathComponent:[NSString stringWithFormat:@"fg-%@.%@", [FGUtil uuid], ext]];
		done(data && [data writeToFile:path atomically:YES] ? [NSURL fileURLWithPath:path] : nil);
	};
	if (limited) [[FGCore shared] fetchMedia:url video:YES completion:keep];
	else [[FGImageLoader shared] loadData:url completion:keep];
}

- (UIViewController *)documentInteractionControllerViewControllerForPreview:(UIDocumentInteractionController *)controller { return self; }

- (void)translate:(NSString *)mid {
	NSString *language = [[FGLanguage code] componentsSeparatedByString:@"-"].firstObject;
	[FGAPI translate:self.conversationId messageId:mid to:language completion:^(id json, NSInteger status, NSError *error) {
		NSString *text = [FGUtil str:[FGUtil value:json path:@"translatedText"]];
		if (error || !text.length) {
			[FGUtil alert:self title:L(@"Translation unavailable")
				message:status == 402 || status == 403 ? L(@"Grindr keeps translation for its subscribers.") : error.localizedDescription];
			return;
		}
		self.translations[mid] = text;
		[self.table reloadData];
	}];
}

#pragma mark Going to a quoted message

- (void)quoteTapped:(UITapGestureRecognizer *)g {
	NSString *mid = g.view.accessibilityIdentifier;
	if (!mid.length) return;
	NSUInteger row = [self.messages indexOfObjectPassingTest:^BOOL(NSDictionary *m, NSUInteger i, BOOL *stop) { return [[FGUtil str:m[@"messageId"]] isEqualToString:mid]; }];
	if (row == NSNotFound) {
		[FGUtil alert:self title:L(@"Message not found") message:L(@"It is further back in the conversation, or it was deleted. Scroll up to load older messages.")];
		return;
	}
	NSIndexPath *ip = [NSIndexPath indexPathForRow:row inSection:0];
	[self.table scrollToRowAtIndexPath:ip atScrollPosition:UITableViewScrollPositionMiddle animated:YES];
	// A short flash, so the eye finds it.
	dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (int64_t)(0.4 * NSEC_PER_SEC)), dispatch_get_main_queue(), ^{
		UITableViewCell *cell = [self.table cellForRowAtIndexPath:ip];
		if (!cell) return;
		UIView *flash = [[UIView alloc] initWithFrame:cell.bounds];
		flash.backgroundColor = [[FGTheme accent] colorWithAlphaComponent:0.25];
		flash.userInteractionEnabled = NO;
		[cell addSubview:flash];
		[UIView animateWithDuration:0.9 delay:0.3 options:0 animations:^{ flash.alpha = 0; } completion:^(BOOL f) { [flash removeFromSuperview]; }];
	});
}

#pragma mark Swipe to reply

// Only a pull to the right, mostly sideways, away from the screen's left edge
// (that one goes back), on a message that can be answered.
- (BOOL)gestureRecognizerShouldBegin:(UIGestureRecognizer *)g {
	if (g != self.swipe) return YES;
	CGPoint v = [self.swipe velocityInView:self.table];
	if (v.x <= 0 || fabs(v.x) < fabs(v.y) * 1.5) return NO;
	if ([self.swipe locationInView:self.view].x < 30 || self.table.isEditing) return NO;
	NSIndexPath *ip = [self.table indexPathForRowAtPoint:[self.swipe locationInView:self.table]];
	if (!ip || ip.row >= (NSInteger)self.messages.count) return NO;
	NSDictionary *m = self.messages[ip.row];
	return !m[FGState] && !FGFlag(m[@"unsent"]) && [FGUtil str:m[@"messageId"]].length;
}

- (BOOL)gestureRecognizer:(UIGestureRecognizer *)g shouldRecognizeSimultaneouslyWithGestureRecognizer:(UIGestureRecognizer *)other {
	return NO;
}

- (void)swiped:(UIPanGestureRecognizer *)g {
	CGFloat limit = 70;
	if (g.state == UIGestureRecognizerStateBegan) {
		NSIndexPath *ip = [self.table indexPathForRowAtPoint:[g locationInView:self.table]];
		self.swiped = ip ? [self.table cellForRowAtIndexPath:ip] : nil;
		self.swipeArmed = NO;
		if (self.swiped) {
			[self.swiped insertSubview:self.swipeArrow belowSubview:self.swiped.contentView];
			self.swipeArrow.center = CGPointMake(22, CGRectGetMidY(self.swiped.bounds));
		}
		return;
	}
	UITableViewCell *cell = self.swiped;
	if (!cell) return;
	CGFloat x = MAX(0, [g translationInView:self.table].x);
	x = x <= limit ? x : limit + (x - limit) * 0.25;   // harder to pull past the point
	if (g.state == UIGestureRecognizerStateChanged) {
		cell.contentView.transform = CGAffineTransformMakeTranslation(x, 0);
		self.swipeArrow.alpha = MIN(1, x / limit);
		BOOL armed = x >= limit;
		if (armed != self.swipeArmed) {
			self.swipeArmed = armed;
			self.swipeArrow.tintColor = armed ? [FGTheme accent] : [FGTheme muted];
			if (armed) {
				if (@available(iOS 10.0, *)) [[UIImpactFeedbackGenerator new] impactOccurred];
			}
		}
		return;
	}
	BOOL answer = g.state == UIGestureRecognizerStateEnded && self.swipeArmed;
	NSIndexPath *ip = [self.table indexPathForCell:cell];
	self.swiped = nil;
	self.swipeArmed = NO;
	[UIView animateWithDuration:0.2 animations:^{
		cell.contentView.transform = CGAffineTransformIdentity;
		self.swipeArrow.alpha = 0;
	} completion:^(BOOL f) {
		[self.swipeArrow removeFromSuperview];
		self.swipeArrow.tintColor = [FGTheme muted];
	}];
	if (answer && ip && ip.row < (NSInteger)self.messages.count) [self reply:self.messages[ip.row]];
}

- (void)longPress:(UILongPressGestureRecognizer *)g {
	if (g.state != UIGestureRecognizerStateBegan) return;
	NSIndexPath *ip = [self.table indexPathForRowAtPoint:[g locationInView:self.table]];
	if (!ip) return;
	NSDictionary *m = self.messages[ip.row];
	NSString *mid = [FGUtil str:m[@"messageId"]];
	BOOL mine = [[FGUtil str:m[@"senderId"]] isEqualToString:self.myId];
	if (m[FGState]) { if ([m[FGState] isEqual:@"failed"] || [m[FGState] isEqual:@"waiting"]) [self retry:m]; return; }
	UIAlertController *a = [UIAlertController alertControllerWithTitle:nil message:nil preferredStyle:UIAlertControllerStyleActionSheet];
	if (!FGFlag(m[@"unsent"])) {
		[a addAction:[UIAlertAction actionWithTitle:L(@"Reply") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { [self reply:m]; }]];
	}
	if ([[FGUtil str:m[@"type"]] isEqualToString:@"Text"]) {
		[a addAction:[UIAlertAction actionWithTitle:L(@"Copy") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			[UIPasteboard generalPasteboard].string = [self originalTextFor:m];
		}]];
		[a addAction:[UIAlertAction actionWithTitle:L(@"Add to saved phrases") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			[FGPhrases add:[self originalTextFor:m]];
		}]];
		if (!mine && !self.translations[mid]) {
			[a addAction:[UIAlertAction actionWithTitle:L(@"Translate") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { [self translate:mid]; }]];
		}
	}
	if ([[FGUtil str:m[@"type"]] isEqualToString:@"Image"] && [FGUtil str:[FGUtil value:m path:@"body.url"]].length && !FGFlag(m[@"unsent"])) {
		[a addAction:[UIAlertAction actionWithTitle:L(@"Save the photo") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { [self savePhoto:m]; }]];
	}
	if ([[FGUtil str:m[@"type"]] isEqualToString:@"Audio"] && !FGFlag(m[@"unsent"])) {
		[a addAction:[UIAlertAction actionWithTitle:L(@"Save the voice message") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { [self saveVoice:m]; }]];
	}
	if (!mine) {
		[a addAction:[UIAlertAction actionWithTitle:L(@"🔥 React") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			[self react:m];
		}]];
	}
	if (mine && !FGFlag(m[@"unsent"])) {
		[a addAction:[UIAlertAction actionWithTitle:L(@"Unsend for everyone") style:UIAlertActionStyleDestructive handler:^(UIAlertAction *x) {
			// Confirmation (mirrors Open Grind). Sent once the user confirms.
			UIAlertController *ask = [UIAlertController alertControllerWithTitle:L(@"Unsend for everyone?")
				message:L(@"The message is removed from the other person's conversation too. This can't be undone.")
				preferredStyle:UIAlertControllerStyleAlert];
			[ask addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
			[ask addAction:[UIAlertAction actionWithTitle:L(@"Unsend") style:UIAlertActionStyleDestructive handler:^(UIAlertAction *y) {
				// With Honduras on: refresh(Honduras) → unsend → refresh(nil).
				// With it off: unsend straight, and 402 falls back to "keep it
				// for yourself" as before.
				[[FGHonduras shared] wrap:^(void (^done)(void)) {
					[FGAPI unsendMessage:self.conversationId messageId:mid completion:^(id j, NSInteger s, NSError *e) {
						if (s == 402) [FGUtil alert:self title:L(@"Unsend for everyone") message:L(@"Grindr keeps this for its subscribers. You can still delete the message for yourself, or turn on \"Unsend for everyone (Honduras)\" in Me → Privacy.")];
						else if (e) [FGUtil alert:self title:L(@"Failed") message:e.localizedDescription];
						done();
					}];
				} then:^{ [self loadLatest]; }];
			}]];
			[self presentViewController:ask animated:YES completion:nil];
		}]];
	}
	[a addAction:[UIAlertAction actionWithTitle:L(@"Delete for me") style:UIAlertActionStyleDestructive handler:^(UIAlertAction *x) {
		[FGAPI deleteMessage:self.conversationId messageId:mid completion:^(id j, NSInteger s, NSError *e) {
			if (e) { [FGUtil alert:self title:L(@"Failed") message:e.localizedDescription]; return; }
			[self.messages removeObject:m];
			[self.table reloadData];
		}];
	}]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[FGActions present:a from:self];
}

@end

#pragma mark - Photos received in a conversation

@interface FGReceivedPhotosViewController ()
@property (nonatomic, copy) NSString *conversationId;
@property (nonatomic, copy) NSString *profileId;
@property (nonatomic, copy) NSString *name;
@property (nonatomic, strong) NSArray<NSString *> *urls;
@property (nonatomic, strong) NSArray<NSDictionary *> *albums;
@property (nonatomic) NSInteger loading;
@property (nonatomic, strong) UILabel *note;
@end

@implementation FGReceivedPhotosViewController

- (instancetype)initWithConversationId:(NSString *)conversationId profileId:(NSString *)profileId name:(NSString *)name {
	UICollectionViewFlowLayout *layout = [UICollectionViewFlowLayout new];
	CGFloat side = floor(([UIScreen mainScreen].bounds.size.width - 16) / 3);
	layout.itemSize = CGSizeMake(side, side);
	layout.minimumInteritemSpacing = 4;
	layout.minimumLineSpacing = 4;
	layout.sectionInset = UIEdgeInsetsMake(4, 4, 4, 4);
	layout.headerReferenceSize = CGSizeMake(100, 34);
	if ((self = [super initWithCollectionViewLayout:layout])) {
		_conversationId = [conversationId copy];
		_profileId = [profileId copy];
		_name = [name copy];
	}
	return self;
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = L(@"Photos and albums");
	self.collectionView.backgroundColor = [FGTheme background];
	self.collectionView.alwaysBounceVertical = YES;
	[self.collectionView registerClass:[UICollectionReusableView class] forSupplementaryViewOfKind:UICollectionElementKindSectionHeader withReuseIdentifier:@"h"];
	[self.collectionView registerClass:[UICollectionViewCell class] forCellWithReuseIdentifier:@"c"];
	self.note = [FGTheme label:15 weight:UIFontWeightRegular color:[FGTheme muted]];
	self.note.translatesAutoresizingMaskIntoConstraints = YES;
	self.note.textAlignment = NSTextAlignmentCenter;
	self.note.numberOfLines = 0;
	self.note.text = L(@"Loading…");
	self.collectionView.backgroundView = self.note;
	self.loading = 2;
	[FGAPI sharedAlbumsOf:self.profileId completion:^(id json, NSInteger status, NSError *error) {
		self.albums = FGDicts([FGUtil value:json path:@"albums"]);
		[self loaded:error];
	}];
	[FGAPI receivedPhotos:self.conversationId completion:^(id json, NSInteger status, NSError *error) {
		NSMutableArray *urls = [NSMutableArray array];
		for (NSDictionary *i in FGDicts([FGUtil value:json path:@"images"])) if ([FGUtil str:i[@"url"]].length) [urls addObject:[FGUtil str:i[@"url"]]];
		self.urls = urls;
		self.navigationItem.rightBarButtonItem = urls.count ? [[UIBarButtonItem alloc] initWithTitle:L(@"Save all") style:UIBarButtonItemStylePlain target:self action:@selector(saveAll)] : nil;
		[self loaded:error];
	}];
}

// The photos received here, one after the other. Albums stay in the app.
- (void)saveAll {
	NSArray *urls = self.urls;
	[FGActions confirm:[NSString stringWithFormat:L(@"Save %lu photo(s) to Photos?"), (unsigned long)urls.count] message:L(@"Albums are not saved.") button:L(@"Save") from:self action:^{
		[PHPhotoLibrary requestAuthorization:^(PHAuthorizationStatus status) {
			dispatch_async(dispatch_get_main_queue(), ^{
				if (status != PHAuthorizationStatusAuthorized) { [FGUtil alert:self title:L(@"No access to Photos") message:L(@"Allow it in Settings → Privacy → Photos.")]; return; }
				self.navigationItem.rightBarButtonItem.enabled = NO;
				[self save:urls from:0 saved:0];
			});
		}];
	}];
}

- (void)save:(NSArray<NSString *> *)urls from:(NSUInteger)i saved:(NSUInteger)saved {
	if (i >= urls.count) {
		self.navigationItem.rightBarButtonItem.enabled = YES;
		self.title = L(@"Photos and albums");
		[FGUtil alert:self title:[NSString stringWithFormat:L(@"%lu of %lu photo(s) saved"), (unsigned long)saved, (unsigned long)urls.count] message:nil];
		return;
	}
	self.title = [NSString stringWithFormat:@"%lu / %lu", (unsigned long)i + 1, (unsigned long)urls.count];
	[[FGImageLoader shared] loadData:urls[i] completion:^(NSData *data) {
		if (!data) { dispatch_async(dispatch_get_main_queue(), ^{ [self save:urls from:i + 1 saved:saved]; }); return; }
		[[PHPhotoLibrary sharedPhotoLibrary] performChanges:^{
			[[PHAssetCreationRequest creationRequestForAsset] addResourceWithType:PHAssetResourceTypePhoto data:data options:nil];
		} completionHandler:^(BOOL success, NSError *error) {
			dispatch_async(dispatch_get_main_queue(), ^{ [self save:urls from:i + 1 saved:saved + (success ? 1 : 0)]; });
		}];
	}];
}

- (void)loaded:(NSError *)error {
	self.loading--;
	BOOL empty = !self.urls.count && !self.albums.count;
	self.note.text = !empty ? nil : self.loading ? L(@"Loading…") : error ? error.localizedDescription : L(@"No photo nor album received here.");
	[self.collectionView reloadData];
}

- (NSInteger)numberOfSectionsInCollectionView:(UICollectionView *)cv { return 2; }

- (NSInteger)collectionView:(UICollectionView *)cv numberOfItemsInSection:(NSInteger)section { return section == 0 ? self.albums.count : self.urls.count; }

- (CGSize)collectionView:(UICollectionView *)cv layout:(UICollectionViewLayout *)layout referenceSizeForHeaderInSection:(NSInteger)section {
	return [self collectionView:cv numberOfItemsInSection:section] ? CGSizeMake(100, 34) : CGSizeZero;
}

- (UICollectionReusableView *)collectionView:(UICollectionView *)cv viewForSupplementaryElementOfKind:(NSString *)kind atIndexPath:(NSIndexPath *)ip {
	UICollectionReusableView *v = [cv dequeueReusableSupplementaryViewOfKind:kind withReuseIdentifier:@"h" forIndexPath:ip];
	UILabel *l = [v viewWithTag:5];
	if (!l) {
		l = [[UILabel alloc] initWithFrame:CGRectMake(8, 6, cv.bounds.size.width - 16, 24)];
		l.tag = 5;
		l.font = [UIFont systemFontOfSize:15 weight:UIFontWeightSemibold];
		l.textColor = [FGTheme text];
		[v addSubview:l];
	}
	l.text = ip.section == 0 ? L(@"Albums shared with you") : L(@"Photos received here");
	return v;
}

- (UICollectionViewCell *)collectionView:(UICollectionView *)cv cellForItemAtIndexPath:(NSIndexPath *)ip {
	UICollectionViewCell *cell = [cv dequeueReusableCellWithReuseIdentifier:@"c" forIndexPath:ip];
	UIImageView *iv = [cell.contentView viewWithTag:7];
	if (!iv) {
		iv = [[UIImageView alloc] initWithFrame:cell.contentView.bounds];
		iv.tag = 7;
		iv.contentMode = UIViewContentModeScaleAspectFill;
		iv.clipsToBounds = YES;
		iv.layer.cornerRadius = 6;
		iv.backgroundColor = [FGTheme surface2];
		[cell.contentView addSubview:iv];
	}
	UILabel *label = [cell.contentView viewWithTag:8];
	if (!label) {
		CGRect b = cell.contentView.bounds;
		label = [[UILabel alloc] initWithFrame:CGRectMake(0, b.size.height - 22, b.size.width, 22)];
		label.tag = 8;
		label.font = [UIFont systemFontOfSize:11 weight:UIFontWeightMedium];
		label.textColor = [UIColor whiteColor];
		label.textAlignment = NSTextAlignmentCenter;
		label.backgroundColor = [UIColor colorWithWhite:0 alpha:0.55];
		[cell.contentView addSubview:label];
	}
	label.hidden = ip.section != 0;
	if (ip.section == 0) {
		NSDictionary *a = self.albums[ip.item];
		NSDictionary *first = FGDicts(a[@"content"]).firstObject ?: a[@"coverContent"];
		NSString *cover = [FGUtil str:[first isKindOfClass:[NSDictionary class]] ? first[@"thumbUrl"] ?: first[@"coverUrl"] ?: first[@"location"] : nil];
		[iv fg_setURL:cover.length ? cover : nil placeholder:cover.length ? nil : [FGIcons named:@"album" color:[FGTheme muted]]];
		iv.contentMode = cover.length ? UIViewContentModeScaleAspectFill : UIViewContentModeCenter;
		NSString *name = [FGUtil str:a[@"albumName"]];
		NSInteger count = FGAlbumCount(a[@"contentCount"]);
		label.text = [NSString stringWithFormat:@"%@%@", name.length ? name : L(@"Album"), count ? [NSString stringWithFormat:@" (%ld)", (long)count] : @""];
		return cell;
	}
	iv.contentMode = UIViewContentModeScaleAspectFill;
	[iv fg_setURL:self.urls[ip.item] placeholder:nil];
	return cell;
}

- (void)collectionView:(UICollectionView *)cv didSelectItemAtIndexPath:(NSIndexPath *)ip {
	if (ip.section == 0) {
		NSDictionary *a = self.albums[ip.item];
		FGAlbumViewController *vc = [[FGAlbumViewController alloc] initWithAlbumId:[FGUtil str:a[@"albumId"]] title:self.name mine:NO];
		vc.ownerId = self.profileId;
		vc.ownerName = self.name;
		[self.navigationController pushViewController:vc animated:YES];
		return;
	}
	// Ordinary chat photos: same rule as in the conversation, saving allowed.
	[self presentViewController:[[FGPhotoViewer alloc] initWithURLs:self.urls index:ip.item allowSave:YES] animated:YES completion:nil];
}

@end

#pragma mark - Outbox

NSString *const FGOutboxChangedNotification = @"FGOutboxChangedNotification";

// Messages on their way, kept on the phone until Grindr has them. Sending goes on after the
// conversation is closed (and for a while after the app goes to the background); a message that
// could not leave because the phone was offline (or Grindr did not answer) waits and leaves by
// itself when it can: at the next opening, when the real-time connection comes back, every 30
// seconds while the app is open, and with the background check. A message that Grindr refused
// (too far, a limit of free accounts…) waits for the user, with the way to send it again.
@interface FGOutbox ()
@property (nonatomic, strong) NSMutableArray<NSMutableDictionary *> *items;
@property (nonatomic, strong) NSMutableDictionary<NSString *, NSMutableDictionary *> *overLive;   // sent over the real-time connection, until answered
@property (nonatomic, strong, nullable) NSTimer *tick;
@end

@implementation FGOutbox

+ (instancetype)shared {
	static FGOutbox *s;
	static dispatch_once_t once;
	dispatch_once(&once, ^{ s = [FGOutbox new]; });
	return s;
}

- (instancetype)init {
	if ((self = [super init])) {
		_items = [NSMutableArray array];
		_overLive = [NSMutableDictionary dictionary];
		NSString *saved = [[NSUserDefaults standardUserDefaults] stringForKey:@"fg.outbox"];
		id list = saved.length ? [NSJSONSerialization JSONObjectWithData:[saved dataUsingEncoding:NSUTF8StringEncoding] options:NSJSONReadingMutableContainers error:nil] : nil;
		for (id m in ([list isKindOfClass:[NSArray class]] ? list : @[])) if ([m isKindOfClass:[NSDictionary class]]) [_items addObject:[m mutableCopy]];
		// Left "sending" when the app was closed: it waits, and leaves as soon as it can.
		for (NSMutableDictionary *m in _items) if ([m[@"state"] isEqual:@"sending"]) m[@"state"] = @"waiting";
	}
	return self;
}

- (void)save {
	NSData *data = [NSJSONSerialization dataWithJSONObject:self.items options:0 error:nil];
	[[NSUserDefaults standardUserDefaults] setObject:data ? [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding] : @"[]" forKey:@"fg.outbox"];
}

- (NSMutableDictionary *)find:(NSString *)ref {
	for (NSMutableDictionary *m in self.items) if ([[FGUtil str:m[@"ref"]] isEqualToString:ref]) return m;
	return nil;
}

- (void)changed:(NSDictionary *)m stored:(nullable NSDictionary *)stored {
	[self save];
	NSMutableDictionary *info = [@{@"conversation": [FGUtil str:m[@"conversation"]] ?: @"", @"ref": [FGUtil str:m[@"ref"]] ?: @""} mutableCopy];
	if (stored) info[@"stored"] = stored;
	[[NSNotificationCenter defaultCenter] postNotificationName:FGOutboxChangedNotification object:nil userInfo:info];
	[self keepTicking];
}

- (NSArray<NSDictionary *> *)itemsFor:(NSString *)conversationId {
	NSMutableArray *list = [NSMutableArray array];
	for (NSDictionary *m in self.items) if ([[FGUtil str:m[@"conversation"]] isEqualToString:conversationId]) [list addObject:[m copy]];
	return list;
}

- (void)watch {
	[[NSNotificationCenter defaultCenter] addObserver:self selector:@selector(live:) name:FGWSEventNotification object:nil];
	[[NSNotificationCenter defaultCenter] addObserver:self selector:@selector(resume) name:UIApplicationDidBecomeActiveNotification object:nil];
	[self resume];
}

// Every 30 seconds while something waits and the app is open.
- (void)keepTicking {
	BOOL waits = NO;
	for (NSDictionary *m in self.items) if ([m[@"state"] isEqual:@"waiting"]) { waits = YES; break; }
	if (!waits) { [self.tick invalidate]; self.tick = nil; return; }
	if (self.tick) return;
	__weak typeof(self) weakSelf = self;
	self.tick = [NSTimer scheduledTimerWithTimeInterval:30 repeats:YES block:^(NSTimer *t) {
		if ([UIApplication sharedApplication].applicationState == UIApplicationStateActive) [weakSelf resume];
	}];
}

- (void)send:(NSDictionary *)item {
	NSMutableDictionary *m = [item mutableCopy];
	m[@"state"] = @"sending";
	[self.items addObject:m];
	[self changed:m stored:nil];
	[self attempt:m then:nil];
}

- (void)resume {
	if (![FGCore shared].hasSession) return;
	for (NSMutableDictionary *m in [self.items copy]) {
		if (![m[@"state"] isEqual:@"waiting"]) continue;
		m[@"state"] = @"sending";
		[self changed:m stored:nil];
		[self attempt:m then:nil];
	}
}

- (void)retry:(NSString *)ref then:(void (^)(void))then {
	NSMutableDictionary *m = [self find:ref];
	if (!m) { if (then) then(); return; }
	m[@"state"] = @"sending";
	[m removeObjectForKey:@"why"];
	[m removeObjectForKey:@"status"];
	[self changed:m stored:nil];
	[self attempt:m then:then];
}

- (void)remove:(NSString *)ref {
	NSMutableDictionary *m = [self find:ref];
	if (!m) return;
	[self.items removeObject:m];
	[self changed:m stored:nil];
}

- (NSDictionary *)outbound:(NSDictionary *)m {
	NSMutableDictionary *o = [@{@"type": m[@"type"] ?: @"", @"target": @{@"type": @"Direct", @"targetId": @([FGUtil str:m[@"profile"]].longLongValue)},
		@"body": m[@"body"] ?: @{}, @"ref": m[@"ref"] ?: @""} mutableCopy];
	if ([m[@"quoted"] isKindOfClass:[NSDictionary class]]) o[@"replyToMessageId"] = m[@"quoted"][@"messageId"];
	return o;
}

// Over the real-time connection while it is up (the only way that takes a quote), otherwise as a
// normal request. Time is asked from iOS so that leaving the app does not cut a send short.
- (void)attempt:(NSMutableDictionary *)m then:(void (^)(void))then {
	__block UIBackgroundTaskIdentifier task = [[UIApplication sharedApplication] beginBackgroundTaskWithExpirationHandler:^{
		[[UIApplication sharedApplication] endBackgroundTask:task]; task = UIBackgroundTaskInvalid;
	}];
	void (^finish)(void) = ^{
		if (then) then();
		if (task != UIBackgroundTaskInvalid) { [[UIApplication sharedApplication] endBackgroundTask:task]; task = UIBackgroundTaskInvalid; }
	};
	NSString *ref = [FGUtil str:m[@"ref"]];
	BOOL quoted = [m[@"quoted"] isKindOfClass:[NSDictionary class]];
	// Not over the live connection during a Honduras session: it keeps the entitlements of the
	// session it was opened with, so a view-once would still be refused (Open Grind rc.3 fix).
	BOOL live = [FGCore shared].wsConnected && !([FGHonduras active] && !quoted);
	if (live && [[FGCore shared] sendCommand:@"chat.v1.message.send" ref:ref payload:[self outbound:m]]) {
		self.overLive[ref] = m;
		__weak typeof(self) weakSelf = self;
		dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (int64_t)(15 * NSEC_PER_SEC)), dispatch_get_main_queue(), ^{
			if (weakSelf.overLive[ref]) { [weakSelf.overLive removeObjectForKey:ref]; [weakSelf unanswered:m]; }
			finish();
		});
		return;
	}
	if (quoted) { [self wait:m why:nil]; finish(); return; }
	[self post:m then:finish];
}

- (void)post:(NSMutableDictionary *)m then:(void (^)(void))then {
	[FGAPI sendMessage:@{@"type": m[@"type"] ?: @"", @"body": m[@"body"] ?: @{}} to:[FGUtil str:m[@"profile"]] completion:^(id json, NSInteger status, NSError *error) {
		dispatch_async(dispatch_get_main_queue(), ^{
			if (!error) [self delivered:m stored:[json isKindOfClass:[NSDictionary class]] ? json : nil];
			// No answer at all, or Grindr unavailable for a moment: it waits and leaves by itself.
			else if (status == 0 || status >= 500 || status == 429) [self wait:m why:error.localizedDescription];
			else [self refuse:m why:error.localizedDescription status:status];
			if (then) then();
		});
	}];
}

- (void)live:(NSNotification *)note {
	NSString *type = note.userInfo[@"type"];
	NSDictionary *payload = note.userInfo[@"payload"];
	if ([type isEqualToString:@"fg.ws_state"]) { if ([payload isKindOfClass:[NSDictionary class]] && FGFlag(payload[@"connected"])) [self resume]; return; }
	if (![type isEqualToString:@"chat.v1.message.send.response"] || ![payload isKindOfClass:[NSDictionary class]]) return;
	NSString *ref = [FGUtil str:payload[@"ref"]];
	NSMutableDictionary *m = self.overLive[ref];
	if (!m) return;
	[self.overLive removeObjectForKey:ref];
	NSInteger status = (NSInteger)FGInt(payload[@"status"]);
	NSDictionary *stored = payload[@"payload"];
	if (status < 400) { [self delivered:m stored:[stored isKindOfClass:[NSDictionary class]] ? stored : nil]; return; }
	// Too far for a free account: unlocked through the grid, then sent again as a normal request.
	if ([FGAPI refusedForDistance:stored status:status]) {
		[FGAPI unlockProfile:[FGUtil str:m[@"profile"]] done:^(BOOL unlocked) {
			dispatch_async(dispatch_get_main_queue(), ^{
				if (unlocked) [self post:m then:nil];
				else [self refuse:m why:[FGAPI outOfReachMessage] status:403];
			});
		}];
		return;
	}
	if (status >= 500 || status == 429) { [self wait:m why:nil]; return; }
	NSString *why = [FGUtil str:[FGUtil value:payload path:@"payload.message"]];
	[self refuse:m why:why.length ? why : [NSString stringWithFormat:@"HTTP %ld", (long)status] status:status];
}

// No answer after 15 seconds: the conversation says whether it arrived; otherwise it waits.
- (void)unanswered:(NSMutableDictionary *)m {
	[FGAPI messages:[FGUtil str:m[@"conversation"]] pageKey:nil completion:^(id json, NSInteger status, NSError *error) {
		dispatch_async(dispatch_get_main_queue(), ^{
			NSString *me = [FGCore shared].profileId, *text = [FGUtil str:[FGUtil value:m path:@"body.text"]];
			NSDictionary *found = nil;
			for (NSDictionary *s in FGDicts([FGUtil value:json path:@"messages"])) {
				if (![[FGUtil str:s[@"senderId"]] isEqualToString:me] || ![[FGUtil str:s[@"type"]] isEqualToString:[FGUtil str:m[@"type"]]]) continue;
				if (FGDbl(s[@"timestamp"]) < FGDbl(m[@"timestamp"]) - 60000) continue;
				if (text.length && ![[FGUtil str:[FGUtil value:s path:@"body.text"]] isEqualToString:text]) continue;
				found = s; break;
			}
			// Not there: at once as a normal request (the live connection can look up while it is
			// dead); a quote, which only the live connection takes, waits for it.
			if (found) [self delivered:m stored:found];
			else if (!error && ![m[@"quoted"] isKindOfClass:[NSDictionary class]]) [self post:m then:nil];
			else [self wait:m why:nil];
		});
	}];
}

- (void)delivered:(NSMutableDictionary *)m stored:(nullable NSDictionary *)stored {
	if (![self.items containsObject:m]) return;
	[self.items removeObject:m];
	[self changed:m stored:stored ?: @{}];
	[[NSNotificationCenter defaultCenter] postNotificationName:FGInboxChangedNotification object:nil];
}

- (void)wait:(NSMutableDictionary *)m why:(nullable NSString *)why {
	if (![self.items containsObject:m]) return;
	m[@"state"] = @"waiting";
	if (why.length) m[@"why"] = why;
	[self changed:m stored:nil];
}

- (void)refuse:(NSMutableDictionary *)m why:(nullable NSString *)why status:(NSInteger)status {
	if (![self.items containsObject:m]) return;
	m[@"state"] = @"failed";
	m[@"status"] = @(status);
	if (why.length) m[@"why"] = why;
	[self changed:m stored:nil];
}

@end
