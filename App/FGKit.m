#import "FG.h"
#import <Photos/Photos.h>
#include <sys/utsname.h>

// Shared pieces: app language, rows with a fixed-size picture, icon filter
// bar, multi-photo picker, saved phrases, actions on a profile, event journal.

#pragma mark - Language

static NSBundle *FGLanguageBundle;
static BOOL FGLanguageLoaded;

NSString *FGLocalized(NSString *key) {
	if (!FGLanguageLoaded) {
		FGLanguageLoaded = YES;
		NSString *code = [FGLanguage current];
		NSString *path = code.length ? [[NSBundle mainBundle] pathForResource:code ofType:@"lproj"] : nil;
		FGLanguageBundle = path ? [NSBundle bundleWithPath:path] : nil;
	}
	return [(FGLanguageBundle ?: [NSBundle mainBundle]) localizedStringForKey:key value:key table:nil];
}

@implementation FGLanguage

+ (NSArray<NSArray<NSString *> *> *)all {
	return @[@[@"en", @"English"], @[@"fr", @"Français"], @[@"de", @"Deutsch"], @[@"es", @"Español"], @[@"it", @"Italiano"],
		@[@"pt", @"Português"], @[@"ru", @"Русский"], @[@"zh-Hans", @"简体中文"]];
}

+ (NSString *)current { return [[NSUserDefaults standardUserDefaults] stringForKey:@"fg.lang"] ?: @""; }

+ (void)setCurrent:(NSString *)code {
	[[NSUserDefaults standardUserDefaults] setObject:code forKey:@"fg.lang"];
	FGLanguageLoaded = NO;
}

+ (NSString *)currentName {
	for (NSArray *l in [self all]) if ([l[0] isEqualToString:[self current]]) return l[1];
	return L(@"System");
}

+ (NSString *)code {
	NSString *chosen = [self current];
	if (chosen.length) return chosen;
	return [NSBundle mainBundle].preferredLocalizations.firstObject ?: @"en";
}

@end

#pragma mark - Row with a picture

@interface FGRowCell ()
@property (nonatomic, strong) UIImageView *plane;
@property (nonatomic, strong) UIImageView *star;
@property (nonatomic, strong) UIImageView *splash;
@end

@implementation FGRowCell

