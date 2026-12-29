#import "FG.h"
#import <objc/runtime.h>

// Controls shared by the screens (the Android app has the same ones in Kit.kt):
// the double slider, the pill selector, the round buttons of the map, and long
// texts straight on both sides.

#pragma mark - Double slider

@interface FGRangeSlider ()
@property (nonatomic) NSInteger holding;   // 1: from, 2: to
@end

@implementation FGRangeSlider

- (instancetype)initWithFrame:(CGRect)frame {
	if ((self = [super initWithFrame:frame])) {
		self.backgroundColor = [UIColor clearColor];
		self.contentMode = UIViewContentModeRedraw;
	}
	return self;
}

- (CGSize)intrinsicContentSize { return CGSizeMake(UIViewNoIntrinsicMetric, 36); }

- (CGFloat)xOf:(NSInteger)v {
	CGFloat r = 14;
	return r + (self.bounds.size.width - 2 * r) * (v - self.minimum) / MAX(1, self.maximum - self.minimum);
}

- (void)drawRect:(CGRect)rect {
	CGFloat y = CGRectGetMidY(self.bounds), a = [self xOf:self.from], b = [self xOf:self.to];
	[[FGTheme border] setFill];
	[[UIBezierPath bezierPathWithRoundedRect:CGRectMake(12, y - 2, self.bounds.size.width - 24, 4) cornerRadius:2] fill];
	[[FGTheme accent] setFill];
	UIRectFill(CGRectMake(a, y - 2, b - a, 4));
	CGContextRef c = UIGraphicsGetCurrentContext();
	for (NSNumber *x in @[@(a), @(b)]) {
		UIBezierPath *thumb = [UIBezierPath bezierPathWithOvalInRect:CGRectMake(x.doubleValue - 12, y - 12, 24, 24)];
		CGContextSaveGState(c);
		CGContextSetShadowWithColor(c, CGSizeMake(0, 1), 3, [UIColor colorWithWhite:0 alpha:0.4].CGColor);
		[[UIColor whiteColor] setFill];
		[thumb fill];
		CGContextRestoreGState(c);
		thumb.lineWidth = 2;
		[[FGTheme accent] setStroke];
		[thumb stroke];
	}
}

- (NSInteger)valueAt:(CGPoint)p {
	double t = (p.x - 14) / MAX(1, self.bounds.size.width - 28);
	return MAX(self.minimum, MIN(self.maximum, self.minimum + (NSInteger)lround(t * (self.maximum - self.minimum))));
}

- (BOOL)beginTrackingWithTouch:(UITouch *)touch withEvent:(UIEvent *)event {
	CGPoint p = [touch locationInView:self];
	CGFloat a = fabs(p.x - [self xOf:self.from]), b = fabs(p.x - [self xOf:self.to]);
	// One on top of the other: the one that can still go that way.
	if (a == b) self.holding = [self valueAt:p] < self.from || self.from == self.maximum ? 1 : 2;
	else self.holding = a < b ? 1 : 2;
	return [self continueTrackingWithTouch:touch withEvent:event];
}

- (BOOL)continueTrackingWithTouch:(UITouch *)touch withEvent:(UIEvent *)event {
	NSInteger v = [self valueAt:[touch locationInView:self]];
	if (self.holding == 1) self.from = MIN(v, self.to); else self.to = MAX(v, self.from);
	[self setNeedsDisplay];
	[self sendActionsForControlEvents:UIControlEventValueChanged];
	return YES;
}

- (void)endTrackingWithTouch:(UITouch *)touch withEvent:(UIEvent *)event { [self sendActionsForControlEvents:UIControlEventEditingDidEnd]; }
- (void)cancelTrackingWithEvent:(UIEvent *)event { [self sendActionsForControlEvents:UIControlEventEditingDidEnd]; }

// The list around must not scroll while a thumb is held.
- (BOOL)gestureRecognizerShouldBegin:(UIGestureRecognizer *)g { return ![g isKindOfClass:[UIPanGestureRecognizer class]]; }

@end

@interface FGRangeView ()
@property (nonatomic, strong) UILabel *value;
@property (nonatomic, strong) FGRangeSlider *slider;
@property (nonatomic, copy) NSString *(^show)(NSInteger);
@end

@implementation FGRangeView

