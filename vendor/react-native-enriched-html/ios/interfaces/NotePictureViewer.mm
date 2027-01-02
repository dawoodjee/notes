#import "NotePictureViewer.h"
#import <UniformTypeIdentifiers/UniformTypeIdentifiers.h>

@interface NotePictureViewer () <UIScrollViewDelegate, UITextFieldDelegate, UIActivityItemSource>
@end

@implementation NotePictureViewer {
  NSData *_bytes;
  NSString *_type, *_alt;
  NSDictionary *_text;
  BOOL _editable;
  void (^_finish)(NSString *);
  UIScrollView *_scroll;
  UIImageView *_picture;
  UITextField *_field;
  UIButton *_share;
  NSURL *_shared;
  CGSize _laidOut;
}

- (instancetype)initWithPicture:(UIImage *)image bytes:(NSData *)bytes type:(NSString *)type
                    description:(NSString *)alt editable:(BOOL)editable
                           text:(NSDictionary *)text finish:(void (^)(NSString *))finish {
  if ((self = [super init])) {
    _picture = [[UIImageView alloc] initWithImage:image];
    _bytes = bytes;
    _type = type;
    _alt = alt ?: @"";
    _editable = editable;
    _text = text;
    _finish = finish;
    self.modalPresentationStyle = UIModalPresentationFullScreen;
    self.modalTransitionStyle = UIModalTransitionStyleCrossDissolve;
    self.overrideUserInterfaceStyle = UIUserInterfaceStyleDark;
  }
  return self;
}

- (void)dealloc { [self forgetShared]; }

- (UIButton *)button:(NSString *)word action:(SEL)action {
  UIButtonConfiguration *look = UIButtonConfiguration.grayButtonConfiguration;
  look.cornerStyle = UIButtonConfigurationCornerStyleCapsule;
  look.title = word;
  look.baseForegroundColor = UIColor.whiteColor;
  look.contentInsets = NSDirectionalEdgeInsetsMake(11, 16, 11, 16);
  UIButton *button = [UIButton buttonWithConfiguration:look primaryAction:nil];
  [button addTarget:self action:action forControlEvents:UIControlEventTouchUpInside];
  [button setContentHuggingPriority:UILayoutPriorityRequired forAxis:UILayoutConstraintAxisHorizontal];
  [button setContentCompressionResistancePriority:UILayoutPriorityRequired forAxis:UILayoutConstraintAxisHorizontal];
  return button;
}

- (UIStackView *)row:(NSArray<UIView *> *)views {
  UIStackView *row = [[UIStackView alloc] initWithArrangedSubviews:views];
  row.spacing = 8;
  row.alignment = UIStackViewAlignmentCenter;
  row.translatesAutoresizingMaskIntoConstraints = NO;
  [self.view addSubview:row];
  return row;
}