- (instancetype)initWithStyle:(UITableViewCellStyle)style reuseIdentifier:(NSString *)identifier {
	if ((self = [super initWithStyle:UITableViewCellStyleDefault reuseIdentifier:identifier])) {
		self.backgroundColor = [FGTheme surface];
		UIView *sel = [UIView new];
		sel.backgroundColor = [FGTheme surface2];
		self.selectedBackgroundView = sel;
		_picture = [UIImageView new];
		_picture.contentMode = UIViewContentModeScaleAspectFill;
		_picture.clipsToBounds = YES;
		_picture.backgroundColor = [FGTheme surface2];
		_picture.layer.cornerRadius = 6;
		_picture.userInteractionEnabled = YES;
		[_picture addGestureRecognizer:[[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(pictureTapped)]];
		[self.contentView addSubview:_picture];
		_online = [UIView new];
		_online.backgroundColor = [FGTheme online];
		_online.layer.cornerRadius = 7;
		_online.layer.borderWidth = 2;
		_online.layer.borderColor = [FGTheme surface].CGColor;
		_online.userInteractionEnabled = NO;
		_online.hidden = YES;
		[self.contentView addSubview:_online];
		_plane = [UIImageView new];
		_plane.contentMode = UIViewContentModeCenter;
		_plane.backgroundColor = [FGTheme surface];
		_plane.layer.cornerRadius = 10;
		_plane.hidden = YES;
		[self.contentView addSubview:_plane];
		_star = [[UIImageView alloc] initWithImage:[FGIcons star:YES]];
		_splash = [[UIImageView alloc] initWithImage:[FGIcons jet:[FGIcons rightNowColor]]];
		for (UIImageView *v in @[_star, _splash]) {
			v.contentMode = UIViewContentModeScaleAspectFit;
			// Readable on a light photo.
			v.layer.shadowColor = [UIColor blackColor].CGColor;
			v.layer.shadowOpacity = 0.9;
			v.layer.shadowRadius = 2;
			v.layer.shadowOffset = CGSizeZero;
			v.hidden = YES;
			[self.contentView addSubview:v];
		}
		_title = [UILabel new];
		_title.textColor = [FGTheme text];
		_title.font = [UIFont systemFontOfSize:16 weight:UIFontWeightMedium];
		[self.contentView addSubview:_title];
		_detail = [UILabel new];
		_detail.textColor = [FGTheme muted];
		_detail.font = [FGRowCell detailFont];
		[_detail fg_justify];
		[self.contentView addSubview:_detail];
		_badge = [UILabel new];
		_badge.textAlignment = NSTextAlignmentCenter;
		_badge.font = [UIFont systemFontOfSize:12 weight:UIFontWeightBold];
		_badge.backgroundColor = [FGTheme accent];
		_badge.textColor = [FGTheme accentText];
		_badge.layer.cornerRadius = 11;
		_badge.clipsToBounds = YES;
		[self.contentView addSubview:_badge];
		_media = [UIImageView new];
		_media.contentMode = UIViewContentModeScaleAspectFill;
		_media.clipsToBounds = YES;
		_media.layer.cornerRadius = 8;
		_media.backgroundColor = [FGTheme surface2];
		_media.userInteractionEnabled = YES;
		_media.hidden = YES;
		[_media addGestureRecognizer:[[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(mediaTapped)]];
		[self.contentView addSubview:_media];
	}
	return self;
}

+ (UIFont *)detailFont { return [UIFont systemFontOfSize:13]; }

+ (instancetype)dequeue:(UITableView *)table {
	FGRowCell *cell = [table dequeueReusableCellWithIdentifier:@"fgrow"];
	if (!cell) cell = [[FGRowCell alloc] initWithStyle:UITableViewCellStyleDefault reuseIdentifier:@"fgrow"];
	return cell;
}

- (void)prepareForReuse {
	[super prepareForReuse];
	self.onPicture = nil;
	self.onMedia = nil;
	self.media.hidden = YES;
	self.media.image = nil;
	self.badge.text = nil;
	self.online.hidden = self.plane.hidden = YES;
	self.favorite = self.rightNow = NO;
	self.title.attributedText = nil;
	self.detail.attributedText = nil;
	// A styled text leaves its first font behind.
	self.title.font = [UIFont systemFontOfSize:16 weight:UIFontWeightMedium];
	self.title.textColor = [FGTheme text];
	self.detail.font = [FGRowCell detailFont];
	self.detail.textColor = [FGTheme muted];
	self.accessoryView = nil;
	self.accessoryType = UITableViewCellAccessoryNone;
}

- (void)setFavorite:(BOOL)favorite { _favorite = favorite; self.star.hidden = !favorite; }
- (void)setRightNow:(BOOL)rightNow { _rightNow = rightNow; self.splash.hidden = !rightNow; }

- (void)showOnline:(BOOL)online visiting:(BOOL)visiting {
	self.online.hidden = !online || visiting;
	self.plane.hidden = !visiting;
	if (visiting) self.plane.image = [FGPeople planeOnline:online];
}

// Same size for every picture, whatever the photo's shape.
- (void)layoutSubviews {
	[super layoutSubviews];
	CGFloat w = self.contentView.bounds.size.width, h = self.contentView.bounds.size.height, side = 81, x = 12;   // 56 → 72 (a third larger) → 81 (+13%): photos in Messages, Interest, Right Now
	CGFloat top = MIN((h - side) / 2, 12);
	self.picture.frame = CGRectMake(x, top, side, side);
	self.online.frame = CGRectMake(x + side - 10, top + side - 10, 14, 14);
	self.plane.frame = CGRectMake(x + side - 14, top + side - 14, 20, 20);
	self.star.frame = CGRectMake(x + 2, top + 2, 17, 17);
	self.splash.frame = CGRectMake(x + side - 19, top + 2, 17, 17);
	CGFloat left = x + side + 12, right = w - 10;
	if (!self.media.hidden) {
		self.media.frame = CGRectMake(right - 64, 12, 64, MIN(h - 24, 84));
		right -= 74;
	}
	CGFloat bw = 0;
	if (self.badge.text.length) {
		bw = MAX(22, [self.badge sizeThatFits:CGSizeMake(80, 22)].width + 12);
		self.badge.hidden = NO;
		self.badge.frame = CGRectMake(right - bw, (h - 22) / 2, bw, 22);
		bw += 8;
	} else self.badge.hidden = YES;
	CGFloat tw = right - left - bw;
	CGFloat dh = MIN(ceil([self.detail sizeThatFits:CGSizeMake(tw, CGFLOAT_MAX)].height), h - 34);
	CGFloat y = MAX(8, (h - 21 - 2 - dh) / 2);
	self.title.frame = CGRectMake(left, y, tw, 21);
	self.detail.frame = CGRectMake(left, y + 23, tw, MAX(0, dh));
}

+ (CGFloat)heightForDetail:(NSString *)detail width:(CGFloat)width media:(BOOL)media {
	CGFloat tw = width - 96 - 10 - (media ? 74 : 0) - 24;
	CGRect r = [detail boundingRectWithSize:CGSizeMake(tw, 90) options:NSStringDrawingUsesLineFragmentOrigin
		attributes:@{NSFontAttributeName: [self detailFont]} context:nil];
	return MAX(media ? 108 : 96, ceil(r.size.height) + 23 + 22);
}

- (void)pictureTapped {
	if (self.isEditing) return;
	if (self.onPicture) self.onPicture();
}

- (void)mediaTapped { if (self.onMedia) self.onMedia(); }

@end

#pragma mark - Filter bar

@interface FGChipBar ()
@property (nonatomic, strong) UIScrollView *scroll;
@end

@implementation FGChipBar

- (instancetype)initWithFrame:(CGRect)frame {
	if ((self = [super initWithFrame:frame])) {
		self.backgroundColor = [FGTheme background];
		_scroll = [[UIScrollView alloc] initWithFrame:self.bounds];
		_scroll.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
		_scroll.showsHorizontalScrollIndicator = NO;
		[self addSubview:_scroll];
	}
	return self;
}

- (void)setChips:(NSArray<NSDictionary *> *)chips {
	_chips = [chips copy];
	for (UIView *v in self.scroll.subviews) [v removeFromSuperview];
	CGFloat x = 10, h = 34;
	NSInteger i = 0;
	for (NSDictionary *c in chips) {
		BOOL on = [c[@"on"] boolValue];
		NSString *title = c[@"title"];
		UIButton *b = [UIButton buttonWithType:UIButtonTypeCustom];
		if (c[@"icon"]) [b setImage:c[@"icon"] forState:UIControlStateNormal];
		CGFloat w = 44;
		if (title.length) {
			UIFont *font = [UIFont systemFontOfSize:14 weight:UIFontWeightMedium];
			b.titleLabel.font = font;
			[b setTitle:title forState:UIControlStateNormal];
			[b setTitleColor:on ? [FGTheme text] : [FGTheme muted] forState:UIControlStateNormal];
			w = ceil([title sizeWithAttributes:@{NSFontAttributeName: font}].width) + 24 + (c[@"icon"] ? 28 : 0);
			if (c[@"icon"]) { b.titleEdgeInsets = UIEdgeInsetsMake(0, 6, 0, 0); b.imageEdgeInsets = UIEdgeInsetsMake(0, -2, 0, 0); }
		}
		b.frame = CGRectMake(x, (self.bounds.size.height - h) / 2, w, h);
		b.layer.cornerRadius = h / 2;
		b.layer.borderWidth = 1;
		b.layer.borderColor = (on ? [FGTheme accent] : [FGTheme border]).CGColor;
		b.backgroundColor = on ? [FGTheme surface2] : [UIColor clearColor];
		b.tag = i++;
		b.accessibilityLabel = c[@"label"] ?: title;
		b.accessibilityTraits = UIAccessibilityTraitButton | (on ? UIAccessibilityTraitSelected : 0);
		[b addTarget:self action:@selector(tapped:) forControlEvents:UIControlEventTouchUpInside];
		[self.scroll addSubview:b];
		x += w + 7;
	}
	self.scroll.contentSize = CGSizeMake(x + 3, self.bounds.size.height);
}

- (void)tapped:(UIButton *)b { if (self.onTap) self.onTap(b.tag); }

@end

#pragma mark - Actions shared by the grid, chats, albums and profiles

@implementation FGActions

+ (void)openChat:(UINavigationController *)nav profile:(NSString *)profileId name:(NSString *)name {
	if (!profileId.length || !nav) return;
	nav.topViewController.navigationItem.backBarButtonItem = [[UIBarButtonItem alloc] initWithTitle:@"" style:UIBarButtonItemStylePlain target:nil action:nil];
	for (UIViewController *vc in nav.viewControllers) {
		if ([vc isKindOfClass:[FGChatViewController class]] && [((FGChatViewController *)vc).profileId isEqualToString:profileId]) {
			[nav popToViewController:vc animated:YES];
			return;
		}
	}
	[nav pushViewController:[[FGChatViewController alloc] initWithConversationId:nil profileId:profileId name:name] animated:YES];
}

+ (void)openProfile:(UINavigationController *)nav profile:(NSString *)profileId {
	if (!profileId.length || !nav) return;
	[nav pushViewController:[[FGProfileViewController alloc] initWithProfileId:profileId] animated:YES];
}

+ (void)present:(UIAlertController *)alert from:(UIViewController *)vc {
	// Action sheets need an anchor on iPad.
	UIPopoverPresentationController *pop = alert.popoverPresentationController;
	if (pop) {
		pop.sourceView = vc.view;
		pop.sourceRect = CGRectMake(CGRectGetMidX(vc.view.bounds), CGRectGetMidY(vc.view.bounds), 1, 1);
		pop.permittedArrowDirections = 0;
	}
	[vc presentViewController:alert animated:YES completion:nil];
}

+ (void)confirm:(NSString *)title message:(NSString *)message button:(NSString *)button from:(UIViewController *)vc action:(void (^)(void))action {
	UIAlertController *a = [UIAlertController alertControllerWithTitle:title message:message preferredStyle:UIAlertControllerStyleAlert];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[a addAction:[UIAlertAction actionWithTitle:button style:UIAlertActionStyleDestructive handler:^(UIAlertAction *x) { action(); }]];
	[vc presentViewController:a animated:YES completion:nil];
}

+ (void)block:(NSString *)profileId name:(NSString *)name from:(UIViewController *)vc done:(void (^)(void))done {
	[self confirm:[NSString stringWithFormat:L(@"Block %@?"), name.length ? name : L(@"this profile")]
		message:L(@"You won't see each other anymore, and your conversation disappears.") button:L(@"Block") from:vc action:^{
		[FGAPI block:profileId on:YES completion:^(id json, NSInteger s, NSError *e) {
			if (e) [FGUtil alert:vc title:L(@"Block failed") message:e.localizedDescription];
			else if (done) done();
		}];
	}];
}

+ (void)hide:(NSString *)profileId name:(NSString *)name from:(UIViewController *)vc {
	[self confirm:[NSString stringWithFormat:L(@"Hide %@?"), name.length ? name : L(@"this profile")]
		message:L(@"You won't see this profile in your grid anymore.") button:L(@"Hide") from:vc action:^{
		[FGAPI hide:profileId on:YES completion:^(id json, NSInteger s, NSError *e) {
			[FGUtil alert:vc title:e ? L(@"Hide failed") : L(@"Hidden") message:e ? e.localizedDescription : L(@"Unhide it in Me → Hidden profiles.")];
		}];
	}];
}

+ (void)report:(NSString *)profileId name:(NSString *)name from:(UIViewController *)vc inChat:(BOOL)inChat {
	FGReportViewController *r = [FGReportViewController new];
	r.profileId = profileId;
	r.name = name;
	r.inChat = inChat;
	UINavigationController *nav = [[UINavigationController alloc] initWithRootViewController:r];
	nav.navigationBar.barStyle = [FGTheme barStyle];
	[vc presentViewController:nav animated:YES completion:nil];
}

+ (void)report:(NSString *)profileId from:(UIViewController *)vc {
	NSArray *reasons = @[@[@"Spam", @"SPAM"], @[@"Harassment or bullying", @"HARASSMENT_BULLYING"], @[@"Hate or discrimination", @"HATE_DISCRIMINATION"],
		@[@"Nudity in public photos", @"NUDITY_PORNOGRAPHY"], @[@"Underage", @"UNDERAGE"], @[@"Impersonation", @"IMPERSONATION"],
		@[@"Illegal activity", @"ILLEGAL_ACTIVITY"], @[@"Serious incident in person", @"SERIOUS_IN_PERSON_INCIDENT"]];
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Report") message:L(@"Why are you reporting this profile?") preferredStyle:UIAlertControllerStyleActionSheet];
	for (NSArray *r in reasons) {
		[a addAction:[UIAlertAction actionWithTitle:L(r[0]) style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) {
			[FGAPI report:profileId reason:r[1] comment:@"" completion:^(id j, NSInteger s, NSError *e) {
				[FGUtil alert:vc title:e ? L(@"Report failed") : L(@"Report sent") message:e.localizedDescription];
			}];
		}]];
	}
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[self present:a from:vc];
}

@end

#pragma mark - Reporting, in steps

// 1 why, 2 where (not for spam or an incident in person), 3 what happened,
// 4 review and send, then thanks with Block and Hide, as in the official app.
@interface FGReportViewController () <UITextViewDelegate>
@property (nonatomic) NSInteger step;
@property (nonatomic, copy) NSString *reason;
@property (nonatomic, strong) NSMutableOrderedSet<NSString *> *where;
@property (nonatomic, copy) NSString *details;
@property (nonatomic) BOOL sending, sent;
@end

@implementation FGReportViewController

+ (NSArray<NSArray<NSString *> *> *)reasons {
	return @[
		@[@"SPAM", @"Spam", @"Advertising, selling, links to other sites, fake profiles"],
		@[@"HARASSMENT_BULLYING", @"Harassment or bullying", @"Insults, threats, insistent messages, sharing someone's private information"],
		@[@"HATE_DISCRIMINATION", @"Hate or discrimination", @"Racist, sexist, transphobic or other hateful words or symbols"],
		@[@"NUDITY_PORNOGRAPHY", @"Nudity or pornography", @"Explicit photos where they are not allowed, such as public profile photos"],
		@[@"UNDERAGE", @"Underage", @"Someone who looks or says they are under 18, or photos of minors"],
		@[@"IMPERSONATION", @"Impersonation", @"Using someone else's photos or identity, a celebrity included"],
		@[@"ILLEGAL_ACTIVITY", @"Illegal activity", @"Selling drugs, trafficking or other crimes"],
		@[@"SEXUAL_SOLICITATION", @"Paid sex", @"Offering or asking for sex for money, escorting"],
		@[@"SERIOUS_IN_PERSON_INCIDENT", @"Serious incident in person", @"Something that happened when you met: assault, theft, violence"]];
}

+ (NSArray<NSArray<NSString *> *> *)places {
	return @[@[@"PROFILE_PHOTO", @"Profile photos"], @[@"PROFILE_INFORMATION", @"Profile text"], @[@"CHAT_MESSAGE", @"Messages"],
		@[@"ALBUM", @"Albums"], @[@"RIGHT_NOW_PHOTO", @"Right Now photo"], @[@"RIGHT_NOW_TEXT", @"Right Now text"]];
}

- (instancetype)init {
	if ((self = [super initWithStyle:UITableViewStyleGrouped])) {
		_where = [NSMutableOrderedSet orderedSet];
		_details = @"";
	}
	return self;
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.tableView.backgroundColor = [FGTheme background];
	self.tableView.rowHeight = UITableViewAutomaticDimension;
	self.tableView.estimatedRowHeight = 56;
	self.tableView.keyboardDismissMode = UIScrollViewKeyboardDismissModeOnDrag;
	if (self.inChat) [self.where addObject:@"CHAT_MESSAGE"];
	[self show:1];
}

// Spam and incidents in person skip "where"; spam also skips the details.
- (NSArray<NSNumber *> *)steps {
	if ([self.reason isEqualToString:@"SPAM"]) return @[@1, @4];
	if ([self.reason isEqualToString:@"SERIOUS_IN_PERSON_INCIDENT"]) return @[@1, @3, @4];
	return @[@1, @2, @3, @4];
}

- (void)show:(NSInteger)step {
	self.step = step;
	NSArray *steps = self.steps;
	NSUInteger at = [steps indexOfObject:@(step)];
	self.title = self.sent ? L(@"Report sent") : [NSString stringWithFormat:L(@"Step %ld of %ld"), (long)(at == NSNotFound ? 1 : at + 1), (long)steps.count];
	UIBarButtonItem *cancel = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemCancel target:self action:@selector(close)];
	UIBarButtonItem *back = [[UIBarButtonItem alloc] initWithTitle:L(@"Back") style:UIBarButtonItemStylePlain target:self action:@selector(back)];
	self.navigationItem.leftBarButtonItem = self.sent ? nil : step == 1 ? cancel : back;
	NSString *next = step == 4 ? L(@"Send") : L(@"Next");
	BOOL ready = step == 1 ? self.reason != nil : step == 2 ? self.where.count > 0 : YES;
	UIBarButtonItem *go = [[UIBarButtonItem alloc] initWithTitle:self.sent ? L(@"Done") : next style:UIBarButtonItemStyleDone target:self action:@selector(forward)];
	go.enabled = (ready && !self.sending) || self.sent;
	self.navigationItem.rightBarButtonItem = go;
	[self.tableView reloadData];
	[self.tableView setContentOffset:CGPointMake(0, -self.tableView.adjustedContentInset.top) animated:NO];
}