- (instancetype)initWithTitle:(NSString *)title min:(NSInteger)min max:(NSInteger)max from:(NSInteger)from to:(NSInteger)to show:(NSString *(^)(NSInteger))show {
	if ((self = [super initWithFrame:CGRectZero])) {
		_show = [show copy];
		UILabel *name = [FGTheme label:17 weight:UIFontWeightRegular color:[FGTheme text]];
		name.text = title;
		_value = [FGTheme label:17 weight:UIFontWeightRegular color:[FGTheme muted]];
		[_value setContentCompressionResistancePriority:UILayoutPriorityRequired forAxis:UILayoutConstraintAxisHorizontal];
		[_value setContentHuggingPriority:UILayoutPriorityRequired forAxis:UILayoutConstraintAxisHorizontal];
		_slider = [[FGRangeSlider alloc] initWithFrame:CGRectZero];
		_slider.minimum = min; _slider.maximum = max;
		_slider.from = MAX(min, MIN(max, from > 0 ? from : min));
		_slider.to = MAX(_slider.from, MIN(max, to > 0 ? to : max));
		_slider.accessibilityLabel = title;
		[_slider addTarget:self action:@selector(moved) forControlEvents:UIControlEventValueChanged];
		[_slider addTarget:self action:@selector(released) forControlEvents:UIControlEventEditingDidEnd];
		// The two ends of the line.
		UILabel *low = [FGTheme label:12 weight:UIFontWeightRegular color:[FGTheme muted]], *high = [FGTheme label:12 weight:UIFontWeightRegular color:[FGTheme muted]];
		low.text = show(min); high.text = show(max);
		[high setContentHuggingPriority:UILayoutPriorityRequired forAxis:UILayoutConstraintAxisHorizontal];
		UIStackView *v = [[UIStackView alloc] initWithArrangedSubviews:@[[[UIStackView alloc] initWithArrangedSubviews:@[name, _value]], _slider,
			[[UIStackView alloc] initWithArrangedSubviews:@[low, high]]]];
		v.axis = UILayoutConstraintAxisVertical;
		v.spacing = 2;
		v.translatesAutoresizingMaskIntoConstraints = NO;
		[self addSubview:v];
		[NSLayoutConstraint activateConstraints:@[[v.topAnchor constraintEqualToAnchor:self.topAnchor], [v.bottomAnchor constraintEqualToAnchor:self.bottomAnchor],
			[v.leadingAnchor constraintEqualToAnchor:self.leadingAnchor], [v.trailingAnchor constraintEqualToAnchor:self.trailingAnchor], [_slider.heightAnchor constraintEqualToConstant:36]]];
		[self say];
	}
	return self;
}

- (BOOL)any { return self.slider.from == self.slider.minimum && self.slider.to == self.slider.maximum; }
- (NSInteger)from { return self.any ? 0 : self.slider.from; }
- (NSInteger)to { return self.any ? 0 : self.slider.to; }

- (void)say {
	self.value.text = self.any ? L(@"Any") : [NSString stringWithFormat:@"%@ – %@", self.show(self.slider.from), self.show(self.slider.to)];
	self.value.textColor = self.any ? [FGTheme muted] : [FGTheme accent];
	self.slider.accessibilityValue = self.value.text;
}

- (void)moved { [self say]; if (self.onMove) self.onMove(); }

- (void)clear {
	self.slider.from = self.slider.minimum;
	self.slider.to = self.slider.maximum;
	[self.slider setNeedsDisplay];
	[self moved];
	[self released];
}
- (void)released { if (self.onDone) self.onDone(self.from, self.to); }

@end

// A page with one double slider (the age in Right Now).
@interface FGRangeViewController ()
@property (nonatomic, strong) FGRangeView *range;
@property (nonatomic, strong) UIButton *clearButton;
@end

@implementation FGRangeViewController

- (instancetype)initWithTitle:(NSString *)title range:(FGRangeView *)range {
	if ((self = [super init])) { self.title = title; _range = range; }
	return self;
}

- (void)viewDidLoad {
	[super viewDidLoad];
	self.view.backgroundColor = [FGTheme background];
	// The same cross as on the Filters page.
	self.clearButton = [FGBar button:@"close" label:L(@"Clear") target:self.range action:@selector(clear)];
	self.navigationItem.rightBarButtonItem = [FGBar right:@[self.clearButton]];
	__weak typeof(self) me = self;
	self.range.onMove = ^{ [me paintClear]; };
	[self paintClear];
	UIView *card = [UIView new];
	card.backgroundColor = [FGTheme surface];
	card.translatesAutoresizingMaskIntoConstraints = NO;
	self.range.translatesAutoresizingMaskIntoConstraints = NO;
	[card addSubview:self.range];
	[self.view addSubview:card];
	UILayoutGuide *safe = self.view.safeAreaLayoutGuide;
	[NSLayoutConstraint activateConstraints:@[[card.topAnchor constraintEqualToAnchor:safe.topAnchor constant:28], [card.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor],
		[card.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor], [self.range.topAnchor constraintEqualToAnchor:card.topAnchor constant:12],
		[self.range.bottomAnchor constraintEqualToAnchor:card.bottomAnchor constant:-10], [self.range.leadingAnchor constraintEqualToAnchor:card.leadingAnchor constant:16],
		[self.range.trailingAnchor constraintEqualToAnchor:card.trailingAnchor constant:-16]]];
}