- (void)viewDidLoad {
  [super viewDidLoad];
  self.view.backgroundColor = [UIColor colorWithRed:0.08 green:0.08 blue:0.086 alpha:1];
  self.view.accessibilityViewIsModal = YES;
  _scroll = [UIScrollView new];
  _scroll.delegate = self;
  _scroll.maximumZoomScale = 6;
  _scroll.showsVerticalScrollIndicator = _scroll.showsHorizontalScrollIndicator = NO;
  _scroll.contentInsetAdjustmentBehavior = UIScrollViewContentInsetAdjustmentNever;
  _scroll.translatesAutoresizingMaskIntoConstraints = NO;
  _picture.contentMode = UIViewContentModeScaleAspectFit;
  _picture.isAccessibilityElement = YES;
  _picture.accessibilityTraits = UIAccessibilityTraitImage;
  _picture.accessibilityLabel = _alt.length ? _alt : _text[@"image"];
  [_scroll addSubview:_picture];
  [self.view addSubview:_scroll];

  UITapGestureRecognizer *twice = [[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(zoom:)];
  twice.numberOfTapsRequired = 2;
  [_scroll addGestureRecognizer:twice];
  UISwipeGestureRecognizer *down = [[UISwipeGestureRecognizer alloc] initWithTarget:self action:@selector(swiped)];
  down.direction = UISwipeGestureRecognizerDirectionDown;
  [_scroll addGestureRecognizer:down];

  _share = [self button:_text[@"share"] action:@selector(share)];
  UIStackView *top = [self row:@[[self button:_text[@"close"] action:@selector(close)], [UIView new], _share]];

  _field = [UITextField new];
  _field.text = _alt;
  _field.delegate = self;
  _field.enabled = _editable;
  _field.font = [UIFont preferredFontForTextStyle:UIFontTextStyleBody];
  _field.adjustsFontForContentSizeCategory = YES;
  _field.returnKeyType = UIReturnKeyDone;
  _field.accessibilityLabel = _text[@"description"];
  _field.attributedPlaceholder = [[NSAttributedString alloc] initWithString:_text[@"description"] ?: @""
      attributes:@{NSForegroundColorAttributeName:[UIColor colorWithWhite:1 alpha:0.6]}];
  _field.backgroundColor = [UIColor colorWithWhite:1 alpha:0.1];
  _field.layer.cornerRadius = 22;
  _field.leftView = [[UIView alloc] initWithFrame:CGRectMake(0,0,16,1)];
  _field.leftViewMode = UITextFieldViewModeAlways;
  _field.rightView = [[UIView alloc] initWithFrame:CGRectMake(0,0,16,1)];
  _field.rightViewMode = UITextFieldViewModeAlways;
  [_field.heightAnchor constraintGreaterThanOrEqualToConstant:44].active = YES;
  NSMutableArray *last = [NSMutableArray array];
  if (_editable || _alt.length) [last addObject:_field];
  if (_editable) {
    UIButton *remove = [self button:_text[@"remove"] action:@selector(remove)];
    UIButtonConfiguration *look = remove.configuration;
    look.baseForegroundColor = [UIColor colorWithRed:1 green:0.675 blue:0.66 alpha:1];
    remove.configuration = look;
    [last addObject:remove];
  }
  UIStackView *bottom = [self row:last];

  UILayoutGuide *safe = self.view.safeAreaLayoutGuide;
  NSLayoutConstraint *rest = [bottom.bottomAnchor constraintEqualToAnchor:safe.bottomAnchor constant:-16];
  rest.priority = UILayoutPriorityDefaultHigh;
  [NSLayoutConstraint activateConstraints:@[
    [top.topAnchor constraintEqualToAnchor:safe.topAnchor constant:12],
    [top.leadingAnchor constraintEqualToAnchor:safe.leadingAnchor constant:16],
    [top.trailingAnchor constraintEqualToAnchor:safe.trailingAnchor constant:-16],
    [bottom.leadingAnchor constraintEqualToAnchor:safe.leadingAnchor constant:16],
    [bottom.trailingAnchor constraintEqualToAnchor:safe.trailingAnchor constant:-16],
    rest,
    [bottom.bottomAnchor constraintLessThanOrEqualToAnchor:self.view.keyboardLayoutGuide.topAnchor constant:-8],
    [_scroll.topAnchor constraintEqualToAnchor:top.bottomAnchor constant:12],
    [_scroll.leadingAnchor constraintEqualToAnchor:self.view.leadingAnchor],
    [_scroll.trailingAnchor constraintEqualToAnchor:self.view.trailingAnchor],
    [_scroll.bottomAnchor constraintEqualToAnchor:bottom.topAnchor constant:-12],
  ]];
  // Signing out takes the pictures with it.
  [NSNotificationCenter.defaultCenter addObserver:self selector:@selector(erased)
                                             name:@"NotesPicturesErased" object:nil];
}

- (void)viewDidLayoutSubviews {
  [super viewDidLayoutSubviews];
  CGSize size = _scroll.bounds.size;
  if (CGSizeEqualToSize(size, _laidOut)) return;
  _laidOut = size;
  _scroll.zoomScale = 1;
  _picture.frame = _scroll.bounds = CGRectMake(0, 0, size.width, size.height);
  _scroll.contentSize = size;
}

- (UIView *)viewForZoomingInScrollView:(UIScrollView *)scrollView { return _picture; }
- (UIStatusBarStyle)preferredStatusBarStyle { return UIStatusBarStyleLightContent; }

- (void)zoom:(UITapGestureRecognizer *)tap {
  if (_scroll.zoomScale > 1) { [_scroll setZoomScale:1 animated:YES]; return; }
  CGPoint p = [tap locationInView:_picture];
  CGSize size = CGSizeMake(_laidOut.width/3, _laidOut.height/3);
  [_scroll zoomToRect:CGRectMake(p.x-size.width/2, p.y-size.height/2, size.width, size.height) animated:YES];
}

- (void)swiped { if (_scroll.zoomScale <= 1) [self close]; }
- (BOOL)accessibilityPerformEscape { [self close]; return YES; }
- (BOOL)textFieldShouldReturn:(UITextField *)field { [field resignFirstResponder]; return YES; }

- (NSArray<UIKeyCommand *> *)keyCommands {
  return @[[UIKeyCommand keyCommandWithInput:UIKeyInputEscape modifierFlags:0 action:@selector(close)]];
}

- (void)close {
  NSString *alt = _field.text ?: @"";
  [self leave:_editable && ![alt isEqual:_alt] ? alt : nil changed:_editable && ![alt isEqual:_alt]];
}
- (void)remove { [self leave:nil changed:YES]; }
- (void)erased { [self leave:nil changed:NO]; }

- (void)leave:(NSString *)alt changed:(BOOL)changed {
  void (^finish)(NSString *) = _finish;
  _finish = nil;
  if (finish && changed) finish(alt);
  [self.presentingViewController dismissViewControllerAnimated:YES completion:nil];
}

- (void)forgetShared {
  if (_shared) [NSFileManager.defaultManager removeItemAtURL:_shared error:nil];
  _shared = nil;
}

// MARK: - Sharing

- (id)activityViewControllerPlaceholderItem:(UIActivityViewController *)sheet { return _shared; }

// The clipboard only remembers where a file is, and the file is gone once the sheet closes. It gets the picture itself.
- (id)activityViewController:(UIActivityViewController *)sheet itemForActivityType:(UIActivityType)type {
  return [type isEqual:UIActivityTypeCopyToPasteboard] ? _bytes : _shared;
}

- (NSString *)activityViewController:(UIActivityViewController *)sheet dataTypeIdentifierForActivityType:(UIActivityType)type {
  return [UTType typeWithMIMEType:_type].identifier ?: UTTypeImage.identifier;
}

// The only time a picture is on disk as itself: while it is handed to another app.
- (void)share {
  NSString *name = [NSString stringWithFormat:@"%@.%@", _text[@"image"], [_type componentsSeparatedByString:@"/"].lastObject];
  NSURL *url = [NSFileManager.defaultManager.temporaryDirectory URLByAppendingPathComponent:name];
  if (![_bytes writeToURL:url options:NSDataWritingAtomic | NSDataWritingFileProtectionComplete error:nil]) return;
  _shared = url;
  UIActivityViewController *sheet = [[UIActivityViewController alloc] initWithActivityItems:@[self] applicationActivities:nil];
  // Would need permission for the photo library, and ends the app without it.
  sheet.excludedActivityTypes = @[UIActivityTypeSaveToCameraRoll];
  sheet.popoverPresentationController.sourceView = _share;
  sheet.completionWithItemsHandler = ^(UIActivityType type, BOOL done, NSArray *items, NSError *error) { [self forgetShared]; };
  [self presentViewController:sheet animated:YES completion:nil];
}
@end