- (void)close { [self.view endEditing:YES]; [self dismissViewControllerAnimated:YES completion:nil]; }

- (void)back {
	[self.view endEditing:YES];
	NSArray *steps = self.steps;
	NSUInteger at = [steps indexOfObject:@(self.step)];
	[self show:at == NSNotFound || at == 0 ? 1 : [steps[at - 1] integerValue]];
}

- (void)forward {
	[self.view endEditing:YES];
	if (self.sent) { [self close]; return; }
	if (self.step == 4) { [self send]; return; }
	NSArray *steps = self.steps;
	NSUInteger at = [steps indexOfObject:@(self.step)];
	[self show:[steps[MIN(at + 1, steps.count - 1)] integerValue]];
}

- (void)send {
	self.sending = YES;
	[self show:4];
	NSArray *where = [self.reason isEqualToString:@"SPAM"] ? @[self.inChat ? @"CHAT_MESSAGE" : @"PROFILE_INFORMATION"]
		: [self.reason isEqualToString:@"SERIOUS_IN_PERSON_INCIDENT"] ? @[@"PROFILE_INFORMATION"] : self.where.array;
	NSString *comment = [self.reason isEqualToString:@"SPAM"] ? @"" : [self.details stringByTrimmingCharactersInSet:[NSCharacterSet whitespaceAndNewlineCharacterSet]];
	[FGAPI report:self.profileId reason:self.reason comment:comment locations:where completion:^(id j, NSInteger s, NSError *e) {
		self.sending = NO;
		if (e) { [FGUtil alert:self title:L(@"Report failed") message:e.localizedDescription]; [self show:4]; return; }
		self.sent = YES;
		[self show:5];
	}];
}

- (NSString *)label:(NSString *)code in:(NSArray *)list {
	for (NSArray *r in list) if ([r[0] isEqualToString:code]) return L(r[1]);
	return code;
}

#pragma mark Table

- (NSInteger)numberOfSectionsInTableView:(UITableView *)tableView { return self.step == 5 ? 2 : 1; }

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section {
	switch (self.step) {
		case 1: return [FGReportViewController reasons].count;
		case 2: return [FGReportViewController places].count;
		case 3: return 1;
		case 4: return [self.reason isEqualToString:@"SPAM"] ? 1 : 3;
		default: return section == 0 ? 0 : 2;
	}
}

- (NSString *)tableView:(UITableView *)tableView titleForHeaderInSection:(NSInteger)section {
	NSString *who = self.name.length ? self.name : L(@"this profile");
	switch (self.step) {
		case 1: return [NSString stringWithFormat:L(@"Why are you reporting %@?"), who];
		case 2: return L(@"Where did it happen? Choose all that apply.");
		case 3: return L(@"What happened?");
		case 4: return L(@"Check your report");
		default: return section == 0 ? L(@"Thank you for your report") : L(@"Next");
	}
}

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section {
	switch (self.step) {
		case 1: return L(@"Being blocked or not answered is not a reason to report someone.");
		case 3: return [self.reason isEqualToString:@"SERIOUS_IN_PERSON_INCIDENT"]
			? L(@"If you were hurt or are in danger, call the emergency services first. Then describe what happened, when and where. Optional, but it helps Grindr's team.")
			: L(@"Any detail that helps understand: what was said or shown, when. Optional.");
		case 4: return L(@"Grindr's team reviews every report. The person is not told who reported them.");
		default: return self.step == 5 && section == 0 ? L(@"Grindr's team will look at the profile and act if it breaks their rules. Meanwhile you can block or hide this person.") : nil;
	}
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)ip {
	UITableViewCell *cell = [[UITableViewCell alloc] initWithStyle:UITableViewCellStyleSubtitle reuseIdentifier:nil];
	cell.backgroundColor = [FGTheme surface];
	cell.textLabel.textColor = [FGTheme text];
	cell.textLabel.numberOfLines = 0;
	cell.detailTextLabel.textColor = [FGTheme muted];
	cell.detailTextLabel.numberOfLines = 0;
	cell.tintColor = [FGTheme accent];
	if (self.step == 1) {
		NSArray *r = [FGReportViewController reasons][ip.row];
		cell.textLabel.text = L(r[1]);
		cell.detailTextLabel.text = L(r[2]);
		cell.accessoryType = [r[0] isEqualToString:self.reason] ? UITableViewCellAccessoryCheckmark : UITableViewCellAccessoryNone;
	} else if (self.step == 2) {
		NSArray *p = [FGReportViewController places][ip.row];
		cell.textLabel.text = L(p[1]);
		cell.accessoryType = [self.where containsObject:p[0]] ? UITableViewCellAccessoryCheckmark : UITableViewCellAccessoryNone;
	} else if (self.step == 3) {
		UITextView *t = [UITextView new];
		t.translatesAutoresizingMaskIntoConstraints = NO;
		t.backgroundColor = [UIColor clearColor];
		t.textColor = [FGTheme text];
		t.tintColor = [FGTheme accent];
		t.font = [UIFont systemFontOfSize:16];
		t.keyboardAppearance = [FGTheme keyboard];
		t.text = self.details;
		t.delegate = self;
		[cell.contentView addSubview:t];
		[NSLayoutConstraint activateConstraints:@[[t.topAnchor constraintEqualToAnchor:cell.contentView.topAnchor constant:6],
			[t.bottomAnchor constraintEqualToAnchor:cell.contentView.bottomAnchor constant:-6],
			[t.leadingAnchor constraintEqualToAnchor:cell.contentView.leadingAnchor constant:12],
			[t.trailingAnchor constraintEqualToAnchor:cell.contentView.trailingAnchor constant:-12], [t.heightAnchor constraintEqualToConstant:150]]];
		cell.selectionStyle = UITableViewCellSelectionStyleNone;
		dispatch_async(dispatch_get_main_queue(), ^{ [t becomeFirstResponder]; });
	} else if (self.step == 4) {
		NSString *where = @"";
		for (NSString *w in self.where) where = [where stringByAppendingFormat:@"%@%@", where.length ? @", " : @"", [self label:w in:[FGReportViewController places]]];
		NSArray *rows = @[@[L(@"Why"), [self label:self.reason in:[FGReportViewController reasons]]],
			@[L(@"Where"), [self.reason isEqualToString:@"SERIOUS_IN_PERSON_INCIDENT"] ? L(@"In person") : where],
			@[L(@"Details"), self.details.length ? self.details : L(@"None")]];
		cell.textLabel.text = rows[ip.row][1];
		cell.detailTextLabel.text = rows[ip.row][0];
		cell.selectionStyle = UITableViewCellSelectionStyleNone;
	} else {
		cell.textLabel.text = ip.row == 0 ? L(@"Block") : L(@"Hide from my grid");
		cell.detailTextLabel.text = ip.row == 0 ? L(@"You will no longer see each other.") : L(@"They leave your grid; you can show them again later.");
		cell.textLabel.textColor = ip.row == 0 ? [FGTheme danger] : [FGTheme text];
	}
	return cell;
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)ip {
	[tableView deselectRowAtIndexPath:ip animated:YES];
	if (self.step == 1) {
		self.reason = [FGReportViewController reasons][ip.row][0];
		[self show:1];
	} else if (self.step == 2) {
		NSString *code = [FGReportViewController places][ip.row][0];
		if ([self.where containsObject:code]) [self.where removeObject:code]; else [self.where addObject:code];
		[self show:2];
	} else if (self.step == 5) {
		UIViewController *from = self.presentingViewController;
		NSString *pid = self.profileId, *name = self.name;
		BOOL block = ip.row == 0;
		[self dismissViewControllerAnimated:YES completion:^{
			UIViewController *top = from;
			if ([top isKindOfClass:[UITabBarController class]]) top = [(UITabBarController *)top selectedViewController];
			if ([top isKindOfClass:[UINavigationController class]]) top = [(UINavigationController *)top topViewController];
			if (!top) return;
			if (block) [FGActions block:pid name:name from:top done:^{
				[[NSNotificationCenter defaultCenter] postNotificationName:FGInboxChangedNotification object:nil];
				[top.navigationController popToRootViewControllerAnimated:YES];
			}];
			else [FGActions hide:pid name:name from:top];
		}];
	}
}