- (void)paintClear {
	self.clearButton.enabled = self.range.from || self.range.to;
	self.clearButton.tintColor = self.clearButton.enabled ? [FGTheme accent] : [FGTheme muted];
}

@end

#pragma mark - Pill selector

@interface FGPills ()
@property (nonatomic, strong) NSArray<UIButton *> *items;
@end

@implementation FGPills

- (instancetype)initWithItems:(NSArray<NSString *> *)names {
	if ((self = [super initWithFrame:CGRectZero])) {
		self.backgroundColor = [FGTheme surface2];
		self.layer.cornerRadius = 16;
		NSMutableArray *items = [NSMutableArray array];
		CGFloat x = 2;
		// Two long names beside other buttons on a small iPhone: tighter, same height.
		CGFloat side = [UIScreen mainScreen].bounds.size.width <= 320 ? 9 : 14;
		for (NSString *n in names) {
			UIButton *b = [UIButton buttonWithType:UIButtonTypeCustom];
			b.titleLabel.font = [UIFont systemFontOfSize:14 weight:UIFontWeightMedium];
			[b setTitle:n forState:UIControlStateNormal];
			CGFloat w = ceil([n sizeWithAttributes:@{NSFontAttributeName: b.titleLabel.font}].width) + 2 * side;
			b.frame = CGRectMake(x, 2, w, 28);
			b.layer.cornerRadius = 14;
			b.tag = items.count;
			[b addTarget:self action:@selector(tapped:) forControlEvents:UIControlEventTouchUpInside];
			[self addSubview:b];
			[items addObject:b];
			x += w;
		}
		_items = items;
		self.frame = CGRectMake(0, 0, x + 2, 32);
		[self paint];
	}
	return self;
}

- (CGSize)intrinsicContentSize { return self.items.count ? CGSizeMake(CGRectGetMaxX(self.items.lastObject.frame) + 2, 32) : CGSizeZero; }
- (CGSize)sizeThatFits:(CGSize)size { return self.intrinsicContentSize; }

- (void)setSelectedSegmentIndex:(NSInteger)i { _selectedSegmentIndex = i; [self paint]; }

- (void)paint {
	for (UIButton *b in self.items) {
		BOOL on = b.tag == self.selectedSegmentIndex;
		b.backgroundColor = on ? [FGTheme accent] : [UIColor clearColor];
		[b setTitleColor:on ? [FGTheme accentText] : [FGTheme text] forState:UIControlStateNormal];
		b.accessibilityTraits = UIAccessibilityTraitButton | (on ? UIAccessibilityTraitSelected : 0);
	}
}

- (void)tapped:(UIButton *)b {
	if (b.tag == self.selectedSegmentIndex) return;
	self.selectedSegmentIndex = b.tag;
	[self sendActionsForControlEvents:UIControlEventValueChanged];
}

// Touched a little around the pill and between its parts, not only on the words: the nearest
// part is picked.
- (BOOL)pointInside:(CGPoint)p withEvent:(UIEvent *)e { return CGRectContainsPoint(CGRectInset(self.bounds, -12, -8), p); }
- (UIView *)hitTest:(CGPoint)p withEvent:(UIEvent *)e { return (!self.hidden && self.userInteractionEnabled && [self pointInside:p withEvent:e]) ? self : nil; }
- (void)endTrackingWithTouch:(UITouch *)touch withEvent:(UIEvent *)event {
	[super endTrackingWithTouch:touch withEvent:event];
	if (!touch) return;
	CGFloat x = [touch locationInView:self].x;
	UIButton *pick = self.items.lastObject;
	for (UIButton *b in self.items) if (x < CGRectGetMaxX(b.frame)) { pick = b; break; }
	if (pick) [self tapped:pick];
}

@end

#pragma mark - Round buttons of the map

@implementation FGRoundButton