- (void)textViewDidChange:(UITextView *)textView { self.details = textView.text ?: @""; }

@end

#pragma mark - People

@implementation FGPeople

// Known (date, id) points, from Free Grind (MIT, Jay Brammeld): straight lines
// between them, the last two carried on past the end.
+ (NSDate *)createdEstimate:(NSString *)profileId {
	static const double points[][2] = {
		{1238563200, 0}, {1285027200, 1000000}, {1462924800, 35512000}, {1501804800, 132076000}, {1546547829, 201948000},
		{1618531200, 351220000}, {1636150385, 390338000}, {1637963460, 394800000}, {1680393600, 505225000}, {1717200000, 630495000},
		{1717372800, 634942000}, {1729950240, 699724000}, {1732986600, 710609000}, {1733349060, 711676000}, {1735229820, 718934000},
		{1738065780, 730248000}, {1739059200, 733779000}, {1741564800, 744008000}};
	NSInteger n = sizeof(points) / sizeof(points[0]);
	NSScanner *scan = [NSScanner scannerWithString:profileId ?: @""];
	long long value = 0;
	if (![scan scanLongLong:&value] || !scan.isAtEnd || value <= 0) return nil;
	double id = value;
	NSInteger i = 0;
	while (i < n - 2 && id > points[i + 1][1]) i++;
	double t = points[i][0] + (id - points[i][1]) / (points[i + 1][1] - points[i][1]) * (points[i + 1][0] - points[i][0]);
	if (t > [NSDate date].timeIntervalSince1970) t = [NSDate date].timeIntervalSince1970;
	return [NSDate dateWithTimeIntervalSince1970:t];
}

static NSMutableDictionary<NSString *, NSMutableDictionary *> *FGKnownPeople;

+ (void)learn:(NSArray<NSDictionary *> *)profiles {
	if (!FGKnownPeople) FGKnownPeople = [NSMutableDictionary dictionary];
	for (NSDictionary *p in FGDicts(profiles)) {
		NSString *pid = [FGUtil str:p[@"profileId"]];
		if (!pid.length) continue;
		NSMutableDictionary *k = FGKnownPeople[pid] ?: (FGKnownPeople[pid] = [NSMutableDictionary dictionary]);
		for (NSString *key in @[@"isVisiting", @"isFavorite"]) if ([p[key] isKindOfClass:[NSNumber class]]) k[key] = p[key];
		NSNumber *rn = [self rightNowIn:p];
		if (rn) k[@"rightNow"] = rn;
	}
}

+ (BOOL)visiting:(NSString *)profileId { return FGFlag(FGKnownPeople[profileId][@"isVisiting"]); }
+ (BOOL)favorite:(NSString *)profileId { return FGFlag(FGKnownPeople[profileId][@"isFavorite"]); }
+ (NSNumber *)knownFavorite:(NSString *)profileId { return FGKnownPeople[profileId][@"isFavorite"]; }
+ (BOOL)rightNow:(NSString *)profileId { return FGFlag(FGKnownPeople[profileId][@"rightNow"]); }
+ (void)forget { [FGKnownPeople removeAllObjects]; }

// Two fields say it, each with its own words: "rightNow" (NOT_ACTIVE, HOSTING,
// NOT_HOSTING) and "rightNowStatus" (NONE, HIDDEN, ACTIVE, ACTIVE_WITH_BOOST).
// Only the words that mean active count: an unknown one is not Right Now.
+ (NSNumber *)rightNowIn:(NSDictionary *)answer {
	if ([answer[@"rightNow"] isKindOfClass:[NSNumber class]]) return @(FGFlag(answer[@"rightNow"]));
	for (NSString *key in @[@"rightNow", @"rightNowStatus"]) {
		if (![answer[key] isKindOfClass:[NSString class]] || ![answer[key] length]) continue;
		return @([@[@"HOSTING", @"NOT_HOSTING", @"ACTIVE", @"ACTIVE_WITH_BOOST"] containsObject:answer[key]]);
	}
	return nil;
}

// Every screen showing this person's star is told at once.
+ (void)setFavorite:(BOOL)favorite of:(NSString *)profileId {
	[self learn:@[@{@"profileId": profileId, @"isFavorite": @(favorite)}]];
	[[NSNotificationCenter defaultCenter] postNotificationName:FGFavoriteChangedNotification object:nil userInfo:@{@"profileId": profileId ?: @"", @"on": @(favorite)}];
}
+ (UIImage *)planeOnline:(BOOL)online { return [FGIcons named:@"plane" color:online ? [FGTheme online] : [UIColor colorWithWhite:0.65 alpha:1]]; }

@end

#pragma mark - Taps I sent (one per person every 24 hours)

static NSTimeInterval const FGTapLifetime = 24 * 3600;

@implementation FGSentTaps

// profileId → {type, at (seconds since 1970)}, kept so a tap stays lit after a restart.
static NSMutableDictionary<NSString *, NSDictionary *> *FGSentTapsStore(void) {
	static NSMutableDictionary *store;
	static dispatch_once_t once;
	dispatch_once(&once, ^{
		store = [[[NSUserDefaults standardUserDefaults] dictionaryForKey:@"fg.taps.sent"] mutableCopy] ?: [NSMutableDictionary dictionary];
	});
	return store;
}

+ (void)save {
	NSMutableDictionary *store = FGSentTapsStore();
	NSTimeInterval now = [[NSDate date] timeIntervalSince1970];
	for (NSString *k in store.allKeys) if (FGDbl(store[k][@"at"]) + FGTapLifetime <= now) [store removeObjectForKey:k];
	[[NSUserDefaults standardUserDefaults] setObject:store forKey:@"fg.taps.sent"];
	[[NSNotificationCenter defaultCenter] postNotificationName:FGSentTapsChangedNotification object:nil];
}

// Grindr gives milliseconds; seconds or a date text are read too.
static NSTimeInterval FGTapTime(id v) {
	if ([v isKindOfClass:[NSString class]] && [v rangeOfString:@"-"].location != NSNotFound) {
		NSISO8601DateFormatter *f = [NSISO8601DateFormatter new];
		f.formatOptions = NSISO8601DateFormatWithInternetDateTime | NSISO8601DateFormatWithFractionalSeconds;
		NSDate *d = [f dateFromString:v];
		if (!d) { f.formatOptions = NSISO8601DateFormatWithInternetDateTime; d = [f dateFromString:v]; }
		return d.timeIntervalSince1970;
	}
	double t = FGDbl(v);
	return t > 1e11 ? t / 1000 : t;
}

+ (void)refresh {
	if (![FGCore shared].hasSession) return;
	[FGAPI sentTaps:^(id json, NSInteger status, NSError *error) {
		if (error) return;
		id list = [json isKindOfClass:[NSArray class]] ? json : ([FGUtil value:json path:@"taps"] ?: [FGUtil value:json path:@"items"]);
		NSMutableDictionary *store = FGSentTapsStore();
		[store removeAllObjects];
		NSTimeInterval now = [[NSDate date] timeIntervalSince1970];
		for (NSDictionary *t in FGDicts(list)) {
			if (FGFlag(t[@"deleted"])) continue;
			NSString *to = [FGUtil str:t[@"receiverId"]];
			NSTimeInterval at = FGTapTime(t[@"sentOn"]);
			if (!to.length || at + FGTapLifetime <= now) continue;
			if (store[to] && FGDbl(store[to][@"at"]) >= at) continue;   // keep the latest
			store[to] = @{@"type": @(FGInt(t[@"tapType"])), @"at": @(at)};
		}
		[self save];
	}];
}

+ (NSDictionary *)running:(NSString *)profileId {
	NSDictionary *t = profileId.length ? FGSentTapsStore()[profileId] : nil;
	return t && FGDbl(t[@"at"]) + FGTapLifetime > [[NSDate date] timeIntervalSince1970] ? t : nil;
}
+ (NSInteger)typeTo:(NSString *)profileId { NSDictionary *t = [self running:profileId]; return t ? (NSInteger)FGInt(t[@"type"]) : -1; }
+ (NSDate *)expiryTo:(NSString *)profileId {
	NSDictionary *t = [self running:profileId];
	return t ? [NSDate dateWithTimeIntervalSince1970:FGDbl(t[@"at"]) + FGTapLifetime] : nil;
}
+ (void)sent:(NSInteger)tapType to:(NSString *)profileId {
	if (!profileId.length) return;
	FGSentTapsStore()[profileId] = @{@"type": @(tapType), @"at": @([[NSDate date] timeIntervalSince1970])};
	[self save];
}
+ (void)forget {
	[FGSentTapsStore() removeAllObjects];
	[[NSUserDefaults standardUserDefaults] removeObjectForKey:@"fg.taps.sent"];
}

@end

#pragma mark - Saved phrases (kept on the iPhone, no limit)

@implementation FGPhrases

+ (NSArray<NSString *> *)all { return [[NSUserDefaults standardUserDefaults] stringArrayForKey:@"fg.phrases"] ?: @[]; }

// A phrase removed from the list is removed from the account too, so that the next
// sync does not bring it back.
+ (void)save:(NSArray<NSString *> *)list {
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	NSDictionary *ids = [d dictionaryForKey:@"fg.phrases.ids"] ?: @{};
	NSMutableDictionary *left = [ids mutableCopy];
	for (NSString *text in [self all]) {
		if ([list containsObject:text] || !ids[text]) continue;
		[FGAPI deleteSavedPhrase:ids[text]];
		[left removeObjectForKey:text];
	}
	[d setObject:left forKey:@"fg.phrases.ids"];
	[d setObject:list forKey:@"fg.phrases"];
}

// Grindr: {phrases: [{phraseId, phraseText, timestamp, frequency}]} (or keyed by id).
+ (void)sync {
	if (![FGCore shared].hasSession) return;
	[[NSUserDefaults standardUserDefaults] setDouble:[[NSDate date] timeIntervalSince1970] forKey:@"fg.phrases.synced"];
	[FGAPI savedPhrases:^(id json, NSInteger status, NSError *error) {
		if (error) return;
		id raw = [FGUtil value:json path:@"phrases"];
		NSArray *items = [raw isKindOfClass:[NSDictionary class]] ? [raw allValues] : FGDicts(raw);
		NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
		NSMutableDictionary *ids = [NSMutableDictionary dictionary];
		NSMutableArray *list = [[self all] mutableCopy];
		for (NSDictionary *p in FGDicts(items)) {
			NSString *text = [[FGUtil str:p[@"phraseText"] ?: p[@"phrase"]] stringByTrimmingCharactersInSet:[NSCharacterSet whitespaceAndNewlineCharacterSet]];
			NSString *pid = [FGUtil str:p[@"phraseId"] ?: p[@"id"]];
			if (!text.length) continue;
			if (pid.length) ids[text] = pid;
			if (![list containsObject:text]) [list addObject:text];   // from the other device, at the end
		}
		[d setObject:list forKey:@"fg.phrases"];
		[d setObject:ids forKey:@"fg.phrases.ids"];
		// Mine that the account does not have yet. Grindr keeps saved phrases for its
		// subscribers (402): then nothing is sent again; the QR code carries them instead.
		if ([d boolForKey:@"fg.phrases.paid"]) return;
		__block BOOL refused = NO;
		for (NSString *text in list) {
			if (ids[text]) continue;
			[FGAPI addSavedPhrase:text completion:^(id j, NSInteger s, NSError *e) {
				if (s == 402) { if (!refused) { refused = YES; [d setBool:YES forKey:@"fg.phrases.paid"]; } return; }
				NSString *pid = [FGUtil str:[FGUtil value:j path:@"phraseId"]];
				if (!pid.length) return;
				NSMutableDictionary *now = [[d dictionaryForKey:@"fg.phrases.ids"] mutableCopy] ?: [NSMutableDictionary dictionary];
				now[text] = pid;
				[d setObject:now forKey:@"fg.phrases.ids"];
			}];
		}
	}];
}

+ (void)syncIfDue {
	if ([[NSDate date] timeIntervalSince1970] - [[NSUserDefaults standardUserDefaults] doubleForKey:@"fg.phrases.synced"] > 600) [self sync];
}

// How often each phrase was used, for the "Most used" order.
+ (void)used:(NSString *)phrase {
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	NSMutableDictionary *uses = [[d dictionaryForKey:@"fg.phrases.uses"] mutableCopy] ?: [NSMutableDictionary dictionary];
	uses[phrase] = @([uses[phrase] integerValue] + 1);
	[d setObject:uses forKey:@"fg.phrases.uses"];
}

+ (NSInteger)uses:(NSString *)phrase { return [[[NSUserDefaults standardUserDefaults] dictionaryForKey:@"fg.phrases.uses"][phrase] integerValue]; }

+ (void)add:(NSString *)phrase {
	NSString *t = [phrase stringByTrimmingCharactersInSet:[NSCharacterSet whitespaceAndNewlineCharacterSet]];
	if (!t.length || [[self all] containsObject:t]) return;
	[self save:[[self all] arrayByAddingObject:t]];
}

@end

@interface FGPhrasesViewController ()
@property (nonatomic, strong) UIView *lifted;            // the row under the finger
@property (nonatomic, strong) NSIndexPath *moving;
@property (nonatomic) CGFloat grip;                      // from the finger to the middle of the row
@property (nonatomic, strong) UILongPressGestureRecognizer *holding;
@property (nonatomic, strong) CADisplayLink *scroller;
@end

// The handles are always there, without an "Edit" mode: that mode would take the swipe away.
@implementation FGPhrasesViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = L(@"Saved phrases");
	self.tableView.backgroundColor = [FGTheme background];
	self.tableView.rowHeight = UITableViewAutomaticDimension;
	self.tableView.estimatedRowHeight = 52;
	self.navigationItem.rightBarButtonItem = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemAdd target:self action:@selector(add)];
}

- (void)viewWillDisappear:(BOOL)animated {
	[super viewWillDisappear:animated];
	[self letGo];
}

- (UIView *)handle {
	UIImageView *image = [[UIImageView alloc] initWithImage:[FGIcons named:@"handle" color:[FGTheme muted]]];
	image.contentMode = UIViewContentModeCenter;
	image.frame = CGRectMake(0, 0, 44, 44);
	image.userInteractionEnabled = YES;
	image.isAccessibilityElement = YES;
	image.accessibilityLabel = L(@"Move");
	UILongPressGestureRecognizer *g = [[UILongPressGestureRecognizer alloc] initWithTarget:self action:@selector(dragged:)];
	g.minimumPressDuration = 0.08;
	[image addGestureRecognizer:g];
	return image;
}

- (void)dragged:(UILongPressGestureRecognizer *)g {
	if (g.state == UIGestureRecognizerStateBegan) {
		[self letGo];
		UIView *v = g.view;
		while (v && ![v isKindOfClass:[UITableViewCell class]]) v = v.superview;
		NSIndexPath *ip = v ? [self.tableView indexPathForCell:(UITableViewCell *)v] : nil;
		if (!ip) return;
		self.lifted = [v snapshotViewAfterScreenUpdates:NO];
		self.lifted.frame = v.frame;
		self.lifted.layer.shadowOpacity = 0.35;
		self.lifted.layer.shadowRadius = 6;
		self.lifted.layer.shadowOffset = CGSizeZero;
		[self.tableView addSubview:self.lifted];
		v.hidden = YES;
		self.moving = ip;
		self.holding = g;
		self.grip = [g locationInView:self.tableView].y - v.center.y;
		self.tableView.scrollEnabled = NO;
		self.scroller = [CADisplayLink displayLinkWithTarget:self selector:@selector(scrollAlong)];
		[self.scroller addToRunLoop:[NSRunLoop mainRunLoop] forMode:NSRunLoopCommonModes];
	} else if (g.state == UIGestureRecognizerStateChanged) [self follow];
	else [self letGo];
}