+ (instancetype)icon:(NSString *)icon color:(UIColor *)color symbol:(UIColor *)symbol label:(NSString *)label {
	FGRoundButton *b = [FGRoundButton buttonWithType:UIButtonTypeCustom];
	b.translatesAutoresizingMaskIntoConstraints = NO;
	b.backgroundColor = color;
	[b setImage:[FGIcons named:icon color:symbol] forState:UIControlStateNormal];
	b.layer.cornerRadius = 26;
	b.layer.borderWidth = 1;
	b.layer.borderColor = [UIColor colorWithWhite:1 alpha:0.2].CGColor;
	b.layer.shadowColor = [UIColor blackColor].CGColor;
	b.layer.shadowOpacity = 0.35;
	b.layer.shadowRadius = 5;
	b.layer.shadowOffset = CGSizeMake(0, 2);
	b.accessibilityLabel = label;
	[b.widthAnchor constraintEqualToConstant:52].active = YES;
	[b.heightAnchor constraintEqualToConstant:52].active = YES;
	return b;
}

- (void)setHighlighted:(BOOL)on { [super setHighlighted:on]; self.alpha = on ? 0.6 : 1; }

@end

#pragma mark - Buttons of a title bar

@implementation FGBar

+ (UIButton *)button:(NSString *)icon label:(NSString *)label target:(id)target action:(SEL)action {
	UIButton *b = [UIButton buttonWithType:UIButtonTypeSystem];
	b.translatesAutoresizingMaskIntoConstraints = NO;
	[b setImage:[FGIcons named:icon] forState:UIControlStateNormal];
	b.imageView.contentMode = UIViewContentModeScaleAspectFit;
	b.tintColor = [FGTheme accent];
	b.accessibilityLabel = label;
	[b.widthAnchor constraintEqualToConstant:[UIScreen mainScreen].bounds.size.width <= 320 ? 30 : 34].active = YES;
	[b.heightAnchor constraintEqualToConstant:36].active = YES;
	[b addTarget:target action:action forControlEvents:UIControlEventTouchUpInside];
	return b;
}

+ (UIBarButtonItem *)group:(NSArray<UIButton *> *)buttons {
	UIStackView *s = [[UIStackView alloc] initWithArrangedSubviews:buttons];
	s.translatesAutoresizingMaskIntoConstraints = NO;
	return [[UIBarButtonItem alloc] initWithCustomView:s];
}

// The outer icon against the margin.
+ (UIBarButtonItem *)left:(NSArray<UIButton *> *)buttons {
	buttons.firstObject.contentHorizontalAlignment = UIControlContentHorizontalAlignmentLeft;
	return [self group:buttons];
}
+ (UIBarButtonItem *)right:(NSArray<UIButton *> *)buttons {
	buttons.lastObject.contentHorizontalAlignment = UIControlContentHorizontalAlignmentRight;
	return [self group:buttons];
}

@end

#pragma mark - Back: the arrow alone

// The name of the screen before, next to the arrow, pushes or hides the title.
@implementation UINavigationController (FGBack)

+ (void)load {
	Method a = class_getInstanceMethod(self, @selector(pushViewController:animated:)), b = class_getInstanceMethod(self, @selector(fg_pushViewController:animated:));
	method_exchangeImplementations(a, b);
}

- (void)fg_pushViewController:(UIViewController *)vc animated:(BOOL)animated {
	UINavigationItem *before = self.topViewController.navigationItem;
	if (before && !before.backBarButtonItem) before.backBarButtonItem = [[UIBarButtonItem alloc] initWithTitle:@"" style:UIBarButtonItemStylePlain target:nil action:nil];
	[self fg_pushViewController:vc animated:animated];
}

@end

#pragma mark - Long texts, straight on both sides

@implementation UILabel (FGLongText)

- (void)fg_justify {
	self.numberOfLines = 0;
	self.textAlignment = NSTextAlignmentJustified;
}

@end

// The explanations under the groups of every list: UIKit makes their label.
@implementation UITableViewHeaderFooterView (FGLongText)

+ (void)load {
	Method a = class_getInstanceMethod(self, @selector(layoutSubviews)), b = class_getInstanceMethod(self, @selector(fg_layoutSubviews));
	// layoutSubviews may be inherited: give this class its own first.
	if (class_addMethod(self, @selector(layoutSubviews), method_getImplementation(b), method_getTypeEncoding(b)))
		class_replaceMethod(self, @selector(fg_layoutSubviews), method_getImplementation(a), method_getTypeEncoding(a));
	else method_exchangeImplementations(a, b);
}

- (void)fg_layoutSubviews {
	[self fg_layoutSubviews];
	UILabel *l = self.textLabel;
	if (l.text.length > 45 && l.textAlignment != NSTextAlignmentCenter) l.textAlignment = NSTextAlignmentJustified;
}

@end