- (void)follow {
	if (!self.moving) return;
	CGFloat y = [self.holding locationInView:self.tableView].y - self.grip;
	self.lifted.center = CGPointMake(self.lifted.center.x, y);
	NSIndexPath *to = [self.tableView indexPathForRowAtPoint:CGPointMake(10, y)];
	if (!to || [to isEqual:self.moving]) return;
	// Past the middle of the other row only: two rows of different heights would swap to and fro.
	CGFloat middle = CGRectGetMidY([self.tableView rectForRowAtIndexPath:to]);
	if (to.row > self.moving.row ? y < middle : y > middle) return;
	NSMutableArray *list = [[FGPhrases all] mutableCopy];
	if (self.moving.row >= (NSInteger)list.count || to.row >= (NSInteger)list.count) return;
	NSString *p = list[self.moving.row];
	[list removeObjectAtIndex:self.moving.row];
	[list insertObject:p atIndex:to.row];
	[FGPhrases save:list];
	NSIndexPath *from = self.moving;
	self.moving = to;
	[self.tableView moveRowAtIndexPath:from toIndexPath:to];
	[self.tableView bringSubviewToFront:self.lifted];
}

// Held near an edge: the list goes on under the finger.
- (void)scrollAlong {
	UIEdgeInsets in = self.tableView.adjustedContentInset;
	CGFloat offset = self.tableView.contentOffset.y, height = self.tableView.bounds.size.height;
	CGFloat y = [self.holding locationInView:self.tableView].y - offset, step = 0;
	if (y < in.top + 50) step = -4; else if (y > height - in.bottom - 50) step = 4;
	if (!step) return;
	CGFloat lowest = -in.top, highest = MAX(lowest, self.tableView.contentSize.height + in.bottom - height);
	CGFloat next = MIN(highest, MAX(lowest, offset + step));
	if (next == offset) return;
	self.tableView.contentOffset = CGPointMake(0, next);
	[self follow];
}

- (void)letGo {
	[self.scroller invalidate];
	self.scroller = nil;
	NSIndexPath *at = self.moving;
	UIView *lifted = self.lifted;
	self.moving = nil; self.lifted = nil; self.holding = nil;
	self.tableView.scrollEnabled = YES;
	if (!at) return;
	[UIView animateWithDuration:0.18 animations:^{ lifted.frame = [self.tableView rectForRowAtIndexPath:at]; } completion:^(BOOL done) {
		[self.tableView cellForRowAtIndexPath:at].hidden = NO;
		[lifted removeFromSuperview];
	}];
}

- (void)edit:(NSString *)text done:(void (^)(NSString *text))done {
	UIAlertController *a = [UIAlertController alertControllerWithTitle:L(@"Saved phrase") message:nil preferredStyle:UIAlertControllerStyleAlert];
	[a addTextFieldWithConfigurationHandler:^(UITextField *f) { f.text = text; f.autocapitalizationType = UITextAutocapitalizationTypeSentences; }];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Cancel") style:UIAlertActionStyleCancel handler:nil]];
	[a addAction:[UIAlertAction actionWithTitle:L(@"Save") style:UIAlertActionStyleDefault handler:^(UIAlertAction *x) { done(a.textFields.firstObject.text ?: @""); }]];
	[self presentViewController:a animated:YES completion:nil];
}

- (void)add { [self edit:nil done:^(NSString *text) { [FGPhrases add:text]; [self.tableView reloadData]; }]; }

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return [FGPhrases all].count; }

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section {
	return [FGPhrases all].count ? L(@"Tap a phrase to change it, swipe it to the left to delete it, drag it by its handle to put it elsewhere.")
		: L(@"No saved phrases. Add one with +, or press and hold a message in a chat.");
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)ip {
	UITableViewCell *cell = [tableView dequeueReusableCellWithIdentifier:@"p"] ?: [[UITableViewCell alloc] initWithStyle:UITableViewCellStyleDefault reuseIdentifier:@"p"];
	cell.backgroundColor = [FGTheme surface];
	cell.textLabel.textColor = [FGTheme text];
	cell.textLabel.numberOfLines = 0;
	cell.textLabel.text = [FGPhrases all][ip.row];
	if (!cell.accessoryView) cell.accessoryView = [self handle];
	cell.hidden = [ip isEqual:self.moving];
	return cell;
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)ip {
	[tableView deselectRowAtIndexPath:ip animated:YES];
	NSString *phrase = [FGPhrases all][ip.row];
	[self edit:phrase done:^(NSString *text) {
		NSMutableArray *list = [[FGPhrases all] mutableCopy];
		NSUInteger i = [list indexOfObject:phrase];
		if (i == NSNotFound || !text.length) return;
		list[i] = text;
		[FGPhrases save:list];
		[self.tableView reloadData];
	}];
}

- (void)tableView:(UITableView *)tableView commitEditingStyle:(UITableViewCellEditingStyle)style forRowAtIndexPath:(NSIndexPath *)ip {
	NSMutableArray *list = [[FGPhrases all] mutableCopy];
	[list removeObjectAtIndex:ip.row];
	[FGPhrases save:list];
	[tableView reloadData];
}

@end

#pragma mark - Saved phrases, as a sheet from the bottom

@interface FGPhraseSheet () <UITableViewDataSource, UITableViewDelegate>
@property (nonatomic, strong) UIView *dim;
@property (nonatomic, strong) UIView *card;
@property (nonatomic, strong) UITableView *table;
@property (nonatomic, strong) FGPills *order;
@property (nonatomic, strong) NSLayoutConstraint *tableHeight;
@property (nonatomic, strong) NSLayoutConstraint *cardBottom;
@property (nonatomic, strong) NSArray<NSString *> *phrases;
@end

@implementation FGPhraseSheet

- (instancetype)init {
	if ((self = [super init])) self.modalPresentationStyle = UIModalPresentationOverFullScreen;
	return self;
}

- (NSArray<NSString *> *)sorted {
	NSArray *all = [FGPhrases all];
	NSInteger o = [[NSUserDefaults standardUserDefaults] integerForKey:@"fg.phrases.order"];
	if (o == 1) return [all sortedArrayUsingComparator:^NSComparisonResult(NSString *a, NSString *b) {
		NSInteger ua = [FGPhrases uses:a], ub = [FGPhrases uses:b];
		return ua == ub ? NSOrderedSame : ua > ub ? NSOrderedAscending : NSOrderedDescending;
	}];
	if (o == 2) return [all sortedArrayUsingSelector:@selector(localizedCaseInsensitiveCompare:)];
	return all;
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.view.backgroundColor = [UIColor clearColor];
	self.dim = [[UIView alloc] initWithFrame:self.view.bounds];
	self.dim.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
	self.dim.backgroundColor = [UIColor colorWithWhite:0 alpha:0.35];
	self.dim.alpha = 0;
	[self.dim addGestureRecognizer:[[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(close)]];
	[self.view addSubview:self.dim];

	self.card = [UIView new];
	self.card.translatesAutoresizingMaskIntoConstraints = NO;
	self.card.backgroundColor = [FGTheme surface];
	self.card.layer.cornerRadius = 16;
	if (@available(iOS 11.0, *)) self.card.layer.maskedCorners = kCALayerMinXMinYCorner | kCALayerMaxXMinYCorner;
	[self.view addSubview:self.card];

	UIView *grab = [UIView new];
	grab.translatesAutoresizingMaskIntoConstraints = NO;
	grab.backgroundColor = [FGTheme border];
	grab.layer.cornerRadius = 2.5;
	UILabel *title = [FGTheme label:17 weight:UIFontWeightSemibold color:[FGTheme text]];
	title.text = L(@"Saved phrases");
	UIButton *manage = [UIButton buttonWithType:UIButtonTypeSystem];
	manage.translatesAutoresizingMaskIntoConstraints = NO;
	[manage setTitle:L(@"Edit") forState:UIControlStateNormal];
	manage.tintColor = [FGTheme accent];
	[manage addTarget:self action:@selector(manage) forControlEvents:UIControlEventTouchUpInside];
	UILabel *help = [FGTheme label:13 weight:UIFontWeightRegular color:[FGTheme muted]];
	[help fg_justify];
	help.text = [FGPhrases all].count ? L(@"Tap a phrase to put it in your message. They stay on this iPhone, as many as you like.")
		: L(@"No saved phrases. Add one with +, or press and hold a message in a chat.");
	self.order = [[FGPills alloc] initWithItems:@[L(@"My order"), L(@"Most used"), L(@"A → Z")]];
	self.order.translatesAutoresizingMaskIntoConstraints = NO;
	self.order.selectedSegmentIndex = MIN(2, MAX(0, [[NSUserDefaults standardUserDefaults] integerForKey:@"fg.phrases.order"]));
	[self.order addTarget:self action:@selector(reorder) forControlEvents:UIControlEventValueChanged];
	self.order.hidden = [FGPhrases all].count < 2;

	self.table = [[UITableView alloc] initWithFrame:CGRectZero style:UITableViewStylePlain];
	self.table.translatesAutoresizingMaskIntoConstraints = NO;
	self.table.backgroundColor = [FGTheme surface];
	self.table.separatorColor = [FGTheme border];
	self.table.dataSource = self;
	self.table.delegate = self;
	self.table.rowHeight = UITableViewAutomaticDimension;
	self.table.estimatedRowHeight = 48;
	self.table.tableFooterView = [UIView new];
	for (UIView *v in @[grab, title, help, self.table]) { v.translatesAutoresizingMaskIntoConstraints = NO; [self.card addSubview:v]; }
	[self.card addSubview:manage];
	[self.card addSubview:self.order];

	UILayoutGuide *safe = self.view.safeAreaLayoutGuide;
	self.tableHeight = [self.table.heightAnchor constraintEqualToConstant:0];
	self.cardBottom = [self.card.bottomAnchor constraintEqualToAnchor:self.view.bottomAnchor constant:600];
	UIView *orderOrHelp = self.order.hidden ? help : self.order;
	[NSLayoutConstraint activateConstraints:@[
		[self.card.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor], [self.card.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor],
		self.cardBottom,
		[self.card.topAnchor constraintGreaterThanOrEqualToAnchor:safe.topAnchor constant:60],
		[grab.topAnchor constraintEqualToAnchor:self.card.topAnchor constant:8], [grab.centerXAnchor constraintEqualToAnchor:self.card.centerXAnchor],
		[grab.widthAnchor constraintEqualToConstant:36], [grab.heightAnchor constraintEqualToConstant:5],
		[title.topAnchor constraintEqualToAnchor:grab.bottomAnchor constant:10], [title.leadingAnchor constraintEqualToAnchor:safe.leadingAnchor constant:16],
		[manage.centerYAnchor constraintEqualToAnchor:title.centerYAnchor], [manage.trailingAnchor constraintEqualToAnchor:safe.trailingAnchor constant:-16],
		[help.topAnchor constraintEqualToAnchor:title.bottomAnchor constant:6], [help.leadingAnchor constraintEqualToAnchor:title.leadingAnchor],
		[help.trailingAnchor constraintEqualToAnchor:manage.trailingAnchor],
		[self.order.topAnchor constraintEqualToAnchor:help.bottomAnchor constant:10], [self.order.leadingAnchor constraintEqualToAnchor:title.leadingAnchor],
		[self.order.trailingAnchor constraintLessThanOrEqualToAnchor:manage.trailingAnchor], [self.order.heightAnchor constraintEqualToConstant:32],
		[self.table.topAnchor constraintEqualToAnchor:orderOrHelp.bottomAnchor constant:8],
		[self.table.leadingAnchor constraintEqualToAnchor:self.card.leadingAnchor], [self.table.trailingAnchor constraintEqualToAnchor:self.card.trailingAnchor],
		[self.table.bottomAnchor constraintEqualToAnchor:safe.bottomAnchor],
	]];
	NSLayoutConstraint *fit = self.tableHeight;
	fit.priority = UILayoutPriorityDefaultHigh;   // gives way when the phrases need more than the screen
	fit.active = YES;
	[self reorder];
}

- (void)reorder {
	[[NSUserDefaults standardUserDefaults] setInteger:self.order.selectedSegmentIndex forKey:@"fg.phrases.order"];
	self.phrases = [self sorted];
	[self.table reloadData];
	[self.table layoutIfNeeded];
	self.tableHeight.constant = self.table.contentSize.height;
	[self.view layoutIfNeeded];
}

- (void)viewDidAppear:(BOOL)animated {
	[super viewDidAppear:animated];
	[self.view layoutIfNeeded];
	self.tableHeight.constant = self.table.contentSize.height;
	self.cardBottom.constant = 0;
	[UIView animateWithDuration:0.25 delay:0 options:UIViewAnimationOptionCurveEaseOut animations:^{
		self.dim.alpha = 1;
		[self.view layoutIfNeeded];
	} completion:nil];
}

- (void)close { [self closeThen:nil]; }

- (void)closeThen:(void (^)(void))then {
	self.cardBottom.constant = self.card.bounds.size.height;
	[UIView animateWithDuration:0.2 animations:^{
		self.dim.alpha = 0;
		[self.view layoutIfNeeded];
	} completion:^(BOOL f) {
		[self dismissViewControllerAnimated:NO completion:then];
	}];
}

- (void)manage { [self closeThen:self.onManage]; }

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return self.phrases.count; }

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)ip {
	UITableViewCell *cell = [tableView dequeueReusableCellWithIdentifier:@"p"] ?: [[UITableViewCell alloc] initWithStyle:UITableViewCellStyleDefault reuseIdentifier:@"p"];
	cell.backgroundColor = [FGTheme surface];
	cell.textLabel.textColor = [FGTheme text];
	cell.textLabel.numberOfLines = 0;
	cell.textLabel.text = self.phrases[ip.row];
	UIView *sel = [UIView new];
	sel.backgroundColor = [FGTheme surface2];
	cell.selectedBackgroundView = sel;
	return cell;
}

- (void)tableView:(UITableView *)tableView didSelectRowAtIndexPath:(NSIndexPath *)ip {
	NSString *phrase = self.phrases[ip.row];
	[FGPhrases used:phrase];
	void (^pick)(NSString *) = self.onPick;
	[self closeThen:^{ if (pick) pick(phrase); }];
}

@end

#pragma mark - Several photos from the library (iOS 12 only picks one at a time)

@interface FGLibraryPicker ()
@property (nonatomic, strong) PHFetchResult<PHAsset *> *assets;
@property (nonatomic, strong) NSMutableArray<PHAsset *> *picked;
@property (nonatomic, strong) PHCachingImageManager *images;
@property (nonatomic) NSInteger limit;
@property (nonatomic, copy) void (^completion)(NSArray<NSData *> *jpegs);
@end

@implementation FGLibraryPicker

+ (void)presentFrom:(UIViewController *)vc limit:(NSInteger)limit completion:(void (^)(NSArray<NSData *> *jpegs))completion {
	[PHPhotoLibrary requestAuthorization:^(PHAuthorizationStatus status) {
		dispatch_async(dispatch_get_main_queue(), ^{
			if (status == PHAuthorizationStatusDenied || status == PHAuthorizationStatusRestricted) {
				[FGUtil alert:vc title:L(@"No access to Photos") message:L(@"Allow it in Settings → Privacy → Photos.")];
				return;
			}
			UICollectionViewFlowLayout *layout = [UICollectionViewFlowLayout new];
			layout.minimumInteritemSpacing = 2;
			layout.minimumLineSpacing = 2;
			CGFloat side = floor((MIN(vc.view.bounds.size.width, vc.view.bounds.size.height) - 6) / 4);
			layout.itemSize = CGSizeMake(side, side);
			FGLibraryPicker *p = [[FGLibraryPicker alloc] initWithCollectionViewLayout:layout];
			p.limit = limit;
			p.completion = completion;
			UINavigationController *nav = [[UINavigationController alloc] initWithRootViewController:p];
			nav.modalPresentationStyle = UIModalPresentationFullScreen;
			[vc presentViewController:nav animated:YES completion:nil];
		});
	}];
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.picked = [NSMutableArray array];
	self.images = [PHCachingImageManager new];
	self.collectionView.backgroundColor = [FGTheme background];
	self.collectionView.alwaysBounceVertical = YES;
	[self.collectionView registerClass:[UICollectionViewCell class] forCellWithReuseIdentifier:@"a"];
	PHFetchOptions *o = [PHFetchOptions new];
	o.sortDescriptors = @[[NSSortDescriptor sortDescriptorWithKey:@"creationDate" ascending:NO]];
	self.assets = [PHAsset fetchAssetsWithMediaType:PHAssetMediaTypeImage options:o];
	self.navigationItem.leftBarButtonItem = [[UIBarButtonItem alloc] initWithBarButtonSystemItem:UIBarButtonSystemItemCancel target:self action:@selector(cancel)];
	self.navigationItem.rightBarButtonItem = [[UIBarButtonItem alloc] initWithTitle:L(@"Add") style:UIBarButtonItemStyleDone target:self action:@selector(finish)];
	[self refresh];
}

- (void)refresh {
	self.title = [NSString stringWithFormat:@"%lu / %ld", (unsigned long)self.picked.count, (long)self.limit];
	self.navigationItem.rightBarButtonItem.enabled = self.picked.count > 0;
}

- (void)cancel { [self dismissViewControllerAnimated:YES completion:nil]; }

- (NSInteger)collectionView:(UICollectionView *)cv numberOfItemsInSection:(NSInteger)section { return self.assets.count; }

- (UICollectionViewCell *)collectionView:(UICollectionView *)cv cellForItemAtIndexPath:(NSIndexPath *)ip {
	UICollectionViewCell *cell = [cv dequeueReusableCellWithReuseIdentifier:@"a" forIndexPath:ip];
	UIImageView *iv = [cell.contentView viewWithTag:7];
	UILabel *mark = [cell.contentView viewWithTag:8];
	if (!iv) {
		iv = [[UIImageView alloc] initWithFrame:cell.contentView.bounds];
		iv.tag = 7;
		iv.contentMode = UIViewContentModeScaleAspectFill;
		iv.clipsToBounds = YES;
		[cell.contentView addSubview:iv];
		mark = [[UILabel alloc] initWithFrame:CGRectMake(cell.contentView.bounds.size.width - 26, 4, 22, 22)];
		mark.tag = 8;
		mark.textAlignment = NSTextAlignmentCenter;
		mark.font = [UIFont systemFontOfSize:13 weight:UIFontWeightBold];
		mark.backgroundColor = [FGTheme accent];
		mark.textColor = [FGTheme accentText];
		mark.layer.cornerRadius = 11;
		mark.clipsToBounds = YES;
		[cell.contentView addSubview:mark];
	}
	PHAsset *asset = self.assets[ip.item];
	iv.image = nil;
	NSInteger stamp = cell.tag + 1;
	cell.tag = stamp;
	CGFloat px = cell.bounds.size.width * [UIScreen mainScreen].scale;
	[self.images requestImageForAsset:asset targetSize:CGSizeMake(px, px) contentMode:PHImageContentModeAspectFill options:nil
		resultHandler:^(UIImage *image, NSDictionary *info) { if (cell.tag == stamp && image) iv.image = image; }];
	NSUInteger i = [self.picked indexOfObject:asset];
	mark.hidden = i == NSNotFound;
	mark.text = i == NSNotFound ? nil : [NSString stringWithFormat:@"%lu", (unsigned long)i + 1];
	return cell;
}

- (void)collectionView:(UICollectionView *)cv didSelectItemAtIndexPath:(NSIndexPath *)ip {
	PHAsset *asset = self.assets[ip.item];
	if ([self.picked containsObject:asset]) [self.picked removeObject:asset];
	else if ((NSInteger)self.picked.count < self.limit) [self.picked addObject:asset];
	else return;
	[self refresh];
	[UIView performWithoutAnimation:^{ [cv reloadItemsAtIndexPaths:cv.indexPathsForVisibleItems]; }];
}

- (void)finish {
	self.navigationItem.rightBarButtonItem.enabled = NO;
	self.title = L(@"Loading…");
	NSArray *assets = [self.picked copy];
	dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{
		NSMutableArray *out = [NSMutableArray array];
		PHImageRequestOptions *o = [PHImageRequestOptions new];
		o.synchronous = YES;
		o.networkAccessAllowed = YES;   // photos kept in iCloud
		o.deliveryMode = PHImageRequestOptionsDeliveryModeHighQualityFormat;
		o.resizeMode = PHImageRequestOptionsResizeModeExact;
		for (PHAsset *asset in assets) {
			@autoreleasepool {
				CGFloat s = MIN(1, 1600.0 / MAX(1, MAX(asset.pixelWidth, asset.pixelHeight)));
				[[PHImageManager defaultManager] requestImageForAsset:asset targetSize:CGSizeMake(round(asset.pixelWidth * s), round(asset.pixelHeight * s))
					contentMode:PHImageContentModeAspectFit options:o resultHandler:^(UIImage *image, NSDictionary *info) {
					NSData *jpeg = image ? UIImageJPEGRepresentation(image, 0.85) : nil;
					if (jpeg) [out addObject:jpeg];
				}];
			}
		}
		dispatch_async(dispatch_get_main_queue(), ^{
			[self dismissViewControllerAnimated:YES completion:^{ if (out.count) self.completion(out); }];
		});
	});
}

@end

#pragma mark - Journal of events this app does not know yet
// Kept on the iPhone; used to learn the names of new Grindr events (incoming
// video calls). Known events (messages, taps…) are never written.

@implementation FGJournal

+ (NSString *)path {
	return [[NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, YES).firstObject
		stringByAppendingPathComponent:@"FreeGrindRetro"] stringByAppendingPathComponent:@"events.txt"];
}

+ (BOOL)knows:(NSString *)type {
	static NSSet *known;
	if (!known) known = [NSSet setWithArray:@[@"chat.v1.message_sent", @"chat.v1.message_deleted", @"chat.v1.refresh_dynamic", @"chat.v1.conversation.delete",
		@"chat.v1.conversation.update", @"chat.v1.conversation_read", @"chat.v1.typing_status", @"chat.v1.message.send.response", @"chat.v1.cache_bomb.inbox", @"rightnow.v1.request", @"tap.v1.tap_sent",
		@"ws.connection.established", @"videocall.v1.incoming_call", @"videocall.v1.call_ended", @"rating.v1.banner", @"viewed_me.v1.new_view_received"]];
	return !type.length || [type hasPrefix:@"fg."] || [known containsObject:type];
}

// A new version starts with an empty journal: what it holds is about this one.
+ (void)startOver {
	NSUserDefaults *d = [NSUserDefaults standardUserDefaults];
	NSString *build = [[NSBundle mainBundle] objectForInfoDictionaryKey:@"CFBundleVersion"] ?: @"";
	if ([[d stringForKey:@"fg.journal.build"] isEqualToString:build]) return;
	[d setObject:build forKey:@"fg.journal.build"];
	[self clear];
}

// Answers that are no trouble: kept by Grindr for its subscribers (the app says so where
// it matters), a conversation or an album that the other person closed.
+ (BOOL)expects:(NSInteger)status path:(NSString *)path {
	if (status == 402) return YES;
	return status == 403 && ([path hasPrefix:@"/v5/chat/conversation/"] || [path rangeOfString:@"/albums/"].location != NSNotFound);
}

+ (void)record:(NSString *)type payload:(id)payload {
	if ([self knows:type]) return;
	[self startOver];
	NSMutableArray *lines = [[self lines] mutableCopy];
	NSDateFormatter *f = [NSDateFormatter new];
	f.dateFormat = @"yyyy-MM-dd HH:mm:ss";
	NSString *json = [NSJSONSerialization isValidJSONObject:payload] ? [FGUtil jsonString:payload] : @"";
	if (json.length > 800) json = [json substringToIndex:800];
	// The same thing again: one line, with the number of times.
	NSString *what = [NSString stringWithFormat:@"%@  %@", type, json], *last = lines.lastObject;
	NSInteger times = 1;
	if (last.length > 21) {
		NSString *before = [last substringFromIndex:21];
		NSRange x = [before rangeOfString:@"  ×[0-9]+$" options:NSRegularExpressionSearch];
		if (x.location != NSNotFound) { times = [[before substringFromIndex:x.location + 3] integerValue]; before = [before substringToIndex:x.location]; }
		if ([before isEqualToString:what]) { times++; [lines removeLastObject]; } else times = 1;
	}
	if (times > 1) what = [what stringByAppendingFormat:@"  ×%ld", (long)times];
	[lines addObject:[NSString stringWithFormat:@"%@  %@", [f stringFromDate:[NSDate date]], what]];
	while (lines.count > 100) [lines removeObjectAtIndex:0];
	[[lines componentsJoinedByString:@"\n"] writeToFile:[self path] atomically:YES encoding:NSUTF8StringEncoding error:nil];
}

+ (NSArray<NSString *> *)lines {
	NSString *text = [NSString stringWithContentsOfFile:[self path] encoding:NSUTF8StringEncoding error:nil];
	return text.length ? [text componentsSeparatedByString:@"\n"] : @[];
}

+ (NSString *)report {
	NSBundle *b = [NSBundle mainBundle];
	return [NSString stringWithFormat:@"Free Grind Retro %@ (%@), iOS %@, %@\n%@", [b objectForInfoDictionaryKey:@"CFBundleShortVersionString"],
		[b objectForInfoDictionaryKey:@"CFBundleVersion"], [UIDevice currentDevice].systemVersion, [self model], [[self lines] componentsJoinedByString:@"\n"]];
}

+ (NSString *)model {
	struct utsname u;
	return uname(&u) == 0 ? @(u.machine) : @"";
}

+ (void)clear { [[NSFileManager defaultManager] removeItemAtPath:[self path] error:nil]; }

@end

#pragma mark - Journal screen

@implementation FGJournalViewController

- (void)viewDidLoad {
	[super viewDidLoad];
	self.title = L(@"Journal");
	[FGJournal startOver];
	self.tableView.backgroundColor = [FGTheme background];
	self.tableView.tableFooterView = [UIView new];
	self.navigationItem.rightBarButtonItems = @[
		[[UIBarButtonItem alloc] initWithTitle:L(@"Copy") style:UIBarButtonItemStyleDone target:self action:@selector(copyAll)],
		[[UIBarButtonItem alloc] initWithTitle:L(@"Clear") style:UIBarButtonItemStylePlain target:self action:@selector(clear)]];
}

- (void)copyAll {
	[UIPasteboard generalPasteboard].string = [FGJournal report];
	[FGUtil alert:self title:L(@"Copied") message:L(@"Paste it in your report. Read it first: it can hold profile numbers.")];
}

- (void)clear { [FGJournal clear]; [self.tableView reloadData]; }

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section { return [FGJournal lines].count; }

- (NSString *)tableView:(UITableView *)tableView titleForHeaderInSection:(NSInteger)section {
	return L(@"What Grindr refused, crashes and pages that failed. It stays on this iPhone until you copy it.");
}

- (NSString *)tableView:(UITableView *)tableView titleForFooterInSection:(NSInteger)section { return [FGJournal lines].count ? nil : L(@"Nothing to report."); }

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)ip {
	UITableViewCell *cell = [tableView dequeueReusableCellWithIdentifier:@"j"] ?: [[UITableViewCell alloc] initWithStyle:UITableViewCellStyleDefault reuseIdentifier:@"j"];
	NSArray *lines = [FGJournal lines];
	cell.backgroundColor = [FGTheme background];
	cell.selectionStyle = UITableViewCellSelectionStyleNone;
	cell.textLabel.numberOfLines = 0;
	cell.textLabel.textColor = [FGTheme text];
	cell.textLabel.font = [UIFont fontWithName:@"Menlo" size:11] ?: [UIFont systemFontOfSize:11];
	cell.textLabel.text = ip.row < (NSInteger)lines.count ? lines[lines.count - 1 - ip.row] : nil;
	return cell;
}

@end
