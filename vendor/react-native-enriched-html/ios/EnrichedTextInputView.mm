#import "EnrichedTextInputView.h"
#import "CoreText/CoreText.h"
#import "extensions/ColorExtension.h"
#import "extensions/LayoutManagerExtension.h"
#import "extensions/StringExtension.h"
#import "generated/ReactCodegen/ReactNativeEnrichedSpec/EventEmitters.h"
#import "generated/ReactCodegen/ReactNativeEnrichedSpec/Props.h"
#import "generated/ReactCodegen/ReactNativeEnrichedSpec/RCTComponentViewHelpers.h"
#import "htmlParser/HtmlParser.h"
#import "interfaces/ImageAttachment.h"
#import "interfaces/LinkCard.h"
#import "interfaces/NotesLinks.h"
#import "interfaces/CodePanel.h"
#import "interfaces/StyleHeaders.h"
#import "internals/EnrichedTextInputViewComponentDescriptor.h"
#import "utils/AlignmentUtils.h"
#import "utils/AttachmentLayoutUtils.h"
#import "utils/DotReplacementUtils.h"
#import "utils/KeyboardUtils.h"
#import "utils/ListIntegrityUtils.h"
#import "utils/ParagraphAttributesUtils.h"
#import "utils/ShortcutsUtils.h"
#import "utils/StyleUtils.h"
#import "utils/TextBlockTapGestureRecognizer.h"
#import "utils/TextInsertionUtils.h"
#import "utils/TextListsUtils.h"
#import "utils/WordsUtils.h"
#import "utils/ZeroWidthSpaceUtils.h"
#import <React/RCTConversions.h>
#import <React/RCTConvert.h>
#import <React/RCTFabricComponentsPlugins.h>
#import <React/UIView+React.h>
#import <folly/dynamic.h>
#import <react/utils/ManagedObjectWrapper.h>

#define GET_STYLE_STATE(TYPE_ENUM)                                             \
  {.isActive = [self isStyleActive:TYPE_ENUM],                                 \
   .isBlocking = [self isStyle:TYPE_ENUM activeInMap:blockingStyles],          \
   .isConflicting = [self isStyle:TYPE_ENUM activeInMap:conflictingStyles]}

#define GET_LIST_STYLE_STATE(TYPE_ENUM)                                        \
  {                                                                            \
    .isActive = [self isStyleActive:TYPE_ENUM],                                \
    .isBlocking = [self isStyle:TYPE_ENUM activeInMap:blockingStyles],         \
    .isConflicting = [self isStyle:TYPE_ENUM activeInMap:conflictingStyles],   \
    .depth = static_cast<int>([self listDepthAtSelectionForType:TYPE_ENUM])    \
  }

using namespace facebook::react;

@interface EnrichedTextInputView () <
    RCTEnrichedTextInputViewViewProtocol, UITextViewDelegate,
    UIGestureRecognizerDelegate, NSTextStorageDelegate, NSObject>

@end

@implementation EnrichedTextInputView {
  EnrichedTextInputViewShadowNode::ConcreteState::Shared _state;
  // Vendored (patch 0025): the painted Find match, behind the text.
  // Vendored (patch 0008): swipe-to-indent, enabled by `listSwipeNesting`.
  UISwipeGestureRecognizer *_listSwipeRight;
  UISwipeGestureRecognizer *_listSwipeLeft;
  // Vendored (patch 0020): a tap or swipe in the margin beside a line.
  UITapGestureRecognizer *_marginTap;
  UISwipeGestureRecognizer *_marginSwipeRight;
  UISwipeGestureRecognizer *_marginSwipeLeft;
  int _componentViewHeightUpdateCounter;
  NSMutableSet<NSNumber *> *_activeStyles;
  NSMutableSet<NSNumber *> *_blockedStyles;
  NotesLinks *_notesLinks;
  BOOL _pictureEdit;
  LinkData *_recentlyActiveLinkData;
  NSRange _recentlyActiveLinkRange;
  NSString *_recentInputString;
  NSString *_recentNotesText;
  MentionParams *_recentlyActiveMentionParams;
  NSRange _recentlyActiveMentionRange;
  NSString *_recentlyEmittedHtml;
  BOOL _emitHtml;
  UILabel *_placeholderLabel;
  UIColor *_placeholderColor;
  BOOL _emitFocusBlur;
  BOOL _emitTextChange;
  BOOL _emitScroll;
  CGPoint _lastEmittedContentOffset;
  // Vendored (patch 0029): where the view must stay, and until when.
  CGFloat _heldScroll;
  CFTimeInterval _holdScrollUntil;
  NSMutableDictionary<NSValue *, UIImageView *> *_attachmentViews;
  NSArray<NSDictionary *> *_contextMenuItems;
  NSString *_submitBehavior;
  NSDictionary<NSAttributedStringKey, id> *_capturedAttributesBeforeChange;
  NSRange _capturedReplacementRange;
  NSString *_recentlyEmittedAlignment;
  CustomStyleData *_recentlyEmittedCustomStyle;
  NSMutableDictionary<NSNumber *, NSNumber *> *_recentlyEmittedListDepths;
  CGFloat _blockSpacing;
  NSAttributedString *_freshRule;
  NSUInteger _ruleStart;
  NSUInteger _literalRuleStart;
}

@synthesize blockEmitting = blockEmitting;

// MARK: - Component utils

+ (ComponentDescriptorProvider)componentDescriptorProvider {
  return concreteComponentDescriptorProvider<
      EnrichedTextInputViewComponentDescriptor>();
}

Class<RCTComponentViewProtocol> EnrichedTextInputViewCls(void) {
  return EnrichedTextInputView.class;
}

+ (BOOL)shouldBeRecycled {
  return NO;
}

// MARK: - EnrichedViewHost protocol

- (UITextView *)textView {
  return textView;
}

- (EnrichedConfig *)config {
  return config;
}

- (NSDictionary<NSNumber *, id> *)stylesDict {
  return stylesDict;
}

- (InputAttributesManager *)attributesManager {
  return attributesManager;
}

- (NSMutableDictionary<NSNumber *, NSArray<NSNumber *> *> *)conflictingStyles {
  return conflictingStyles;
}

- (NSMutableDictionary<NSNumber *, NSArray<NSNumber *> *> *)blockingStyles {
  return blockingStyles;
}

- (NSMutableDictionary<NSAttributedStringKey, id> *)defaultTypingAttributes {
  return defaultTypingAttributes;
}

// MARK: - Init

- (instancetype)initWithFrame:(CGRect)frame {
  if (self = [super initWithFrame:frame]) {
    static const auto defaultProps =
        std::make_shared<const EnrichedTextInputViewProps>();
    _props = defaultProps;
    [self setDefaults];
    [self setupTextView];
    _notesLinks = [[NotesLinks alloc] initWithInput:self];
    _notesPictures = [[NotesPictures alloc] initWithInput:self];
    [self setupPlaceholderLabel];
    self.contentView = textView;
  }
  return self;
}

- (void)setDefaults {
  _componentViewHeightUpdateCounter = 0;
  _activeStyles = [[NSMutableSet alloc] init];
  _blockedStyles = [[NSMutableSet alloc] init];
  _recentlyActiveLinkRange = NSMakeRange(0, 0);
  _recentlyActiveMentionRange = NSMakeRange(0, 0);
  _recentlyEmittedAlignment = @"left";
  _recentlyEmittedListDepths = [[NSMutableDictionary alloc] init];
  _recentInputString = @"";
  _recentNotesText = @"";
  _recentlyEmittedHtml = @"<html>\n<p></p>\n</html>";
  _freshRule = nil;
  _ruleStart = NSNotFound;
  _literalRuleStart = NSNotFound;
  _emitHtml = NO;
  blockEmitting = NO;
  preserveTypingAttributesOnNextEmptyCheck = NO;
  _emitFocusBlur = YES;
  _emitTextChange = NO;
  _emitScroll = NO;
  dotReplacementRange = nullptr;

  defaultTypingAttributes =
      [[NSMutableDictionary<NSAttributedStringKey, id> alloc] init];

  stylesDict = [StyleUtils stylesDictForHost:self isInput:YES];
  conflictingStyles = [[StyleUtils conflictMap] mutableCopy];
  blockingStyles = [[StyleUtils blockingMap] mutableCopy];

  parser = [[InputHtmlParser alloc] initWithInput:self];
  _attachmentViews = [[NSMutableDictionary alloc] init];
  attributesManager = [[InputAttributesManager alloc] initWithInput:self];
}

- (void)setupTextView {
  textView = [[EnrichedInputTextView alloc] init];
  textView.backgroundColor = UIColor.clearColor;
  textView.textContainerInset = UIEdgeInsetsMake(0, 0, 0, 0);
  textView.textContainer.lineFragmentPadding = 0;
  textView.delegate = self;
  textView.input = self;
  // Keep the editable UIKit element available to VoiceOver, including its
  // attributed attachments. The Fabric wrapper has no text of its own.
  self.isAccessibilityElement = NO;
  textView.isAccessibilityElement = YES;
  textView.layoutManager.input = self;
  textView.layoutManager.delegate = self;
  textView.textStorage.delegate = self;

  textView.adjustsFontForContentSizeCategory = YES;
  [textView addGestureRecognizer:[[TextBlockTapGestureRecognizer alloc]
                                     initWithInput:self
                                            action:@selector(onTextBlockTap:)]];

  // Vendored (patch 0008). Added after the text-block tap, which makes every
  // recognizer present when IT is created wait for it to fail; a swipe must
  // not wait on a tap. Off until `listSwipeNesting` turns them on.
  _listSwipeRight = [[UISwipeGestureRecognizer alloc]
      initWithTarget:self
              action:@selector(onListSwipe:)];
  _listSwipeRight.direction = UISwipeGestureRecognizerDirectionRight;
  _listSwipeLeft = [[UISwipeGestureRecognizer alloc]
      initWithTarget:self
              action:@selector(onListSwipe:)];
  _listSwipeLeft.direction = UISwipeGestureRecognizerDirectionLeft;
  for (UISwipeGestureRecognizer *gr in @[ _listSwipeRight, _listSwipeLeft ]) {
    gr.delegate = self;
    gr.enabled = NO;
    [textView addGestureRecognizer:gr];
  }

  // Patch 0020: React Native lays the text view out inside this view's
  // padding (the note's margin), so touches there land on this view and the
  // text view never sees them. A second pair of swipes, and a tap, on this
  // view cover that margin. They stay off the text view's own touches, which
  // the pair above already handles.
  _marginSwipeRight = [[UISwipeGestureRecognizer alloc]
      initWithTarget:self
              action:@selector(onListSwipe:)];
  _marginSwipeRight.direction = UISwipeGestureRecognizerDirectionRight;
  _marginSwipeLeft = [[UISwipeGestureRecognizer alloc]
      initWithTarget:self
              action:@selector(onListSwipe:)];
  _marginSwipeLeft.direction = UISwipeGestureRecognizerDirectionLeft;
  for (UISwipeGestureRecognizer *gr in @[ _marginSwipeRight, _marginSwipeLeft ]) {
    gr.delegate = self;
    gr.enabled = NO;
    [self addGestureRecognizer:gr];
  }

  // A tap in the margin puts the caret on the line beside it.
  _marginTap = [[UITapGestureRecognizer alloc]
      initWithTarget:self
              action:@selector(onMarginTap:)];
  _marginTap.delegate = self;
  // React Native still sees the tap, as it did before this recognizer.
  _marginTap.cancelsTouchesInView = NO;
  [self addGestureRecognizer:_marginTap];
}

// Only touches in the margin: inside the text view, the text view's own tap
// handling places the caret.
- (BOOL)gestureRecognizer:(UIGestureRecognizer *)gestureRecognizer
       shouldReceiveTouch:(UITouch *)touch {
  BOOL marginSwipe = gestureRecognizer == _marginSwipeRight ||
                     gestureRecognizer == _marginSwipeLeft;
  BOOL lineSwipe = gestureRecognizer == _listSwipeRight ||
                   gestureRecognizer == _listSwipeLeft;
  if (gestureRecognizer != _marginTap && !marginSwipe && !lineSwipe) {
    return YES;
  }
  BOOL inText =
      CGRectContainsPoint(textView.bounds, [touch locationInView:textView]);
  if (gestureRecognizer == _marginTap) {
    return !inText;
  }
  if (marginSwipe && inText) {
    return NO;
  }
  // A swipe only looks at a touch on a list line, away from the screen's
  // outer 24 points (EDGE_RESERVED in the app), which belong to going back.
  return [touch locationInView:nil].x >= 24 &&
         [self isListLineAtPoint:[touch locationInView:self]];
}

// Vendored (patch 0020): whether a point (this view's coordinates) is on a
// list item's line, margins included.
- (BOOL)isListLineAtPoint:(CGPoint)point {
  NSUInteger offset = [self characterIndexOnLineAtPoint:point];
  if (offset == NSNotFound) {
    return NO;
  }
  NSRange range = [textView.textStorage.string
      paragraphRangeForRange:NSMakeRange(offset, 0)];
  return [self activeListStyleForRange:range] != nullptr;
}

// Vendored (patch 0020): the character on the line under a point in this
// view's coordinates, the point moved sideways into the text if it is in the
// margin. NSNotFound when the point is above, below or between lines.
- (NSUInteger)characterIndexOnLineAtPoint:(CGPoint)point {
  CGPoint p = [self convertPoint:point toView:textView];
  CGFloat width = textView.bounds.size.width;
  p.x = MAX(0, MIN(p.x, width - 1));
  UIEdgeInsets inset = textView.textContainerInset;
  CGPoint inContainer = CGPointMake(p.x - inset.left, p.y - inset.top);
  NSLayoutManager *layoutManager = textView.layoutManager;
  if (textView.textStorage.length == 0) {
    return NSNotFound;
  }
  NSUInteger glyph =
      [layoutManager glyphIndexForPoint:inContainer
                        inTextContainer:textView.textContainer
         fractionOfDistanceThroughGlyph:nil];
  // The line's own band, not the caret's: at the end of a wrapped line the
  // caret is drawn on the NEXT line, which made a swipe there do nothing.
  CGRect line = [layoutManager lineFragmentRectForGlyphAtIndex:glyph
                                                effectiveRange:nil];
  if (inContainer.y < CGRectGetMinY(line) - 4 ||
      inContainer.y > CGRectGetMaxY(line) + 4) {
    return NSNotFound;
  }
  return [layoutManager characterIndexForGlyphAtIndex:glyph];
}

- (void)onMarginTap:(UITapGestureRecognizer *)gr {
  if (gr.state != UIGestureRecognizerStateEnded) {
    return;
  }
  CGPoint point = [gr locationInView:self];
  CGPoint p = [self convertPoint:point toView:textView];
  if ([self characterIndexOnLineAtPoint:point] == NSNotFound) {
    return;
  }
  // The nearest place in the text, as a tap just inside the margin would give.
  p.x = MAX(0, MIN(p.x, textView.bounds.size.width - 1));
  UITextPosition *position = [textView closestPositionToPoint:p];
  if (position == nil) {
    return;
  }
  if (![textView isFirstResponder]) {
    [textView becomeFirstResponder];
  }
  textView.selectedTextRange = [textView textRangeFromPosition:position
                                                    toPosition:position];
}

// Alongside the text view's own recognizers (scrolling, selection), never
// instead of them: a swipe that isn't on a list item must change nothing.
- (BOOL)gestureRecognizer:(UIGestureRecognizer *)gestureRecognizer
    shouldRecognizeSimultaneouslyWithGestureRecognizer:
        (UIGestureRecognizer *)otherGestureRecognizer {
  return gestureRecognizer == _listSwipeRight ||
         gestureRecognizer == _listSwipeLeft ||
         gestureRecognizer == _marginSwipeRight ||
         gestureRecognizer == _marginSwipeLeft ||
         gestureRecognizer == _marginTap;
}

- (void)onListSwipe:(UISwipeGestureRecognizer *)gr {
  if (gr.state != UIGestureRecognizerStateEnded) {
    return;
  }
  // For a swipe, locationInView: is where the finger came DOWN -- the line
  // the user meant -- not where it lifted.
  CGPoint start = [gr locationInView:self];
  // Patch 0020: the first 24 points of the SCREEN are the system's back
  // gesture. Measured from the window, so on an iPad with the list beside the
  // note, the margin beside the note's lines still swipes.
  // (locationInView:nil reads {0,0} once a swipe has ended, so convert.)
  if ([self convertPoint:start toView:nil].x < 24) {
    return;
  }
  [self nestListAtPoint:start
             increasing:gr.direction == UISwipeGestureRecognizerDirectionRight];
}

- (void)setupPlaceholderLabel {
  _placeholderLabel = [[UILabel alloc] initWithFrame:CGRectZero];
  _placeholderLabel.translatesAutoresizingMaskIntoConstraints = NO;
  [textView addSubview:_placeholderLabel];
  [NSLayoutConstraint activateConstraints:@[
    [_placeholderLabel.leadingAnchor
        constraintEqualToAnchor:textView.leadingAnchor],
    [_placeholderLabel.widthAnchor
        constraintEqualToAnchor:textView.widthAnchor],
    [_placeholderLabel.topAnchor constraintEqualToAnchor:textView.topAnchor],
    [_placeholderLabel.bottomAnchor
        constraintEqualToAnchor:textView.bottomAnchor]
  ]];
  _placeholderLabel.lineBreakMode = NSLineBreakByTruncatingTail;
  _placeholderLabel.text = @"";
  _placeholderLabel.hidden = YES;
  _placeholderLabel.adjustsFontForContentSizeCategory = YES;
}

// MARK: - Props

- (void)updateProps:(Props::Shared const &)props
           oldProps:(Props::Shared const &)oldProps {
  const auto &oldViewProps =
      *std::static_pointer_cast<EnrichedTextInputViewProps const>(_props);
  const auto &newViewProps =
      *std::static_pointer_cast<EnrichedTextInputViewProps const>(props);
  BOOL isFirstMount = NO;
  BOOL stylePropChanged = NO;

  // initial config
  if (config == nullptr) {
    isFirstMount = YES;
    config = [[EnrichedConfig alloc] init];
  }

  // any style prop changes:
  // firstly we create the new config for the changes

  EnrichedConfig *newConfig = [config copy];

  if (newViewProps.color != oldViewProps.color) {
    if (isColorMeaningful(newViewProps.color)) {
      UIColor *uiColor = RCTUIColorFromSharedColor(newViewProps.color);
      [newConfig setPrimaryColor:uiColor];
    } else {
      [newConfig setPrimaryColor:nullptr];
    }
    stylePropChanged = YES;
  }

  if (newViewProps.fontSize != oldViewProps.fontSize) {
    if (newViewProps.fontSize) {
      NSNumber *fontSize = @(newViewProps.fontSize);
      [newConfig setPrimaryFontSize:fontSize];
    } else {
      [newConfig setPrimaryFontSize:nullptr];
    }
    stylePropChanged = YES;
  }

  if (newViewProps.lineHeight != oldViewProps.lineHeight) {
    [newConfig setPrimaryLineHeight:newViewProps.lineHeight];
    stylePropChanged = YES;
  }

  if (newViewProps.fontWeight != oldViewProps.fontWeight) {
    if (!newViewProps.fontWeight.empty()) {
      [newConfig
          setPrimaryFontWeight:[NSString
                                   fromCppString:newViewProps.fontWeight]];
    } else {
      [newConfig setPrimaryFontWeight:nullptr];
    }
    stylePropChanged = YES;
  }

  if (newViewProps.fontFamily != oldViewProps.fontFamily) {
    if (!newViewProps.fontFamily.empty()) {
      [newConfig
          setPrimaryFontFamily:[NSString
                                   fromCppString:newViewProps.fontFamily]];
    } else {
      [newConfig setPrimaryFontFamily:nullptr];
    }
    stylePropChanged = YES;
  }

  // rich text style

  if (newViewProps.htmlStyle.h1.fontSize !=
      oldViewProps.htmlStyle.h1.fontSize) {
    [newConfig setH1FontSize:newViewProps.htmlStyle.h1.fontSize];
    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.h1.bold != oldViewProps.htmlStyle.h1.bold) {
    [newConfig setH1Bold:newViewProps.htmlStyle.h1.bold];

    // Update style blocks and conflicts for bold
    if (newViewProps.htmlStyle.h1.bold) {
      [StyleUtils addStyleBlock:H1 to:Bold forHost:self];
      [StyleUtils addStyleConflict:Bold to:H1 forHost:self];
    } else {
      [StyleUtils removeStyleBlock:H1 from:Bold forHost:self];
      [StyleUtils removeStyleConflict:Bold from:H1 forHost:self];
    }

    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.h2.fontSize !=
      oldViewProps.htmlStyle.h2.fontSize) {
    [newConfig setH2FontSize:newViewProps.htmlStyle.h2.fontSize];
    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.h2.bold != oldViewProps.htmlStyle.h2.bold) {
    [newConfig setH2Bold:newViewProps.htmlStyle.h2.bold];

    // Update style blocks and conflicts for bold
    if (newViewProps.htmlStyle.h2.bold) {
      [StyleUtils addStyleBlock:H2 to:Bold forHost:self];
      [StyleUtils addStyleConflict:Bold to:H2 forHost:self];
    } else {
      [StyleUtils removeStyleBlock:H2 from:Bold forHost:self];
      [StyleUtils removeStyleConflict:Bold from:H2 forHost:self];
    }

    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.h3.fontSize !=
      oldViewProps.htmlStyle.h3.fontSize) {
    [newConfig setH3FontSize:newViewProps.htmlStyle.h3.fontSize];
    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.h3.bold != oldViewProps.htmlStyle.h3.bold) {
    [newConfig setH3Bold:newViewProps.htmlStyle.h3.bold];

    // Update style blocks and conflicts for bold
    if (newViewProps.htmlStyle.h3.bold) {
      [StyleUtils addStyleBlock:H3 to:Bold forHost:self];
      [StyleUtils addStyleConflict:Bold to:H3 forHost:self];
    } else {
      [StyleUtils removeStyleBlock:H3 from:Bold forHost:self];
      [StyleUtils removeStyleConflict:Bold from:H3 forHost:self];
    }

    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.h4.fontSize !=
      oldViewProps.htmlStyle.h4.fontSize) {
    [newConfig setH4FontSize:newViewProps.htmlStyle.h4.fontSize];
    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.h4.bold != oldViewProps.htmlStyle.h4.bold) {
    [newConfig setH4Bold:newViewProps.htmlStyle.h4.bold];

    // Update style blocks and conflicts for bold
    if (newViewProps.htmlStyle.h4.bold) {
      [StyleUtils addStyleBlock:H4 to:Bold forHost:self];
      [StyleUtils addStyleConflict:Bold to:H4 forHost:self];
    } else {
      [StyleUtils removeStyleBlock:H4 from:Bold forHost:self];
      [StyleUtils removeStyleConflict:Bold from:H4 forHost:self];
    }

    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.h5.fontSize !=
      oldViewProps.htmlStyle.h5.fontSize) {
    [newConfig setH5FontSize:newViewProps.htmlStyle.h5.fontSize];
    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.h5.bold != oldViewProps.htmlStyle.h5.bold) {
    [newConfig setH5Bold:newViewProps.htmlStyle.h5.bold];

    // Update style blocks and conflicts for bold
    if (newViewProps.htmlStyle.h5.bold) {
      [StyleUtils addStyleBlock:H5 to:Bold forHost:self];
      [StyleUtils addStyleConflict:Bold to:H5 forHost:self];
    } else {
      [StyleUtils removeStyleBlock:H5 from:Bold forHost:self];
      [StyleUtils removeStyleConflict:Bold from:H5 forHost:self];
    }

    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.h6.fontSize !=
      oldViewProps.htmlStyle.h6.fontSize) {
    [newConfig setH6FontSize:newViewProps.htmlStyle.h6.fontSize];
    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.h6.bold != oldViewProps.htmlStyle.h6.bold) {
    [newConfig setH6Bold:newViewProps.htmlStyle.h6.bold];

    // Update style blocks and conflicts for bold
    if (newViewProps.htmlStyle.h6.bold) {
      [StyleUtils addStyleBlock:H6 to:Bold forHost:self];
      [StyleUtils addStyleConflict:Bold to:H6 forHost:self];
    } else {
      [StyleUtils removeStyleBlock:H6 from:Bold forHost:self];
      [StyleUtils removeStyleConflict:Bold from:H6 forHost:self];
    }

    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.blockquote.borderColor !=
      oldViewProps.htmlStyle.blockquote.borderColor) {
    if (isColorMeaningful(newViewProps.htmlStyle.blockquote.borderColor)) {
      [newConfig setBlockquoteBorderColor:RCTUIColorFromSharedColor(
                                              newViewProps.htmlStyle.blockquote
                                                  .borderColor)];
      stylePropChanged = YES;
    }
  }

  if (newViewProps.htmlStyle.blockquote.borderWidth !=
      oldViewProps.htmlStyle.blockquote.borderWidth) {
    [newConfig
        setBlockquoteBorderWidth:newViewProps.htmlStyle.blockquote.borderWidth];
    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.blockquote.gapWidth !=
      oldViewProps.htmlStyle.blockquote.gapWidth) {
    [newConfig
        setBlockquoteGapWidth:newViewProps.htmlStyle.blockquote.gapWidth];
    stylePropChanged = YES;
  }

  // since this prop defaults to undefined on JS side, we need to force set the
  // value on first mount
  if (newViewProps.htmlStyle.blockquote.color !=
          oldViewProps.htmlStyle.blockquote.color ||
      isFirstMount) {
    if (isColorMeaningful(newViewProps.htmlStyle.blockquote.color)) {
      [newConfig
          setBlockquoteColor:RCTUIColorFromSharedColor(
                                 newViewProps.htmlStyle.blockquote.color)];
    } else {
      [newConfig setBlockquoteColor:[newConfig primaryColor]];
    }
    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.code.color != oldViewProps.htmlStyle.code.color) {
    if (isColorMeaningful(newViewProps.htmlStyle.code.color)) {
      [newConfig setInlineCodeFgColor:RCTUIColorFromSharedColor(
                                          newViewProps.htmlStyle.code.color)];
      stylePropChanged = YES;
    }
  }

  if (newViewProps.htmlStyle.code.backgroundColor !=
      oldViewProps.htmlStyle.code.backgroundColor) {
    if (isColorMeaningful(newViewProps.htmlStyle.code.backgroundColor)) {
      [newConfig setInlineCodeBgColor:RCTUIColorFromSharedColor(
                                          newViewProps.htmlStyle.code
                                              .backgroundColor)];
      stylePropChanged = YES;
    }
  }

  if (newViewProps.htmlStyle.ol.gapWidth !=
      oldViewProps.htmlStyle.ol.gapWidth) {
    [newConfig setOrderedListGapWidth:newViewProps.htmlStyle.ol.gapWidth];
    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.ol.marginLeft !=
      oldViewProps.htmlStyle.ol.marginLeft) {
    [newConfig setOrderedListMarginLeft:newViewProps.htmlStyle.ol.marginLeft];
    stylePropChanged = YES;
  }

  // since this prop defaults to undefined on JS side, we need to force set the
  // value on first mount
  if (newViewProps.htmlStyle.ol.markerFontWeight !=
          oldViewProps.htmlStyle.ol.markerFontWeight ||
      isFirstMount) {
    if (!newViewProps.htmlStyle.ol.markerFontWeight.empty()) {
      [newConfig
          setOrderedListMarkerFontWeight:
              [NSString
                  fromCppString:newViewProps.htmlStyle.ol.markerFontWeight]];
    } else {
      [newConfig setOrderedListMarkerFontWeight:[newConfig primaryFontWeight]];
    }
    stylePropChanged = YES;
  }

  // since this prop defaults to undefined on JS side, we need to force set the
  // value on first mount
  if (newViewProps.htmlStyle.ol.markerColor !=
          oldViewProps.htmlStyle.ol.markerColor ||
      isFirstMount) {
    if (isColorMeaningful(newViewProps.htmlStyle.ol.markerColor)) {
      [newConfig
          setOrderedListMarkerColor:RCTUIColorFromSharedColor(
                                        newViewProps.htmlStyle.ol.markerColor)];
    } else {
      [newConfig setOrderedListMarkerColor:[newConfig primaryColor]];
    }
    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.ul.bulletColor !=
      oldViewProps.htmlStyle.ul.bulletColor) {
    if (isColorMeaningful(newViewProps.htmlStyle.ul.bulletColor)) {
      [newConfig setUnorderedListBulletColor:RCTUIColorFromSharedColor(
                                                 newViewProps.htmlStyle.ul
                                                     .bulletColor)];
      stylePropChanged = YES;
    }
  }

  if (newViewProps.htmlStyle.ul.bulletSize !=
      oldViewProps.htmlStyle.ul.bulletSize) {
    [newConfig setUnorderedListBulletSize:newViewProps.htmlStyle.ul.bulletSize];
    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.ul.gapWidth !=
      oldViewProps.htmlStyle.ul.gapWidth) {
    [newConfig setUnorderedListGapWidth:newViewProps.htmlStyle.ul.gapWidth];
    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.ul.marginLeft !=
      oldViewProps.htmlStyle.ul.marginLeft) {
    [newConfig setUnorderedListMarginLeft:newViewProps.htmlStyle.ul.marginLeft];
    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.a.color != oldViewProps.htmlStyle.a.color) {
    if (isColorMeaningful(newViewProps.htmlStyle.a.color)) {
      [newConfig setLinkColor:RCTUIColorFromSharedColor(
                                  newViewProps.htmlStyle.a.color)];
      stylePropChanged = YES;
    }
  }

  if (newViewProps.htmlStyle.codeblock.color !=
      oldViewProps.htmlStyle.codeblock.color) {
    if (isColorMeaningful(newViewProps.htmlStyle.codeblock.color)) {
      [newConfig
          setCodeBlockFgColor:RCTUIColorFromSharedColor(
                                  newViewProps.htmlStyle.codeblock.color)];
      stylePropChanged = YES;
    }
  }

  if (newViewProps.htmlStyle.codeblock.backgroundColor !=
      oldViewProps.htmlStyle.codeblock.backgroundColor) {
    if (isColorMeaningful(newViewProps.htmlStyle.codeblock.backgroundColor)) {
      [newConfig setCodeBlockBgColor:RCTUIColorFromSharedColor(
                                         newViewProps.htmlStyle.codeblock
                                             .backgroundColor)];
      stylePropChanged = YES;
    }
  }

  if (newViewProps.htmlStyle.codeblock.borderRadius !=
      oldViewProps.htmlStyle.codeblock.borderRadius) {
    [newConfig
        setCodeBlockBorderRadius:newViewProps.htmlStyle.codeblock.borderRadius];
    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.ulCheckbox.boxSize !=
      oldViewProps.htmlStyle.ulCheckbox.boxSize) {
    [newConfig
        setCheckboxListBoxSize:newViewProps.htmlStyle.ulCheckbox.boxSize];
    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.ulCheckbox.gapWidth !=
      oldViewProps.htmlStyle.ulCheckbox.gapWidth) {
    [newConfig
        setCheckboxListGapWidth:newViewProps.htmlStyle.ulCheckbox.gapWidth];
    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.ulCheckbox.marginLeft !=
      oldViewProps.htmlStyle.ulCheckbox.marginLeft) {
    [newConfig
        setCheckboxListMarginLeft:newViewProps.htmlStyle.ulCheckbox.marginLeft];
    stylePropChanged = YES;
  }

  if (newViewProps.htmlStyle.ulCheckbox.boxColor !=
      oldViewProps.htmlStyle.ulCheckbox.boxColor) {
    if (isColorMeaningful(newViewProps.htmlStyle.ulCheckbox.boxColor)) {
      [newConfig setCheckboxListBoxColor:RCTUIColorFromSharedColor(
                                             newViewProps.htmlStyle.ulCheckbox
                                                 .boxColor)];
      stylePropChanged = YES;
    }
  }

  if (newViewProps.htmlStyle.a.textDecorationLine !=
      oldViewProps.htmlStyle.a.textDecorationLine) {
    NSString *objcString =
        [NSString fromCppString:newViewProps.htmlStyle.a.textDecorationLine];
    if ([objcString isEqualToString:DecorationUnderline]) {
      [newConfig setLinkDecorationLine:DecorationUnderline];
    } else {
      // both DecorationNone and a different, wrong value gets a DecorationNone
      // here
      [newConfig setLinkDecorationLine:DecorationNone];
    }
    stylePropChanged = YES;
  }

  if (newViewProps.scrollEnabled != oldViewProps.scrollEnabled ||
      textView.scrollEnabled != newViewProps.scrollEnabled) {
    [textView setScrollEnabled:newViewProps.scrollEnabled];
  }

  if (newViewProps.listSwipeNesting != _listSwipeRight.enabled) {
    _listSwipeRight.enabled = newViewProps.listSwipeNesting;
    _listSwipeLeft.enabled = newViewProps.listSwipeNesting;
    _marginSwipeRight.enabled = newViewProps.listSwipeNesting;
    _marginSwipeLeft.enabled = newViewProps.listSwipeNesting;
  }

  // Vendored (patch 0023): room under the text for the floating format bar.
  // contentInset, not padding: UITextView keeps the caret above an inset when
  // it scrolls to it, and the text still scrolls on underneath.
  if (newViewProps.scrollInsetBottom != textView.contentInset.bottom) {
    UIEdgeInsets inset = textView.contentInset;
    inset.bottom = newViewProps.scrollInsetBottom;
    textView.contentInset = inset;
    UIEdgeInsets bars = textView.verticalScrollIndicatorInsets;
    bars.bottom = newViewProps.scrollInsetBottom;
    textView.verticalScrollIndicatorInsets = bars;
  }

  // Vendored (patch 0028): space drawn under headings and lists.
  if (newViewProps.blockSpacing != _blockSpacing) {
    _blockSpacing = newViewProps.blockSpacing;
    [self tryUpdatingHeight];
    [self scheduleRelayoutIfNeeded];
  }

  // Vendored (patch 0010): an empty `inputView` stands in for the keyboard, so
  // the text view stays first responder and keeps its selection.
  if (newViewProps.softKeyboardHidden != (textView.inputView != nil)) {
    textView.inputView = newViewProps.softKeyboardHidden
                             ? [[UIView alloc] initWithFrame:CGRectZero]
                             : nil;
    if (textView.isFirstResponder) {
      [textView reloadInputViews];
    }
  }

  if (newViewProps.allowFontScaling != oldViewProps.allowFontScaling) {
    [newConfig setAllowFontScaling:newViewProps.allowFontScaling];
    stylePropChanged = YES;
  }

  folly::dynamic oldMentionStyle = oldViewProps.htmlStyle.mention;
  folly::dynamic newMentionStyle = newViewProps.htmlStyle.mention;
  if (oldMentionStyle != newMentionStyle) {
    bool newSingleProps = NO;

    for (const auto &obj : newMentionStyle.items()) {
      if (obj.second.isNumber() || obj.second.isString()) {
        // we are in just a single MentionStyleProps object
        newSingleProps = YES;
        break;
      } else if (obj.second.isObject()) {
        // we are in map of indicators to MentionStyleProps
        newSingleProps = NO;
        break;
      }
    }

    if (newSingleProps) {
      [newConfig setMentionStyleProps:
                     [MentionStyleProps
                         getSinglePropsFromFollyDynamic:newMentionStyle]];
    } else {
      [newConfig setMentionStyleProps:
                     [MentionStyleProps
                         getComplexPropsFromFollyDynamic:newMentionStyle]];
    }

    stylePropChanged = YES;
  }

  if (stylePropChanged) {
    // all the text needs to be rebuilt
    // we get the current html using old config, then switch to new config and
    // replace text using the html this way, the newest config attributes are
    // being used!

    // the html needs to be generated using the old config
    NSString *currentHtml = [HtmlParser
        parseToHtmlFromRange:NSMakeRange(0, textView.textStorage.string.length)
                        host:self];
    // we want to preserve the selection between props changes
    NSRange prevSelectedRange = textView.selectedRange;

    // now set the new config
    config = newConfig;

    // fill the typing attributes with style props
    defaultTypingAttributes[NSForegroundColorAttributeName] =
        [config primaryColor];
    defaultTypingAttributes[NSFontAttributeName] = [config primaryFont];
    defaultTypingAttributes[NSUnderlineColorAttributeName] =
        [config primaryColor];
    defaultTypingAttributes[NSStrikethroughColorAttributeName] =
        [config primaryColor];
    NSMutableParagraphStyle *defaultPStyle =
        [[NSMutableParagraphStyle alloc] init];
    defaultPStyle.minimumLineHeight = [config scaledPrimaryLineHeight];
    defaultTypingAttributes[NSParagraphStyleAttributeName] = defaultPStyle;

    // no emitting during styles reload
    blockEmitting = YES;

    // make sure everything is sound in the html
    NSString *initiallyProcessedHtml =
        [parser initiallyProcessHtml:currentHtml];
    if (initiallyProcessedHtml != nullptr) {
      [parser replaceWholeFromHtml:initiallyProcessedHtml];
    }

    blockEmitting = NO;

    textView.typingAttributes = defaultTypingAttributes;
    textView.selectedRange = prevSelectedRange;

    // make sure the newest lineHeight is applied
    [self refreshLineHeight];
    // update the placeholder as well
    [self refreshPlaceholderLabelStyles];
  }

  // editable
  if (newViewProps.editable != textView.editable) {
    textView.editable = newViewProps.editable;
  }

  // useHtmlNormalizer
  if (newViewProps.useHtmlNormalizer != oldViewProps.useHtmlNormalizer) {
    useHtmlNormalizer = newViewProps.useHtmlNormalizer;
  }

  // textShortcuts
  bool textShortcutsChanged =
      newViewProps.textShortcuts.size() != oldViewProps.textShortcuts.size();
  if (!textShortcutsChanged) {
    for (size_t i = 0; i < newViewProps.textShortcuts.size(); i++) {
      const auto &newItem = newViewProps.textShortcuts[i];
      const auto &oldItem = oldViewProps.textShortcuts[i];
      if (newItem.trigger != oldItem.trigger ||
          newItem.style != oldItem.style) {
        textShortcutsChanged = true;
        break;
      }
    }
  }

  if (textShortcutsChanged) {
    NSMutableArray *shortcuts = [NSMutableArray new];
    for (const auto &item : newViewProps.textShortcuts) {
      [shortcuts addObject:@{
        @"trigger" : [NSString fromCppString:item.trigger],
        @"style" : [NSString fromCppString:item.style],
      }];
    }
    textShortcuts = shortcuts;
  }

  // linkRegex
  LinkRegexConfig *oldRegexConfig =
      [[LinkRegexConfig alloc] initWithLinkRegexProp:oldViewProps.linkRegex];
  LinkRegexConfig *newRegexConfig =
      [[LinkRegexConfig alloc] initWithLinkRegexProp:newViewProps.linkRegex];
  if (![newRegexConfig isEqualToConfig:oldRegexConfig]) {
    [config setLinkRegexConfig:newRegexConfig];
  }

  // default value - must be set before placeholder to make sure it correctly
  // shows on first mount
  if (newViewProps.defaultValue != oldViewProps.defaultValue) {
    NSString *newDefaultValue =
        [NSString fromCppString:newViewProps.defaultValue];

    NSString *initiallyProcessedHtml =
        [parser initiallyProcessHtml:newDefaultValue];
    if (initiallyProcessedHtml == nullptr) {
      // just plain text
      textView.text = newDefaultValue;
    } else {
      // we've got some seemingly proper html
      [parser replaceWholeFromHtml:initiallyProcessedHtml];
    }
    textView.selectedRange = NSRange(textView.textStorage.string.length, 0);
  }

  // placeholderTextColor
  if (newViewProps.placeholderTextColor != oldViewProps.placeholderTextColor) {
    // some real color
    if (isColorMeaningful(newViewProps.placeholderTextColor)) {
      _placeholderColor =
          RCTUIColorFromSharedColor(newViewProps.placeholderTextColor);
    } else {
      _placeholderColor = nullptr;
    }
    [self refreshPlaceholderLabelStyles];
  }

  // placeholder
  if (newViewProps.placeholder != oldViewProps.placeholder) {
    _placeholderLabel.text = [NSString fromCppString:newViewProps.placeholder];
    [self refreshPlaceholderLabelStyles];
    // additionally show placeholder on first mount if it should be there
    if (isFirstMount && textView.text.length == 0) {
      [self setPlaceholderLabelShown:YES];
    }
  }

  // mention indicators
  auto mismatchPair = std::mismatch(newViewProps.mentionIndicators.begin(),
                                    newViewProps.mentionIndicators.end(),
                                    oldViewProps.mentionIndicators.begin(),
                                    oldViewProps.mentionIndicators.end());
  if (mismatchPair.first != newViewProps.mentionIndicators.end() ||
      mismatchPair.second != oldViewProps.mentionIndicators.end()) {
    NSMutableSet<NSNumber *> *newIndicators = [[NSMutableSet alloc] init];
    for (const std::string &item : newViewProps.mentionIndicators) {
      if (item.length() == 1) {
        [newIndicators addObject:@(item[0])];
      }
    }
    [config setMentionIndicators:newIndicators];
  }

  // selection color sets both selection and cursor on iOS (just as in RN)
  if (newViewProps.selectionColor != oldViewProps.selectionColor) {
    if (isColorMeaningful(newViewProps.selectionColor)) {
      textView.tintColor =
          RCTUIColorFromSharedColor(newViewProps.selectionColor);
    } else {
      textView.tintColor = nullptr;
    }
  }

  if (newViewProps.returnKeyType != oldViewProps.returnKeyType) {
    NSString *str = [NSString fromCppString:newViewProps.returnKeyType];

    textView.returnKeyType =
        [KeyboardUtils getUIReturnKeyTypeFromReturnKeyType:str];
  }

  if (newViewProps.submitBehavior != oldViewProps.submitBehavior) {
    _submitBehavior = [NSString fromCppString:newViewProps.submitBehavior];
  }

  // autoCapitalize
  if (newViewProps.autoCapitalize != oldViewProps.autoCapitalize) {
    NSString *str = [NSString fromCppString:newViewProps.autoCapitalize];
    if ([str isEqualToString:@"none"]) {
      textView.autocapitalizationType = UITextAutocapitalizationTypeNone;
    } else if ([str isEqualToString:@"sentences"]) {
      textView.autocapitalizationType = UITextAutocapitalizationTypeSentences;
    } else if ([str isEqualToString:@"words"]) {
      textView.autocapitalizationType = UITextAutocapitalizationTypeWords;
    } else if ([str isEqualToString:@"characters"]) {
      textView.autocapitalizationType =
          UITextAutocapitalizationTypeAllCharacters;
    }

    // textView needs to be refocused on autocapitalization type change and we
    // don't want to emit these events
    if ([textView isFirstResponder]) {
      _emitFocusBlur = NO;
      [textView reactBlur];
      [textView reactFocus];
      _emitFocusBlur = YES;
    }
  }

  // autoCorrect
  if (newViewProps.autoCorrect != oldViewProps.autoCorrect) {
    textView.autocorrectionType = newViewProps.autoCorrect
                                      ? UITextAutocorrectionTypeYes
                                      : UITextAutocorrectionTypeNo;
  }

  // spellCheck
  if (newViewProps.spellCheck != oldViewProps.spellCheck) {
    textView.spellCheckingType = newViewProps.spellCheck
                                     ? UITextSpellCheckingTypeYes
                                     : UITextSpellCheckingTypeNo;
  }

  // isOnChangeHtmlSet
  _emitHtml = newViewProps.isOnChangeHtmlSet;

  // isOnChangeTextSet
  _emitTextChange = newViewProps.isOnChangeTextSet;

  // isOnScrollSet
  _emitScroll = newViewProps.isOnScrollSet;

  // contextMenuItems
  bool contextMenuChanged = newViewProps.contextMenuItems.size() !=
                            oldViewProps.contextMenuItems.size();
  if (!contextMenuChanged) {
    for (size_t i = 0; i < newViewProps.contextMenuItems.size(); i++) {
      if (newViewProps.contextMenuItems[i].text !=
          oldViewProps.contextMenuItems[i].text) {
        contextMenuChanged = true;
        break;
      }
    }
  }
  if (contextMenuChanged) {
    NSMutableArray<NSString *> *items = [NSMutableArray new];
    for (const auto &item : newViewProps.contextMenuItems) {
      [items addObject:[NSString fromCppString:item.text]];
    }
    _contextMenuItems = [items copy];
  }

  [super updateProps:props oldProps:oldProps];
  // run the changes callback
  [self anyTextMayHaveBeenModified];

  // autofocus - needs to be done at the very end
  if (isFirstMount && newViewProps.autoFocus) {
    [textView reactFocus];
  }
}

- (void)setPlaceholderLabelShown:(BOOL)shown {
  if (shown) {
    [self refreshPlaceholderLabelStyles];
    _placeholderLabel.hidden = NO;
  } else {
    _placeholderLabel.hidden = YES;
  }
}

- (void)refreshPlaceholderLabelStyles {
  NSMutableDictionary *newAttrs = [defaultTypingAttributes mutableCopy];
  if (_placeholderColor != nullptr) {
    newAttrs[NSForegroundColorAttributeName] = _placeholderColor;
  }

  // Get the current active alignment in input
  NSParagraphStyle *currentTypingPara =
      textView.typingAttributes[NSParagraphStyleAttributeName];
  NSTextAlignment activeAlignment =
      currentTypingPara ? currentTypingPara.alignment : NSTextAlignmentNatural;
  NSMutableParagraphStyle *placeholderPStyle =
      [newAttrs[NSParagraphStyleAttributeName] mutableCopy];
  if (!placeholderPStyle) {
    placeholderPStyle = [[NSMutableParagraphStyle alloc] init];
  }
  placeholderPStyle.alignment = activeAlignment;
  newAttrs[NSParagraphStyleAttributeName] = placeholderPStyle;

  NSAttributedString *newAttrStr =
      [[NSAttributedString alloc] initWithString:_placeholderLabel.text
                                      attributes:newAttrs];
  _placeholderLabel.attributedText = newAttrStr;
}

- (void)refreshLineHeight {
  [textView.textStorage
      enumerateAttribute:NSParagraphStyleAttributeName
                 inRange:NSMakeRange(0, textView.textStorage.string.length)
                 options:0
              usingBlock:^(id _Nullable value, NSRange range,
                           BOOL *_Nonnull stop) {
                NSMutableParagraphStyle *pStyle =
                    [(NSParagraphStyle *)value mutableCopy];
                if (pStyle == nil)
                  return;
                if ([CodePanel contains:textView.textStorage at:range.location]) return;
                pStyle.minimumLineHeight = [config scaledPrimaryLineHeight];
                [textView.textStorage addAttribute:NSParagraphStyleAttributeName
                                             value:pStyle
                                             range:range];
              }];
}

// MARK: - Measuring and states

// Returns an immutable copy of the content prepared for measuring, see
// +measureSnapshot:maxWidth:.
- (NSAttributedString *)measurementSnapshot {
  // copy the the whole attributed string
  NSMutableAttributedString *currentStr = [[NSMutableAttributedString alloc]
      initWithAttributedString:textView.textStorage];

  // edge case: empty input should still be of a height of a single line, so we
  // add a mock "I" character
  if ([currentStr length] == 0) {
    [currentStr
        appendAttributedString:[[NSAttributedString alloc]
                                   initWithString:@"I"
                                       attributes:textView.typingAttributes]];
  }

  // edge case: input with only a zero width space should still be of a height
  // of a single line, so we add a mock "I" character
  if ([currentStr length] == 1 &&
      [[currentStr.string substringWithRange:NSMakeRange(0, 1)]
          isEqualToString:@"\u200B"]) {
    [currentStr
        appendAttributedString:[[NSAttributedString alloc]
                                   initWithString:@"I"
                                       attributes:textView.typingAttributes]];
  }

  // edge case: trailing newlines aren't counted towards height calculations, so
  // we add a mock "I" character
  if (currentStr.length > 0) {
    unichar lastChar =
        [currentStr.string characterAtIndex:currentStr.length - 1];
    if ([[NSCharacterSet newlineCharacterSet] characterIsMember:lastChar]) {
      [currentStr
          appendAttributedString:[[NSAttributedString alloc]
                                     initWithString:@"I"
                                         attributes:defaultTypingAttributes]];
    }
  }

  return [self withBlockSpacing:currentStr];
}

+ (CGSize)measureSnapshot:(NSAttributedString *)snapshot
                 maxWidth:(CGFloat)maxWidth {
  if (maxWidth > 0 && [CodePanel presentIn:snapshot])
    return CGSizeMake(maxWidth, [CodePanel heightOf:snapshot width:maxWidth]);
  CGRect boundingBox =
      [snapshot boundingRectWithSize:CGSizeMake(maxWidth, CGFLOAT_MAX)
                             options:NSStringDrawingUsesLineFragmentOrigin |
                                     NSStringDrawingUsesFontLeading
                             context:nullptr];

  return CGSizeMake(maxWidth, ceil(boundingBox.size.height));
}

- (CGSize)measureSize:(CGFloat)maxWidth {
  return [EnrichedTextInputView measureSnapshot:[self measurementSnapshot]
                                       maxWidth:maxWidth];
}

// make sure the newest state is kept in _state property
- (void)updateState:(State::Shared const &)state
           oldState:(State::Shared const &)oldState {
  _state = std::static_pointer_cast<
      const EnrichedTextInputViewShadowNode::ConcreteState>(state);

  // first render with all the needed stuff already defined (state and
  // componentView) so we need to run a single height calculation for any
  // initial values
  if (oldState == nullptr) {
    [self tryUpdatingHeight];
  }
}

- (void)tryUpdatingHeight {
  if (_state == nullptr) {
    return;
  }
  _componentViewHeightUpdateCounter++;
  // Hand the shadow node an immutable snapshot of the content, so that
  // measureContent never has to touch this view or the main thread.
  _state->updateState(EnrichedTextInputViewState(
      _componentViewHeightUpdateCounter,
      wrapManagedObject([self measurementSnapshot])));
}

// MARK: - Active styles

- (void)tryUpdatingActiveStyles {
  // style updates are emitted only if something differs from the previously
  // active styles
  BOOL updateNeeded = NO;

  // active styles are kept in a separate set until we're sure they can be
  // emitted
  NSMutableSet *newActiveStyles = [_activeStyles mutableCopy];

  // currently blocked styles are subject to change (e.g. bold being blocked by
  // headings might change in reaction to prop change) so they also are kept
  // separately
  NSMutableSet *newBlockedStyles = [_blockedStyles mutableCopy];

  NSMutableDictionary<NSNumber *, NSNumber *> *newListDepths =
      [_recentlyEmittedListDepths mutableCopy];

  // data for onLinkDetected event
  LinkData *detectedLinkData;
  NSRange detectedLinkRange = NSMakeRange(0, 0);
  BOOL shouldClearLink = NO;

  // data for onMentionDetected event
  MentionParams *detectedMentionParams = nullptr;
  NSRange detectedMentionRange = NSMakeRange(0, 0);
  BOOL shouldClearMention = NO;

  for (NSNumber *type in stylesDict) {
    StyleBase *style = stylesDict[type];

    BOOL wasActive = [newActiveStyles containsObject:type];
    BOOL isActive = [style detect:textView.selectedRange];

    BOOL wasBlocked = [newBlockedStyles containsObject:type];
    BOOL isBlocked = [self isStyle:(StyleType)[type integerValue]
                       activeInMap:blockingStyles];

    if (wasActive != isActive) {
      updateNeeded = YES;
      if (isActive) {
        [newActiveStyles addObject:type];
      } else {
        [newActiveStyles removeObject:type];
      }
    }

    // blocked state change for a style also needs an update
    if (wasBlocked != isBlocked) {
      updateNeeded = YES;
      if (isBlocked) {
        [newBlockedStyles addObject:type];
      } else {
        [newBlockedStyles removeObject:type];
      }
    }

    if ([style isList]) {
      NSInteger currentDepth =
          [self listDepthAtSelectionForType:(StyleType)[type integerValue]];
      NSNumber *previousDepth = newListDepths[type];
      if (previousDepth == nil || previousDepth.integerValue != currentDepth) {
        updateNeeded = YES;
        newListDepths[type] = @(currentDepth);
      }
    }

    // onLinkDetected event
    if ([type intValue] == [LinkStyle getType]) {
      if (isActive) {
        // get the link data
        LinkData *candidateLinkData;
        NSRange candidateLinkRange = NSMakeRange(0, 0);
        LinkStyle *linkStyleClass =
            (LinkStyle *)stylesDict[@([LinkStyle getType])];
        if (linkStyleClass != nullptr) {
          candidateLinkData =
              [linkStyleClass getLinkDataAt:textView.selectedRange.location];
          candidateLinkRange = [linkStyleClass
              getFullLinkRangeAt:textView.selectedRange.location];
        }

        // Stored link text is only refreshed for automatic links (which are
        // single words). Manual links keep the text they were created with: it
        // must stay identical along the whole link so that
        // longestEffectiveRange finds its full extent, while edits are handled
        // per word. So always read the current text from the detected range.
        if (candidateLinkData != nullptr && candidateLinkRange.length > 0 &&
            NSMaxRange(candidateLinkRange) <= textView.textStorage.length) {
          candidateLinkData = [candidateLinkData copy];
          candidateLinkData.text = [textView.textStorage.string
              substringWithRange:candidateLinkRange];
        }

        if (wasActive == NO) {
          // we changed selection from non-link to a link
          detectedLinkData = candidateLinkData;
          detectedLinkRange = candidateLinkRange;
        } else if (![_recentlyActiveLinkData
                       isEqualToLinkData:candidateLinkData] ||
                   !NSEqualRanges(_recentlyActiveLinkRange,
                                  candidateLinkRange)) {
          // we changed selection from one link to the other or modified
          // current link's text
          detectedLinkData = candidateLinkData;
          detectedLinkRange = candidateLinkRange;
        }
      } else if (wasActive) {
        shouldClearLink = YES;
      }
    }

    // onMentionDetected event
    if ([type intValue] == [MentionStyle getType]) {
      if (isActive) {
        // get mention data
        MentionParams *candidateMentionParams;
        NSRange candidateMentionRange = NSMakeRange(0, 0);
        MentionStyle *mentionStyleClass =
            (MentionStyle *)stylesDict[@([MentionStyle getType])];
        if (mentionStyleClass != nullptr) {
          candidateMentionParams = [mentionStyleClass
              getMentionParamsAt:textView.selectedRange.location];
          candidateMentionRange = [mentionStyleClass
              getFullMentionRangeAt:textView.selectedRange.location];
        }

        if (wasActive == NO) {
          // selection was changed from a non-mention to a mention
          detectedMentionParams = candidateMentionParams;
          detectedMentionRange = candidateMentionRange;
        } else if (![_recentlyActiveMentionParams.text
                       isEqualToString:candidateMentionParams.text] ||
                   ![_recentlyActiveMentionParams.attributes
                       isEqualToString:candidateMentionParams.attributes] ||
                   !NSEqualRanges(_recentlyActiveMentionRange,
                                  candidateMentionRange)) {
          // selection changed from one mention to another
          detectedMentionParams = candidateMentionParams;
          detectedMentionRange = candidateMentionRange;
        }
      } else if (wasActive) {
        shouldClearMention = YES;
      }
    }
  }

  // detect alignment change
  AlignmentStyle *alignmentStyle = stylesDict[@([AlignmentStyle getType])];
  NSString *currentAlignment = [alignmentStyle getStyleState];
  if (![currentAlignment isEqualToString:_recentlyEmittedAlignment]) {
    updateNeeded = YES;
  }

  // detect custom style change
  CustomStyle *customStyle = stylesDict[@([CustomStyle getType])];
  CustomStyleData *currentCustomStyle =
      [customStyle getCustomStyleDataInRange:textView.selectedRange];
  if (currentCustomStyle != _recentlyEmittedCustomStyle &&
      ![currentCustomStyle isEqual:_recentlyEmittedCustomStyle]) {
    updateNeeded = YES;
  }

  if (updateNeeded) {
    auto emitter = [self getEventEmitter];
    if (emitter != nullptr) {
      // update activeStyles and blockedStyles only if emitter is available
      _activeStyles = newActiveStyles;
      _blockedStyles = newBlockedStyles;
      _recentlyEmittedAlignment = currentAlignment;
      _recentlyEmittedCustomStyle = currentCustomStyle;
      _recentlyEmittedListDepths = newListDepths;

      emitter->onChangeState(
          {.bold = GET_STYLE_STATE([BoldStyle getType]),
           .italic = GET_STYLE_STATE([ItalicStyle getType]),
           .underline = GET_STYLE_STATE([UnderlineStyle getType]),
           .strikeThrough = GET_STYLE_STATE([StrikethroughStyle getType]),
           .inlineCode = GET_STYLE_STATE([InlineCodeStyle getType]),
           .link = GET_STYLE_STATE([LinkStyle getType]),
           .mention = GET_STYLE_STATE([MentionStyle getType]),
           .h1 = GET_STYLE_STATE([H1Style getType]),
           .h2 = GET_STYLE_STATE([H2Style getType]),
           .h3 = GET_STYLE_STATE([H3Style getType]),
           .h4 = GET_STYLE_STATE([H4Style getType]),
           .h5 = GET_STYLE_STATE([H5Style getType]),
           .h6 = GET_STYLE_STATE([H6Style getType]),
           .unorderedList = GET_LIST_STYLE_STATE([UnorderedListStyle getType]),
           .dashedList = GET_LIST_STYLE_STATE([DashedListStyle getType]),
           .orderedList = GET_LIST_STYLE_STATE([OrderedListStyle getType]),
           .blockQuote = GET_STYLE_STATE([BlockQuoteStyle getType]),
           .codeBlock = GET_STYLE_STATE([CodeBlockStyle getType]),
           .image = GET_STYLE_STATE([ImageStyle getType]),
           .checkboxList = GET_LIST_STYLE_STATE([CheckboxListStyle getType]),
           .alignment = [currentAlignment UTF8String],
           .customStyle = {
               .foregroundColor =
                   [[currentCustomStyle.foregroundColor hexString] UTF8String]
                       ?: "",
               .backgroundColor =
                   [[currentCustomStyle.backgroundColor hexString] UTF8String]
                       ?: "",
               .fontSize = currentCustomStyle.fontSize
                               ? [currentCustomStyle.fontSize doubleValue]
                               : 0.0,
               .fontFamily =
                   [currentCustomStyle.fontFamily UTF8String] ?: ""}});
    }
  }

  if (detectedLinkData != nullptr) {
    // emit onLinkeDetected event
    [self emitOnLinkDetectedEvent:detectedLinkData range:detectedLinkRange];
  } else if (shouldClearLink) {
    LinkData *emptyLinkData = [[LinkData alloc] init];
    emptyLinkData.text = @"";
    emptyLinkData.url = @"";
    [self emitOnLinkDetectedEvent:emptyLinkData range:NSMakeRange(0, 0)];
  }

  if (detectedMentionParams != nullptr) {
    // emit onMentionDetected event
    [self emitOnMentionDetectedEvent:detectedMentionParams.text
                           indicator:detectedMentionParams.indicator
                          attributes:detectedMentionParams.attributes];

    _recentlyActiveMentionParams = detectedMentionParams;
    _recentlyActiveMentionRange = detectedMentionRange;
  } else if (shouldClearMention) {
    [self emitOnMentionDetectedEvent:@"" indicator:@"" attributes:@"{}"];
    _recentlyActiveMentionParams = nullptr;
    _recentlyActiveMentionRange = NSMakeRange(0, 0);
  }
  // emit onChangeHtml event if needed
  [self tryEmittingOnChangeHtmlEvent];
}

- (bool)isStyleActive:(StyleType)type {
  return [_activeStyles containsObject:@(type)];
}

- (bool)isStyle:(StyleType)type activeInMap:(NSDictionary *)styleMap {
  NSArray *relatedStyles = styleMap[@(type)];

  if (!relatedStyles) {
    return false;
  }

  for (NSNumber *style in relatedStyles) {
    if ([_activeStyles containsObject:style]) {
      return true;
    }
  }

  return false;
}

// returns the list nesting depth at the current selection,
// where 0 means no present nesting
- (NSInteger)listDepthAtSelectionForType:(StyleType)type {
  if (![self.stylesDict[@(type)] isList] ||
      ![self.stylesDict[@(type)] detect:textView.selectedRange]) {
    return 0;
  }

  NSRange selection = textView.selectedRange;
  NSParagraphStyle *pStyle;
  if (selection.length == 0 && textView.isEditable) {
    pStyle = textView.typingAttributes[NSParagraphStyleAttributeName];
  } else if (textView.textStorage.length > 0) {
    NSUInteger index = MIN(selection.location, textView.textStorage.length - 1);
    pStyle = [textView.textStorage attribute:NSParagraphStyleAttributeName
                                     atIndex:index
                              effectiveRange:NULL];
  }

  return MAX(0, [TextListsUtils listDepthInArray:pStyle.textLists] - 1);
}

- (bool)textInputShouldReturn {
  return [_submitBehavior isEqualToString:@"blurAndSubmit"];
}

- (bool)textInputShouldSubmitOnReturn {
  return [_submitBehavior isEqualToString:@"blurAndSubmit"] ||
         [_submitBehavior isEqualToString:@"submit"];
}

// MARK: - Native commands and events

- (void)handleCommand:(const NSString *)commandName args:(const NSArray *)args {
  if ([commandName isEqualToString:@"notesLink"]) {
    [self notesLink:args[0]];
  } else if ([commandName isEqualToString:@"focus"]) {
    [self focus];
  } else if ([commandName isEqualToString:@"blur"]) {
    [self blur];
  } else if ([commandName isEqualToString:@"setValue"]) {
    NSString *value = (NSString *)args[0];
    [self setValue:value];
  } else if ([commandName isEqualToString:@"setValueIfText"]) {
    NSString *value = (NSString *)args[0];
    NSString *expected = (NSString *)args[1];
    NSInteger requestId = [((NSNumber *)args[2]) integerValue];
    [self setValueIfText:value expected:expected requestId:requestId];
  } else if ([commandName isEqualToString:@"toggleBold"]) {
    [self toggleRegularStyle:[BoldStyle getType]];
  } else if ([commandName isEqualToString:@"toggleItalic"]) {
    [self toggleRegularStyle:[ItalicStyle getType]];
  } else if ([commandName isEqualToString:@"toggleUnderline"]) {
    [self toggleRegularStyle:[UnderlineStyle getType]];
  } else if ([commandName isEqualToString:@"toggleStrikeThrough"]) {
    [self toggleRegularStyle:[StrikethroughStyle getType]];
  } else if ([commandName isEqualToString:@"toggleInlineCode"]) {
    [self toggleRegularStyle:[InlineCodeStyle getType]];
  } else if ([commandName isEqualToString:@"addLink"]) {
    NSInteger start = [((NSNumber *)args[0]) integerValue];
    NSInteger end = [((NSNumber *)args[1]) integerValue];
    NSString *text = (NSString *)args[2];
    NSString *url = (NSString *)args[3];
    [self addLinkAt:start end:end text:text url:url];
  } else if ([commandName isEqualToString:@"removeLink"]) {
    NSInteger start = [((NSNumber *)args[0]) integerValue];
    NSInteger end = [((NSNumber *)args[1]) integerValue];
    [self removeLinkAt:start end:end];
  } else if ([commandName isEqualToString:@"addMention"]) {
    NSString *indicator = (NSString *)args[0];
    NSString *text = (NSString *)args[1];
    NSString *attributes = (NSString *)args[2];
    [self addMention:indicator text:text attributes:attributes];
  } else if ([commandName isEqualToString:@"startMention"]) {
    NSString *indicator = (NSString *)args[0];
    [self startMentionWithIndicator:indicator];
  } else if ([commandName isEqualToString:@"toggleH1"]) {
    [self toggleRegularStyle:[H1Style getType]];
  } else if ([commandName isEqualToString:@"toggleH2"]) {
    [self toggleRegularStyle:[H2Style getType]];
  } else if ([commandName isEqualToString:@"toggleH3"]) {
    [self toggleRegularStyle:[H3Style getType]];
  } else if ([commandName isEqualToString:@"toggleH4"]) {
    [self toggleRegularStyle:[H4Style getType]];
  } else if ([commandName isEqualToString:@"toggleH5"]) {
    [self toggleRegularStyle:[H5Style getType]];
  } else if ([commandName isEqualToString:@"toggleH6"]) {
    [self toggleRegularStyle:[H6Style getType]];
  } else if ([commandName isEqualToString:@"toggleUnorderedList"]) {
    [self toggleRegularStyle:[UnorderedListStyle getType]];
  } else if ([commandName isEqualToString:@"toggleDashedList"]) {
    [self toggleRegularStyle:[DashedListStyle getType]];
  } else if ([commandName isEqualToString:@"toggleOrderedList"]) {
    [self toggleRegularStyle:[OrderedListStyle getType]];
  } else if ([commandName isEqualToString:@"toggleCheckboxList"]) {
    BOOL checked = [args[0] boolValue];
    [self toggleCheckboxList:checked];
  } else if ([commandName isEqualToString:@"indentList"]) {
    [self indentList];
  } else if ([commandName isEqualToString:@"outdentList"]) {
    [self outdentList];
  } else if ([commandName isEqualToString:@"toggleChecked"]) {
    [self toggleChecked];
  } else if ([commandName isEqualToString:@"nestListAt"]) {
    CGFloat x = [(NSNumber *)args[0] floatValue];
    CGFloat y = [(NSNumber *)args[1] floatValue];
    BOOL increasing = [args[2] boolValue];
    [self nestListAtPoint:CGPointMake(x, y) increasing:increasing];
  } else if ([commandName isEqualToString:@"toggleBlockQuote"]) {
    [self toggleRegularStyle:[BlockQuoteStyle getType]];
  } else if ([commandName isEqualToString:@"toggleCodeBlock"]) {
    [self toggleRegularStyle:[CodeBlockStyle getType]];
  } else if ([commandName isEqualToString:@"addImage"]) {
    NSString *uri = (NSString *)args[0];
    CGFloat imgWidth = [(NSNumber *)args[1] floatValue];
    CGFloat imgHeight = [(NSNumber *)args[2] floatValue];

    [self addImage:uri width:imgWidth height:imgHeight];
  } else if ([commandName isEqualToString:@"setSelection"]) {
    _holdScrollUntil = 0;
    NSInteger start = [((NSNumber *)args[0]) integerValue];
    NSInteger end = [((NSNumber *)args[1]) integerValue];
    [self setCustomSelection:start end:end];
    [self revealCaret];
  } else if ([commandName isEqualToString:@"showFindMatch"]) {
    NSInteger start = [((NSNumber *)args[0]) integerValue];
    NSInteger end = [((NSNumber *)args[1]) integerValue];
    [self showFindMatch:start end:end];
  } else if ([commandName isEqualToString:@"clearFindMatch"]) {
    [self clearFindMatch];
  } else if ([commandName isEqualToString:@"requestHTML"]) {
    NSInteger requestId = [((NSNumber *)args[0]) integerValue];
    [self requestHTML:requestId];
  } else if ([commandName isEqualToString:@"setTextAlignment"]) {
    NSString *alignmentString = (NSString *)args[0];

    AlignmentStyle *alignmentStyle = stylesDict[@([AlignmentStyle getType])];
    [alignmentStyle
          addAlignment:[AlignmentUtils stringToAlignment:alignmentString]
                 range:textView.selectedRange
            withTyping:YES
        withDirtyRange:YES];

    [self anyTextMayHaveBeenModified];
    if (!_placeholderLabel.isHidden) {
      [self refreshPlaceholderLabelStyles];
    }
  } else if ([commandName isEqualToString:@"setStyle"]) {
    NSString *styleJSON = (NSString *)args[0];
    [self setStyle:styleJSON];
  }
}

- (std::shared_ptr<EnrichedTextInputViewEventEmitter>)getEventEmitter {
  if (_eventEmitter != nullptr && !blockEmitting) {
    auto emitter =
        static_cast<const EnrichedTextInputViewEventEmitter &>(*_eventEmitter);
    return std::make_shared<EnrichedTextInputViewEventEmitter>(emitter);
  } else {
    return nullptr;
  }
}

- (void)blur {
  [textView reactBlur];
}

- (void)focus {
  [textView reactFocus];
}

// Replace the content with `value` only if the plain text (as onChangeText
// reports it, zero-width spaces removed) still equals `expected`. Commands and
// keystrokes both run on the main thread, one at a time, so the check and the
// replace cannot be interleaved with typing -- a plain setValue from JS lands
// asynchronously and overwrote what was typed meanwhile (measured on Android).
// The answer is emitted BEFORE the replace, so it reaches JS ahead of the
// replace's change events. Marked (composing) text is ended first.
- (void)setValueIfText:(NSString *)value
              expected:(NSString *)expected
             requestId:(NSInteger)requestId {
  NSString *current = textView.textStorage.notesText;
  BOOL applied = [current isEqualToString:expected];

  auto emitter = [self getEventEmitter];
  if (emitter != nullptr) {
    emitter->onSetValueResult({.requestId = static_cast<int>(requestId),
                               .applied = static_cast<bool>(applied)});
  }
  if (!applied) {
    return;
  }
  [textView unmarkText];

  [self replaceKeepingPlace:value];
}

// Vendored (patch 0029): replace the content without moving the view or the
// caret, for another device's edit, undo, redo and Replace. Upstream leaves
// the caret at the end, and UIKit scrolls a focused text view to its caret.
// Places are compared in the visible text: the hidden zero-width spaces are
// added later.
- (void)replaceKeepingPlace:(NSString *)value {
  NSString *before = [textView.textStorage.notesText copy];
  NSRange caret = [textView.textStorage notesRange:textView.selectedRange];
  _holdScrollUntil = 0;
  NSUInteger topLine = 0;
  CGFloat gap = 0;
  [self findTopLine:&topLine gap:&gap];

  BOOL hadRule = _ruleStart != NSNotFound && [DividerStyle onlyDivider:textView at:_ruleStart];
  [self replaceContent:value];
  // Undo restores a snapshot with setValue. Leave those dashes literal, also
  // when it took several steps to get back to them.
  _freshRule = nil;
  _literalRuleStart =
      hadRule && [ShortcutsUtils isTypedDividerIn:textView.textStorage.string at:_ruleStart]
          ? _ruleStart
          : NSNotFound;

  if (before.length == 0) {
    textView.selectedRange = NSMakeRange(textView.textStorage.length, 0);
    [self anyTextMayHaveBeenModified];
    return;
  }
  NSString *after = [textView.textStorage.notesText copy];
  NSUInteger start = [self placeOf:caret.location from:before in:after];
  NSUInteger end = [self placeOf:NSMaxRange(caret) from:before in:after];
  [self setCustomSelection:start end:MAX(start, end)];
  [self anyTextMayHaveBeenModified];

  NSUInteger newTopLine = [self placeOf:topLine from:before in:after];
  [self scrollLine:newTopLine toGap:gap];
  [self holdScroll];
}

/// UIKit scrolls to the caret again in a later layout pass, so for a moment any
/// scroll that isn't the person's is put back (scrollViewDidScroll).
- (void)holdScroll {
  _heldScroll = textView.contentOffset.y;
  _holdScrollUntil = CACurrentMediaTime() + 0.5;
}

/// Scroll just far enough to show the caret; not at all when it is in view.
- (void)revealCaret {
  NSUInteger length = textView.textStorage.length;
  if (length == 0) {
    return;
  }
  NSLayoutManager *layout = textView.layoutManager;
  [layout ensureLayoutForTextContainer:textView.textContainer];
  NSUInteger place = NSMaxRange(textView.selectedRange);
  CGRect line = layout.extraLineFragmentRect;
  if (place < length || CGRectIsEmpty(line)) {
    line = [layout
        lineFragmentRectForGlyphAtIndex:
            [layout glyphIndexForCharacterAtIndex:MIN(place, length - 1)]
                         effectiveRange:NULL];
  }
  line = CGRectOffset(line, 0, textView.textContainerInset.top);
  UIEdgeInsets inset = textView.adjustedContentInset;
  CGFloat top = textView.contentOffset.y + inset.top;
  CGFloat bottom = textView.contentOffset.y + textView.bounds.size.height -
                   inset.bottom;
  CGFloat move = 0;
  if (CGRectGetMinY(line) < top) {
    move = CGRectGetMinY(line) - top;
  } else if (CGRectGetMaxY(line) > bottom) {
    move = CGRectGetMaxY(line) - bottom;
  }
  if (fabs(move) > 0.5) {
    [textView setContentOffset:CGPointMake(textView.contentOffset.x,
                                           textView.contentOffset.y + move)
                      animated:NO];
  }
  [self holdScroll];
}

/// The line at the top edge of the view: its first (visible) character, and
/// how far its top sits from the scroll position.
- (void)findTopLine:(NSUInteger *)character gap:(CGFloat *)gap {
  NSLayoutManager *layout = textView.layoutManager;
  CGFloat offset = textView.contentOffset.y;
  if (layout.numberOfGlyphs == 0) {
    *gap = -offset;
    return;
  }
  CGFloat y = MAX(0, offset + textView.adjustedContentInset.top -
                         textView.textContainerInset.top);
  NSUInteger glyph = [layout glyphIndexForPoint:CGPointMake(0, y)
                                inTextContainer:textView.textContainer];
  NSRange glyphs;
  CGRect line = [layout lineFragmentRectForGlyphAtIndex:glyph
                                         effectiveRange:&glyphs];
  NSUInteger first = [layout characterIndexForGlyphAtIndex:glyphs.location];
  *character = [textView.textStorage notesRange:NSMakeRange(first, 0)].location;
  *gap = line.origin.y - offset;
}

- (void)scrollLine:(NSUInteger)character toGap:(CGFloat)gap {
  NSUInteger length = textView.textStorage.length;
  if (length == 0) {
    return;
  }
  NSLayoutManager *layout = textView.layoutManager;
  [layout ensureLayoutForTextContainer:textView.textContainer];
  NSUInteger place = [textView.textStorage storageRangeFrom:character to:character].location;
  NSUInteger glyph =
      [layout glyphIndexForCharacterAtIndex:MIN(place, length - 1)];
  CGRect line = [layout lineFragmentRectForGlyphAtIndex:glyph
                                         effectiveRange:NULL];
  UIEdgeInsets inset = textView.adjustedContentInset;
  UIEdgeInsets padding = textView.textContainerInset;
  CGFloat height =
      CGRectGetMaxY([layout usedRectForTextContainer:textView.textContainer]) +
      padding.top + padding.bottom;
  CGFloat lowest =
      MAX(-inset.top, height + inset.bottom - textView.bounds.size.height);
  CGFloat y = MIN(MAX(line.origin.y - gap, -inset.top), lowest);
  if (fabs(textView.contentOffset.y - y) > 0.5) {
    [textView setContentOffset:CGPointMake(textView.contentOffset.x, y)
                      animated:NO];
  }
}

/// Where a place in the old text is in the new one. Text before the first
/// change keeps its place and text after the last one moves with the length.
/// In between, the nearest line with the same words is taken.
- (NSUInteger)placeOf:(NSUInteger)index
                 from:(NSString *)before
                   in:(NSString *)after {
  NSUInteger shorter = MIN(before.length, after.length);
  NSUInteger prefix = 0;
  while (prefix < shorter && [before characterAtIndex:prefix] ==
                                 [after characterAtIndex:prefix]) {
    prefix++;
  }
  if (index <= prefix) {
    return index;
  }
  NSUInteger suffix = 0;
  while (suffix < shorter - prefix &&
         [before characterAtIndex:before.length - 1 - suffix] ==
             [after characterAtIndex:after.length - 1 - suffix]) {
    suffix++;
  }
  if (index >= before.length - suffix) {
    return after.length - (before.length - index);
  }

  NSRange paragraph = [before paragraphRangeForRange:NSMakeRange(index, 0)];
  NSString *words = [before substringWithRange:paragraph];
  NSUInteger into = index - paragraph.location;
  NSUInteger nearest = NSNotFound;
  NSUInteger nearestDistance = NSUIntegerMax;
  NSRange rest = NSMakeRange(0, after.length);
  while (words.length > 1) {
    NSRange found = [after rangeOfString:words
                                 options:NSLiteralSearch
                                   range:rest];
    if (found.location == NSNotFound) {
      break;
    }
    NSUInteger distance = found.location > paragraph.location
                              ? found.location - paragraph.location
                              : paragraph.location - found.location;
    if (distance < nearestDistance) {
      nearest = found.location;
      nearestDistance = distance;
    }
    rest = NSMakeRange(NSMaxRange(found), after.length - NSMaxRange(found));
  }
  return nearest != NSNotFound ? nearest + into : MIN(index, after.length);
}

// Only the attachment's pixels and line metrics changed. Do not touch the
// storage, selection, undo manager or HTML event stream.
- (void)redrawPicture:(NSTextAttachment *)attachment {
  NSTextStorage *storage = textView.textStorage;
  [storage enumerateAttribute:NSAttachmentAttributeName inRange:NSMakeRange(0, storage.length)
      options:0 usingBlock:^(id value, NSRange range, BOOL *stop) {
    if (value != attachment) return;
    *stop = YES;
    NSUInteger top = 0;
    CGFloat gap = 0;
    [self findTopLine:&top gap:&gap];
    NSLayoutManager *layout = self->textView.layoutManager;
    [layout invalidateLayoutForCharacterRange:range actualCharacterRange:nil];
    [layout invalidateDisplayForCharacterRange:range];
    [self tryUpdatingHeight];
    [self scheduleRelayoutIfNeeded];
    if (!self->textView.dragging && !self->textView.decelerating) {
      [self scrollLine:top toGap:gap];
      [self holdScroll];
    }
  }];
}

- (void)setValue:(NSString *)value {
  [self replaceKeepingPlace:value];
}

- (void)replaceContent:(NSString *)value {
  [_notesPictures invalidate];
  [_notesLinks dismiss];
  NSString *initiallyProcessedHtml = [parser initiallyProcessHtml:value];
  if (initiallyProcessedHtml == nullptr) {
    // reset the text first and reset typing attributes
    textView.text = @"";
    textView.typingAttributes = defaultTypingAttributes;
    // set new text
    textView.text = value;
  } else {
    // we've got some seemingly proper html
    [parser replaceWholeFromHtml:initiallyProcessedHtml];
  }
}

- (void)setCustomSelection:(NSInteger)visibleStart end:(NSInteger)visibleEnd {
  textView.selectedRange = [textView.textStorage storageRangeFrom:visibleStart to:visibleEnd];
}

/**
 * Vendored (patch 0025): show a Find match without focusing the note.
 *
 * A UITextView only draws its selection while it has the keyboard, and
 * taking the keyboard from the Find field made the next Return type a line
 * break over the match. So the layout manager paints it instead, as dark
 * words on a solid yellow block (see LayoutManagerExtension), part of the
 * text's own drawing, so it scrolls with the words and never touches the
 * stored text. iOS has no layout-level "temporary attribute" (macOS only).
 *
 * The selection is still set, unshown, so Done leaves the caret on the match.
 * Any edit clears the paint, since the words under it may have moved.
 */
- (void)showFindMatch:(NSInteger)visibleStart end:(NSInteger)visibleEnd {
  _holdScrollUntil = 0;
  [self clearFindMatch];
  NSString *text = textView.textStorage.string;
  NSRange range = [textView.textStorage storageRangeFrom:visibleStart to:visibleEnd];
  if (range.location == NSNotFound || range.length == 0 ||
      NSMaxRange(range) > text.length) {
    return;
  }
  textView.selectedRange = range;

  [textView.layoutManager ensureLayoutForCharacterRange:range];
  textView.layoutManager.findMatchRange = range;
  NSRange glyphs = [textView.layoutManager glyphRangeForCharacterRange:range
                                                  actualCharacterRange:NULL];
  CGRect all = [textView.layoutManager
      boundingRectForGlyphRange:glyphs
                inTextContainer:textView.textContainer];
  all = CGRectOffset(all, textView.textContainerInset.left,
                     textView.textContainerInset.top);

  // Centre it in what is visible between the insets (the bars over the note).
  UIEdgeInsets inset = textView.adjustedContentInset;
  CGFloat visible = textView.bounds.size.height - inset.top - inset.bottom;
  CGFloat y = CGRectGetMidY(all) - inset.top - visible / 2;
  CGFloat maxY = MAX(-inset.top, textView.contentSize.height + inset.bottom -
                                     textView.bounds.size.height);
  y = MIN(MAX(y, -inset.top), maxY);
  [textView setContentOffset:CGPointMake(textView.contentOffset.x, y)
                    animated:YES];
}

- (void)clearFindMatch {
  if (textView.layoutManager.findMatchRange.location != NSNotFound) {
    textView.layoutManager.findMatchRange = NSMakeRange(NSNotFound, 0);
  }
}

- (void)emitOnSubmitEdittingEvent {
  auto emitter = [self getEventEmitter];
  if (emitter != nullptr) {
    NSString *stringToBeEmitted = textView.textStorage.notesText;

    emitter->onSubmitEditing({
        .text = [stringToBeEmitted toCppString],
    });
  }
}

- (void)emitOnLinkDetectedEvent:(LinkData *)linkData range:(NSRange)range {
  auto emitter = [self getEventEmitter];
  if (emitter != nullptr) {
    // update recently active link info
    _recentlyActiveLinkData = linkData;
    _recentlyActiveLinkRange = range;

    NSRange visibleRange = [textView.textStorage notesRange:range];

    emitter->onLinkDetected({
        .text = [[ZeroWidthSpaceUtils
            stringByRemovingZeroWidthSpaces:linkData.text] toCppString],
        .url = [linkData.url toCppString],
        .start = static_cast<int>(visibleRange.location),
        .end = static_cast<int>(NSMaxRange(visibleRange)),
    });
  }
}

- (void)emitOnPasteImagesEvent:(NSArray<NSDictionary *> *)images {
  auto emitter = [self getEventEmitter];
  if (emitter != nullptr) {
    std::vector<EnrichedTextInputViewEventEmitter::OnPasteImagesImages>
        imagesVector;
    imagesVector.reserve(images.count);

    for (NSDictionary *img in images) {
      NSString *uri = img[@"uri"];
      NSString *type = img[@"type"];
      double width = [img[@"width"] doubleValue];
      double height = [img[@"height"] doubleValue];

      EnrichedTextInputViewEventEmitter::OnPasteImagesImages imageStruct = {
          .uri = [uri toCppString],
          .type = [type toCppString],
          .width = width,
          .height = height};

      imagesVector.push_back(imageStruct);
    }

    emitter->onPasteImages({.images = imagesVector});
  }
}

- (void)emitOnMentionDetectedEvent:(NSString *)text
                         indicator:(NSString *)indicator
                        attributes:(NSString *)attributes {
  auto emitter = [self getEventEmitter];
  if (emitter != nullptr) {
    emitter->onMentionDetected({.text = [text toCppString],
                                .indicator = [indicator toCppString],
                                .payload = [attributes toCppString]});
  }
}

- (void)emitOnMentionEvent:(NSString *)indicator text:(NSString *)text {
  auto emitter = [self getEventEmitter];
  if (emitter != nullptr) {
    if (text != nullptr) {
      folly::dynamic fdStr = [text toCppString];
      emitter->onMention({.indicator = [indicator toCppString], .text = fdStr});
    } else {
      folly::dynamic nul = nullptr;
      emitter->onMention({.indicator = [indicator toCppString], .text = nul});
    }
  }
}

- (void)tryEmittingOnChangeHtmlEvent {
  if (!_emitHtml || textView.markedTextRange != nullptr) {
    return;
  }
  auto emitter = [self getEventEmitter];
  if (emitter != nullptr) {
    NSString *htmlOutput = [HtmlParser
        parseToHtmlFromRange:NSMakeRange(0, textView.textStorage.string.length)
                        host:self];
    // make sure html really changed
    if (![htmlOutput isEqualToString:_recentlyEmittedHtml]) {
      _recentlyEmittedHtml = htmlOutput;
      emitter->onChangeHtml({.notesChange = [(_pictureEdit ? @"image" : _notesLinks.changeKind ?: @"") toCppString],
                             .value = [htmlOutput toCppString]});
    }
  }
}

- (void)requestHTML:(NSInteger)requestId {
  auto emitter = [self getEventEmitter];
  if (emitter != nullptr) {
    @try {
      NSString *htmlOutput = [HtmlParser
          parseToHtmlFromRange:NSMakeRange(0,
                                           textView.textStorage.string.length)
                          host:self];
      emitter->onRequestHtmlResult({.requestId = static_cast<int>(requestId),
                                    .html = [htmlOutput toCppString]});
    } @catch (NSException *exception) {
      emitter->onRequestHtmlResult({.requestId = static_cast<int>(requestId),
                                    .html = folly::dynamic(nullptr)});
    }
  }
}

- (void)emitOnKeyPressEvent:(NSString *)key {
  auto emitter = [self getEventEmitter];
  if (emitter != nullptr) {
    emitter->onInputKeyPress({.key = [key toCppString]});
  }
}
- (void)scrollViewDidScroll:(UIScrollView *)scrollView {
  if (_holdScrollUntil > 0) {
    BOOL byHand = scrollView.isTracking || scrollView.isDragging ||
                  scrollView.isDecelerating;
    if (byHand || CACurrentMediaTime() > _holdScrollUntil) {
      _holdScrollUntil = 0;
    } else if (fabs(scrollView.contentOffset.y - _heldScroll) > 0.5) {
      [scrollView setContentOffset:CGPointMake(scrollView.contentOffset.x,
                                               _heldScroll)
                          animated:NO];
      return;
    }
  }
  if (!_emitScroll) {
    return;
  }
  if (CGPointEqualToPoint(scrollView.contentOffset,
                          _lastEmittedContentOffset)) {
    return;
  }
  _lastEmittedContentOffset = scrollView.contentOffset;

  auto emitter = [self getEventEmitter];
  if (emitter != nullptr) {
    emitter->onInputScroll({.contentOffset = {
                                .x = scrollView.contentOffset.x,
                                .y = scrollView.contentOffset.y,
                            }});
  }
}

// MARK: - Styles manipulation

- (void)toggleRegularStyle:(StyleType)type {
  StyleBase *style = stylesDict[@(type)];
  NSRange range = textView.selectedRange;
  if ([style isParagraph]) {
    range = [textView.textStorage.string paragraphRangeForRange:range];
  }
  // Code normally clears links on both transitions. Remember only the
  // imported Pill fallbacks, so leaving code can display the card again.
  LinkStyle *links = stylesDict[@(Link)];
  NSArray<StylePair *> *beforeCode = type == CodeBlock ? [links all:range] : nil;
  BOOL conflictPresent = [StyleUtils conflictPresent:type
                                               range:range
                                             forHost:self];
  if ([StyleUtils handleStyleBlocksAndConflicts:type
                                          range:range
                                        forHost:self]) {
    [style toggle:range withConflictReplaced:conflictPresent];
    BOOL redraw = type == CodeBlock && [stylesDict[@(Card)] any:range];
    for (StylePair *pair in beforeCode) {
      LinkData *link = pair.styleValue;
      if (link.sourceCard) {
        [links reapplyFromStylePair:pair];
        redraw = YES;
      }
    }
    if (redraw) {
      // Reparse through the code fallback. Preserve selection in label
      // offsets because a single attachment becomes several characters.
      [self replaceKeepingPlace:[HtmlParser parseToHtmlFromRange:
          NSMakeRange(0, textView.textStorage.length) host:self]];
      return;
    }
    [self anyTextMayHaveBeenModified];
  }
}

- (void)setStyle:(NSString *)styleJSON {
  NSData *jsonData = [styleJSON dataUsingEncoding:NSUTF8StringEncoding];
  if (jsonData == nil)
    return;
  id parsed = [NSJSONSerialization JSONObjectWithData:jsonData
                                              options:0
                                                error:nil];
  if (![parsed isKindOfClass:[NSDictionary class]])
    return;
  NSDictionary *dict = (NSDictionary *)parsed;

  NSRange selectedRange = textView.selectedRange;
  CustomStyle *customStyleClass =
      (CustomStyle *)stylesDict[@([CustomStyle getType])];
  if (customStyleClass == nil)
    return;

  if (![StyleUtils handleStyleBlocksAndConflicts:[CustomStyle getType]
                                           range:selectedRange
                                         forHost:self]) {
    return;
  }

  // Convert raw JSON values (NSNumber ARGB integers from processColor) to
  // UIColor. NSNull is passed through as-is so mergeFromDict: can clear
  // the color when the caller explicitly passes null.
  NSMutableDictionary *processedDict = [NSMutableDictionary new];

  id fgRaw = dict[@"foregroundColor"];
  if (fgRaw != nil) {
    processedDict[@"foregroundColor"] = [fgRaw isKindOfClass:[NSNull class]]
                                            ? [NSNull null]
                                            : [RCTConvert UIColor:fgRaw];
  }

  id bgRaw = dict[@"backgroundColor"];
  if (bgRaw != nil) {
    processedDict[@"backgroundColor"] = [bgRaw isKindOfClass:[NSNull class]]
                                            ? [NSNull null]
                                            : [RCTConvert UIColor:bgRaw];
  }

  id fsRaw = dict[@"fontSize"];
  if (fsRaw != nil) {
    processedDict[@"fontSize"] =
        [fsRaw isKindOfClass:[NSNull class]] ? [NSNull null] : fsRaw;
  }

  id ffRaw = dict[@"fontFamily"];
  if (ffRaw != nil) {
    processedDict[@"fontFamily"] = [ffRaw isKindOfClass:[NSNull class]]
                                       ? [NSNull null]
                                       : [RCTConvert NSString:ffRaw];
  }

  [customStyleClass applyStyleFromDict:processedDict
                         selectedRange:selectedRange];
  [self anyTextMayHaveBeenModified];
}

- (void)toggleCheckboxList:(BOOL)checked {
  CheckboxListStyle *style =
      (CheckboxListStyle *)stylesDict[@([CheckboxListStyle getType])];
  if (style == nullptr) {
    return;
  }
  NSRange range = [textView.textStorage.string
      paragraphRangeForRange:textView.selectedRange];
  BOOL conflictPresent = [StyleUtils conflictPresent:[CheckboxListStyle getType]
                                               range:range
                                             forHost:self];
  if ([StyleUtils handleStyleBlocksAndConflicts:[CheckboxListStyle getType]
                                          range:range
                                        forHost:self]) {
    [style toggleWithChecked:checked
                       range:range
        withConflictReplaced:conflictPresent];
    [self anyTextMayHaveBeenModified];
  }
}

- (StyleBase *)activeListStyleForRange:(NSRange)range {
  UnorderedListStyle *ulStyle = stylesDict[@([UnorderedListStyle getType])];
  OrderedListStyle *olStyle = stylesDict[@([OrderedListStyle getType])];
  CheckboxListStyle *cbStyle = stylesDict[@([CheckboxListStyle getType])];
  DashedListStyle *dlStyle = stylesDict[@([DashedListStyle getType])];

  if ([ulStyle detect:range]) {
    return ulStyle;
  }
  if ([dlStyle detect:range]) {
    return dlStyle;
  }
  if ([olStyle detect:range]) {
    return olStyle;
  }
  if ([cbStyle detect:range]) {
    return cbStyle;
  }
  return nullptr;
}

- (void)indentList {
  NSRange range = [textView.textStorage.string
      paragraphRangeForRange:textView.selectedRange];
  StyleBase *activeListStyle = [self activeListStyleForRange:range];
  if (activeListStyle == nullptr) {
    return;
  }

  [(ListStyleBase *)activeListStyle modifyListNestingInRange:range
                                                  increasing:YES];
  [self anyTextMayHaveBeenModified];
}

// Vendored (patch 0008): swipe-to-indent. Nests or un-nests the list item
// under a point in this view's own coordinates -- not the one with the caret.
// convertPoint:toView: adds the text view's scroll offset, and
// closestPositionToPoint: accounts for its insets. Nesting changes paragraph
// attributes, never characters, so the old selection is put back unchanged and
// the keyboard is not raised.
- (void)nestListAtPoint:(CGPoint)point increasing:(BOOL)increasing {
  // Patch 0020: anywhere along the line, margins included; nothing above,
  // below or between lines.
  NSUInteger offset = [self characterIndexOnLineAtPoint:point];
  if (offset == NSNotFound) {
    return;
  }
  NSRange range = [textView.textStorage.string
      paragraphRangeForRange:NSMakeRange(offset, 0)];
  StyleBase *activeListStyle = [self activeListStyleForRange:range];
  if (activeListStyle == nullptr) {
    return;
  }

  NSRange selection = textView.selectedRange;
  [(ListStyleBase *)activeListStyle modifyListNestingInRange:range
                                                  increasing:increasing];
  if (NSMaxRange(selection) <= textView.textStorage.length) {
    textView.selectedRange = selection;
  }
  [self anyTextMayHaveBeenModified];
}

// Vendored (patch 0014): tick or untick the caret's checklist item.
- (void)toggleChecked {
  NSUInteger length = textView.textStorage.length;
  if (length == 0) {
    return;
  }
  NSRange paragraph = [textView.textStorage.string
      paragraphRangeForRange:NSMakeRange(textView.selectedRange.location, 0)];
  CheckboxListStyle *style =
      (CheckboxListStyle *)stylesDict[@([CheckboxListStyle getType])];
  if (paragraph.location >= length ||
      [self activeListStyleForRange:paragraph] != style) {
    return;
  }
  NSRange selection = textView.selectedRange;
  [style toggleCheckedAt:paragraph.location withDirtyRange:YES];
  [textView.layoutManager animateTickAtLocation:paragraph.location];
  if (NSMaxRange(selection) <= textView.textStorage.length) {
    textView.selectedRange = selection;
  }
  [self anyTextMayHaveBeenModified];
}

/**
 * Vendored (patch 0023): a hardware keyboard's Tab and Shift+Tab nest every
 * list line the selection touches, keeping the selection. Off a list, NO, so
 * Tab types a tab as before.
 */
- (BOOL)shiftSelectedListLines:(BOOL)increasing {
  NSRange selection = textView.selectedRange;
  NSRange range =
      [textView.textStorage.string paragraphRangeForRange:selection];
  StyleBase *activeListStyle = [self activeListStyleForRange:range];
  if (activeListStyle == nullptr) {
    return NO;
  }
  [(ListStyleBase *)activeListStyle modifyListNestingInRange:range
                                                  increasing:increasing];
  if (NSMaxRange(selection) <= textView.textStorage.length) {
    textView.selectedRange = selection;
  }
  [self anyTextMayHaveBeenModified];
  return YES;
}

- (void)outdentList {
  NSRange range = [textView.textStorage.string
      paragraphRangeForRange:textView.selectedRange];
  StyleBase *activeListStyle = [self activeListStyleForRange:range];
  if (activeListStyle == nullptr) {
    return;
  }

  [(ListStyleBase *)activeListStyle modifyListNestingInRange:range
                                                  increasing:NO];
  [self anyTextMayHaveBeenModified];
}

- (void)emitNotesLink:(NSDictionary *)event {
  auto emitter = [self getEventEmitter];
  if (!emitter) return;
  NSData *json = [NSJSONSerialization dataWithJSONObject:event options:0 error:nil];
  NSString *payload = [[NSString alloc] initWithData:json encoding:NSUTF8StringEncoding];
  if (payload) emitter->onNotesLink({.payload = [payload toCppString]});
}

- (void)notesLink:(NSString *)payload {
  if ([payload isEqual:@"{\"pickImages\":true}"]) [_notesPictures pick];
  else [_notesLinks command:payload];
}

- (void)pictureEdited {
  _pictureEdit = YES;
  [self emitCurrentSelection];
  [self anyTextMayHaveBeenModified];
  _pictureEdit = NO;
}
- (void)editSelectedLink { [_notesLinks editSelection]; }
- (void)dismissLink { [_notesLinks dismiss]; }

- (void)addLinkAt:(NSInteger)start end:(NSInteger)end text:(NSString *)text url:(NSString *)url {
  if (![LinkData allowsURL:url]) return;
  NSRange range = [textView.textStorage storageRangeFrom:start to:end];
  [_notesLinks changeRange:range to:@{@"url":url, @"words":text.length ? text : url}];
}

- (void)removeLinkAt:(NSInteger)start end:(NSInteger)end {
  NSRange range = [textView.textStorage storageRangeFrom:start to:end];
  [_notesLinks changeRange:range to:nil];
}

- (void)addMention:(NSString *)indicator
              text:(NSString *)text
        attributes:(NSString *)attributes {
  MentionStyle *mentionStyleClass =
      (MentionStyle *)stylesDict[@([MentionStyle getType])];
  if (mentionStyleClass == nullptr) {
    return;
  }

  NSValue *activeMentionRange = [mentionStyleClass getActiveMentionRange];
  NSRange rangeToUse = activeMentionRange != nullptr
                           ? [activeMentionRange rangeValue]
                           : self.textView.selectedRange;

  if ([StyleUtils handleStyleBlocksAndConflicts:[MentionStyle getType]
                                          range:rangeToUse
                                        forHost:self]) {
    [mentionStyleClass addMention:indicator text:text attributes:attributes];
    [self anyTextMayHaveBeenModified];
  }
}

- (void)addImage:(NSString *)uri width:(float)width height:(float)height {
  ImageStyle *imageStyleClass =
      (ImageStyle *)stylesDict[@([ImageStyle getType])];
  if (imageStyleClass == nullptr) {
    return;
  }

  if ([StyleUtils handleStyleBlocksAndConflicts:[ImageStyle getType]
                                          range:textView.selectedRange
                                        forHost:self]) {
    [imageStyleClass addImage:uri width:width height:height];
    [self anyTextMayHaveBeenModified];
  }
}

- (void)startMentionWithIndicator:(NSString *)indicator {
  MentionStyle *mentionStyleClass =
      (MentionStyle *)stylesDict[@([MentionStyle getType])];
  if (mentionStyleClass == nullptr) {
    return;
  }

  if ([StyleUtils handleStyleBlocksAndConflicts:[MentionStyle getType]
                                          range:textView.selectedRange
                                        forHost:self]) {
    [mentionStyleClass startMentionWithIndicator:indicator];
    [self anyTextMayHaveBeenModified];
  }
}

- (void)manageSelectionBasedChanges {
  NSString *currentString = [textView.textStorage.string copy];

  MentionStyle *mentionStyleClass =
      (MentionStyle *)stylesDict[@([MentionStyle getType])];
  if (mentionStyleClass != nullptr) {
    // mention editing runs if only a selection was done (no text change)
    // otherwise we would double-emit with a second call in the
    // anyTextMayHaveBeenModified method
    if ([_recentInputString isEqualToString:currentString]) {
      [mentionStyleClass manageMentionEditing];
    }
  }

  // attributes manager handles proper typingAttributes at all times to properly
  // extend meta-attributes
  BOOL onlySelectionChanged =
      textView.selectedRange.length == 0 &&
      [_recentInputString isEqualToString:currentString];
  // removedTypingAttributes aren't normally removed during the regular flow
  // and we do remove them only here - so when we are sure that selection
  // changed. We want to remember which attributes were removed as long as we
  // stay at the same position. This prevents a removed attribute from being
  // re-applied from the preceding character right after we toggled it off.
  [attributesManager clearRemovedTypingAttributes];
  [attributesManager
      manageTypingAttributesWithOnlySelection:onlySelectionChanged];

  // When text changed, anyTextMayHaveBeenModified runs tryUpdatingActiveStyles
  if ([_recentInputString isEqualToString:currentString]) {
    // update active styles
    [self tryUpdatingActiveStyles];
  }
}

- (void)handleWordModificationBasedChanges:(NSString *)word
                                   inRange:(NSRange)range {
  // manual links refreshing and automatic links detection handling
  LinkStyle *linkStyle = [stylesDict objectForKey:@([LinkStyle getType])];

  if (linkStyle != nullptr) {
    // manual links need to be handled first because they can block automatic
    // links after being refreshed
    [linkStyle handleManualLinks:word inRange:range];
    [linkStyle handleAutomaticLinks:word inRange:range];
  }
}

- (void)anyTextMayHaveBeenModified {
  // we don't do text changes when working with iOS marked text
  if (textView.markedTextRange != nullptr) {
    [self handlePlaceholderVisibility];
    return;
  }

  // zero width space adding or removal
  [ZeroWidthSpaceUtils handleZeroWidthSpacesInHost:self];

  // emptying input typing attributes management
  if (textView.textStorage.string.length == 0 &&
      _recentInputString.length > 0 &&
      !preserveTypingAttributesOnNextEmptyCheck) {
    // reset typing attributes if we emptied the string
    // adding alignment via shortcuts wants to preserve typing attributes, so we
    // don't reset then
    textView.typingAttributes = defaultTypingAttributes;
  }
  preserveTypingAttributesOnNextEmptyCheck = NO;

  // mentions management: removal and editing
  MentionStyle *mentionStyleClass =
      (MentionStyle *)stylesDict[@([MentionStyle getType])];
  if (mentionStyleClass != nullptr) {
    [mentionStyleClass handleExistingMentions];
    [mentionStyleClass manageMentionEditing];
  }

  [self handlePlaceholderVisibility];

  // modified words handling
  NSArray *currentDirtyRanges = [attributesManager getDirtyRanges];
  if (currentDirtyRanges.count > 0) {
    NSMutableArray *modifiedWords = [[NSMutableArray alloc] init];

    for (NSValue *dirtyRangeValue in currentDirtyRanges) {
      NSRange dirtyRange = [dirtyRangeValue rangeValue];
      NSArray *words =
          [WordsUtils getAffectedWordsFromText:textView.textStorage.string
                             modificationRange:dirtyRange];
      if (words != nullptr) {
        [modifiedWords addObjectsFromArray:words];
      }
    }

    for (NSDictionary *wordDict in modifiedWords) {
      NSString *wordText = (NSString *)[wordDict objectForKey:@"word"];
      NSValue *wordRange = (NSValue *)[wordDict objectForKey:@"range"];

      if (wordText == nullptr || wordRange == nullptr) {
        continue;
      }

      [self handleWordModificationBasedChanges:wordText
                                       inRange:[wordRange rangeValue]];
    }
  }

  // Different labels can have identical TextKit storage (one U+FFFC).
  // Keep the raw snapshot for local mention and typing decisions only.
  auto emitter = [self getEventEmitter];
  if (emitter != nullptr) {
    _recentInputString = [textView.textStorage.string copy];
    if (_emitTextChange) {
      NSString *plain = textView.textStorage.notesText;
      if (![plain isEqualToString:_recentNotesText]) {
        _recentNotesText = plain;
        emitter->onChangeText({.value = [plain toCppString]});
      }
    }
  }
  // nested lists validation around the dirty ranges; fixes add their own dirty
  // ranges
  [ListIntegrityUtils validateListsInDirtyRanges:self];
  // all the visible (not meta) attributes handling in the ranges that could
  // have changed
  NSArray<NSValue *> *changedRanges = [[attributesManager getDirtyRanges] copy];
  [attributesManager handleDirtyRangesStyling];
  [self relayoutParagraphsBefore:changedRanges];
  // update height on each character change
  [self tryUpdatingHeight];
  // update active styles as well
  [self tryUpdatingActiveStyles];
  // update drawing - schedule debounced relayout
  [self scheduleRelayoutIfNeeded];
}

- (void)handlePlaceholderVisibility {
  // placeholder management
  if (!_placeholderLabel.hidden && textView.textStorage.string.length > 0) {
    [self setPlaceholderLabelShown:NO];
  } else if (textView.textStorage.string.length == 0 &&
             _placeholderLabel.hidden) {
    [self setPlaceholderLabelShown:YES];
  }
}

// Debounced relayout helper - coalesces multiple requests into one per runloop
// tick
- (void)scheduleRelayoutIfNeeded {
  // Cancel any previously scheduled invocation to debounce
  [NSObject cancelPreviousPerformRequestsWithTarget:self
                                           selector:@selector(_performRelayout)
                                             object:nil];
  // Schedule on next runloop cycle
  [self performSelector:@selector(_performRelayout)
             withObject:nil
             afterDelay:0];
}

- (void)_performRelayout {
  if (!textView) {
    return;
  }

  dispatch_async(dispatch_get_main_queue(), ^{
    NSRange wholeRange =
        NSMakeRange(0, self->textView.textStorage.string.length);
    NSRange actualRange = NSMakeRange(0, 0);
    [self->textView.layoutManager
        invalidateLayoutForCharacterRange:wholeRange
                     actualCharacterRange:&actualRange];
    [self->textView.layoutManager ensureLayoutForCharacterRange:actualRange];
    [self->textView.layoutManager
        invalidateDisplayForCharacterRange:wholeRange];

    // We have to explicitly set contentSize
    // That way textView knows if content overflows and if should be scrollable
    // We recall measureSize here because value returned from previous
    // measureSize may not be up-to date at that point
    CGSize measuredSize = [self measureSize:self->textView.frame.size.width];
    self->textView.contentSize = measuredSize;

    // Re-position attachment image views after the forced full re-layout
    [self layoutAttachments];
  });
}

- (void)didMoveToWindow {
  [super didMoveToWindow];
  // used to run all lifecycle callbacks
  [self anyTextMayHaveBeenModified];
}

// MARK: - Delegate methods

- (void)textViewDidBeginEditing:(UITextView *)textView {
  auto emitter = [self getEventEmitter];
  if (emitter != nullptr) {
    // send onFocus event if allowed
    if (_emitFocusBlur) {
      emitter->onInputFocus({});
    }
  }
  // manage selection changes since textViewDidChangeSelection sometimes doesn't
  // run on focus
  [self manageSelectionBasedChanges];
}

- (void)textViewDidEndEditing:(UITextView *)textView {
  auto emitter = [self getEventEmitter];
  if (emitter != nullptr && _emitFocusBlur) {
    // send onBlur event
    emitter->onInputBlur({});
  }
}

- (UIMenu *)textView:(UITextView *)tv
    editMenuForTextInRange:(NSRange)range
          suggestedActions:(NSArray<UIMenuElement *> *)suggestedActions
    API_AVAILABLE(ios(16.0)) {
  if (_contextMenuItems == nil || _contextMenuItems.count == 0) {
    return [UIMenu menuWithChildren:suggestedActions];
  }

  NSMutableArray<UIMenuElement *> *customActions = [NSMutableArray new];

  for (NSString *title in _contextMenuItems) {
    __weak EnrichedTextInputView *weakSelf = self;

    UIAction *action =
        [UIAction actionWithTitle:title
                            image:nil
                       identifier:nil
                          handler:^(__kindof UIAction *_Nonnull action) {
                            [weakSelf emitOnContextMenuItemPressEvent:title];
                          }];
    [customActions addObject:action];
  }

  [customActions addObjectsFromArray:suggestedActions];
  return [UIMenu menuWithChildren:customActions];
}

- (void)emitOnContextMenuItemPressEvent:(NSString *)itemText {
  auto emitter = [self getEventEmitter];
  if (emitter != nullptr) {
    NSRange selectedRange = textView.selectedRange;
    NSString *selectedText = @"";
    if (selectedRange.length > 0) {
      selectedText = [textView.textStorage notesTextInRange:selectedRange];
    }
    NSRange visibleSelectedRange = [textView.textStorage notesRange:selectedRange];

    AlignmentStyle *alignmentStyle = stylesDict[@([AlignmentStyle getType])];
    NSString *currentAlignment = [alignmentStyle getStyleState];

    CustomStyle *customStyle = stylesDict[@([CustomStyle getType])];
    CustomStyleData *contextCustomStyleData =
        [customStyle getCustomStyleDataInRange:textView.selectedRange];

    emitter->onContextMenuItemPress(
        {.itemText = [itemText toCppString],
         .selectedText = [selectedText toCppString],
         .selectionStart = static_cast<int>(visibleSelectedRange.location),
         .selectionEnd = static_cast<int>(NSMaxRange(visibleSelectedRange)),
         .styleState = {
             .bold = GET_STYLE_STATE([BoldStyle getType]),
             .italic = GET_STYLE_STATE([ItalicStyle getType]),
             .underline = GET_STYLE_STATE([UnderlineStyle getType]),
             .strikeThrough = GET_STYLE_STATE([StrikethroughStyle getType]),
             .inlineCode = GET_STYLE_STATE([InlineCodeStyle getType]),
             .h1 = GET_STYLE_STATE([H1Style getType]),
             .h2 = GET_STYLE_STATE([H2Style getType]),
             .h3 = GET_STYLE_STATE([H3Style getType]),
             .h4 = GET_STYLE_STATE([H4Style getType]),
             .h5 = GET_STYLE_STATE([H5Style getType]),
             .h6 = GET_STYLE_STATE([H6Style getType]),
             .codeBlock = GET_STYLE_STATE([CodeBlockStyle getType]),
             .blockQuote = GET_STYLE_STATE([BlockQuoteStyle getType]),
             .orderedList = GET_LIST_STYLE_STATE([OrderedListStyle getType]),
             .unorderedList =
                 GET_LIST_STYLE_STATE([UnorderedListStyle getType]),
             .dashedList = GET_LIST_STYLE_STATE([DashedListStyle getType]),
             .link = GET_STYLE_STATE([LinkStyle getType]),
             .image = GET_STYLE_STATE([ImageStyle getType]),
             .mention = GET_STYLE_STATE([MentionStyle getType]),
             .checkboxList = GET_LIST_STYLE_STATE([CheckboxListStyle getType]),
             .alignment = [currentAlignment UTF8String],
             .customStyle = {
                 .foregroundColor =
                     [[contextCustomStyleData.foregroundColor hexString]
                         UTF8String]
                         ?: "",
                 .backgroundColor =
                     [[contextCustomStyleData.backgroundColor hexString]
                         UTF8String]
                         ?: "",
                 .fontSize = contextCustomStyleData.fontSize
                                 ? [contextCustomStyleData.fontSize doubleValue]
                                 : 0.0,
                 .fontFamily =
                     [contextCustomStyleData.fontFamily UTF8String] ?: ""}}});
  }
}

- (void)handleKeyPressInRange:(NSString *)text range:(NSRange)range {
  NSString *key = nil;

  if (text.length == 0) {
    key = @"Backspace";
  } else if ([text isEqualToString:@"\n"]) {
    key = @"Enter";
  } else if ([text isEqualToString:@"\t"]) {
    key = @"Tab";
  } else if (text.length == 1) {
    key = text;
  }

  if (key != nil) {
    [self emitOnKeyPressEvent:key];
  }
}

// Patch 0034. Paste goes through TextInsertionUtils or the HTML parser.
// Only keyboard edits at a collapsed caret can trigger this shortcut.
- (BOOL)tryTypedDivider:(NSRange)range text:(NSString *)text {
  NSRange selection = textView.selectedRange;
  NSTextStorage *storage = textView.textStorage;
  if (selection.length || selection.location != NSMaxRange(range) ||
      textView.markedTextRange) return NO;

  if (_freshRule && !text.length && range.length == 1 &&
      range.location == _ruleStart + 1 &&
      [DividerStyle onlyDivider:textView at:_ruleStart]) {
    NSAttributedString *literal = _freshRule;
    _freshRule = nil;
    [storage replaceCharactersInRange:NSMakeRange(_ruleStart, 2)
                 withAttributedString:literal];
    textView.selectedRange = NSMakeRange(_ruleStart + literal.length, 0);
    _literalRuleStart = _ruleStart;
    return YES;
  }

  NSRange line = [ShortcutsUtils dividerLineIn:storage.string range:range text:text];
  if (line.location == NSNotFound || line.location == _literalRuleStart) return NO;
  for (NSNumber *type in @[@(BlockQuote), @(CodeBlock), @(UnorderedList),
                           @(OrderedList), @(DashedList), @(CheckboxList)]) {
    StyleBase *style = stylesDict[type];
    if ([style detect:line]) return NO;
  }

  // This smart replacement is handled here. Do not reapply captured
  // heading attributes to the attachment in didProcessEditing.
  _capturedAttributesBeforeChange = nil;
  // Keep the fourth key in the app's HTML history, before the divider step.
  if (![text isEqualToString:@" "] && ![text isEqualToString:@"\n"]) {
    NSDictionary *attrs = [storage attributesAtIndex:line.location effectiveRange:nil];
    [storage replaceCharactersInRange:range withAttributedString:
        [[NSAttributedString alloc] initWithString:text attributes:attrs]];
    line.length = line.length - range.length + text.length;
    textView.selectedRange = NSMakeRange(NSMaxRange(line), 0);
    [self tryEmittingOnChangeHtmlEvent];
  }

  NSAttributedString *literal = [storage attributedSubstringFromRange:line];
  DividerStyle *divider = stylesDict[@(Divider)];
  [storage beginEditing];
  [storage replaceCharactersInRange:line withAttributedString:
      [[NSAttributedString alloc] initWithString:@"\n" attributes:defaultTypingAttributes]];
  [divider insertAt:line.location];
  [storage endEditing];
  textView.selectedRange = NSMakeRange(line.location + 2, 0);
  textView.typingAttributes = defaultTypingAttributes;
  _ruleStart = line.location;
  _freshRule = literal;
  return YES;
}

- (bool)textView:(UITextView *)textView
    shouldChangeTextInRange:(NSRange)range
            replacementText:(NSString *)text {
  _holdScrollUntil = 0; // typing scrolls to the caret as usual
  // Autocorrect, spellcheck and predictive text replace a word at the caret and
  // drop its styling, so capture it for didProcessEditing: to re-apply.
  // Typing over a selection is handled by the typing attributes instead.
  if (range.length > 0 && text.length > 0 &&
      textView.selectedRange.length == 0) {
    NSDictionary *attrs = [textView.textStorage attributesAtIndex:range.location
                                                   effectiveRange:NULL];
    NSMutableDictionary *captured = [[NSMutableDictionary alloc] init];
    for (StyleBase *style in stylesDict.allValues) {
      if ([style isParagraph]) {
        id value = attrs[[style getKey]];
        if (value != nil) {
          captured[[style getKey]] = value;
        }
        continue;
      }
      // Skips styles that never extend to new text (mentions, links, images).
      AttributeEntry *entry =
          [style getEntryIfPresent:NSMakeRange(range.location, 1)];
      if (entry != nullptr) {
        captured[entry.key] = entry.value;
      }
    }
    _capturedAttributesBeforeChange = captured;
    // Only the replacement text; didProcessEditing:'s editedRange can be wider.
    _capturedReplacementRange = NSMakeRange(range.location, text.length);
  }

  // Check if the user pressed "Enter"
  if ([text isEqualToString:@"\n"]) {
    const bool shouldSubmit = [self textInputShouldSubmitOnReturn];
    const bool shouldReturn = [self textInputShouldReturn];

    if (shouldSubmit) {
      [self emitOnSubmitEdittingEvent];
    }

    if (shouldReturn) {
      [textView endEditing:NO];
    }

    if (shouldSubmit || shouldReturn) {
      return NO;
    }
  }

  [_notesLinks dismiss];
  if (textView.typingAttributes[@"EnrichedImage"]) [stylesDict[@(Image)] removeTyping];
  [self handleKeyPressInRange:text range:range];
  if ([text isEqual:@" "] && [_notesLinks typedSpaceAt:range]) return NO;

  if ([self tryTypedDivider:range text:text]) {
    [self anyTextMayHaveBeenModified];
    return NO;
  }

  CheckboxListStyle *cbLStyle =
      (CheckboxListStyle *)stylesDict[@([CheckboxListStyle getType])];
  H1Style *h1Style = stylesDict[@([H1Style getType])];
  H2Style *h2Style = stylesDict[@([H2Style getType])];
  H3Style *h3Style = stylesDict[@([H3Style getType])];
  H4Style *h4Style = stylesDict[@([H4Style getType])];
  H5Style *h5Style = stylesDict[@([H5Style getType])];
  H6Style *h6Style = stylesDict[@([H6Style getType])];

  // some of the changes these checks do could interfere with later checks and
  // cause a crash so here we rely on short circuiting evaluation of the logical
  // expression. Either way it's not possible to have two of them come off at
  // the same time
  if (
      [DividerStyle editInView:textView range:range text:text] ||
      // Vendored (patch 0023): Tab on list lines indents them.
      ([text isEqualToString:@"\t"] && [self shiftSelectedListLines:YES]) ||
      // Vendored (patch 0023): a quote or bracket over a selection wraps it.
      [self wrapSelectionInRange:range replacementText:text] ||
      // ZWS backspace handling for paragraph styles
      [ZeroWidthSpaceUtils handleBackspaceInRange:range
                                  replacementText:text
                                             host:self] ||
      // Enter in an empty list item ends the list. Has to run before the
      // checkbox newline handling.
      [ParagraphAttributesUtils handleNewlineInEmptyListItem:range
                                             replacementText:text
                                                       input:self] ||
      [cbLStyle handleNewlinesInRange:range replacementText:text] ||
      [h1Style handleNewlinesInRange:range replacementText:text] ||
      [h2Style handleNewlinesInRange:range replacementText:text] ||
      [h3Style handleNewlinesInRange:range replacementText:text] ||
      [h4Style handleNewlinesInRange:range replacementText:text] ||
      [h5Style handleNewlinesInRange:range replacementText:text] ||
      [h6Style handleNewlinesInRange:range replacementText:text] ||
      [ParagraphAttributesUtils handleBackspaceInRange:range
                                       replacementText:text
                                                 input:self] ||
      [ParagraphAttributesUtils handleResetTypingAttributesOnBackspace:range
                                                       replacementText:text
                                                                 input:self]
      // Check configurable text shortcuts (block: "# " → h1, inline: `code` →
      // inline_code)
      || [ShortcutsUtils tryHandlingParagraphShortcutsInRange:range
                                              replacementText:text
                                                        input:self] ||
      [ShortcutsUtils tryHandlingInlineShortcutsInRange:range
                                        replacementText:text
                                                  input:self]
      //       CRITICAL: This callback HAS TO be always evaluated last.
      //
      //       This function is the "Generic Fallback": if no specific style
      //       claims the backspace action to change its state, only then do we
      //       proceed to physically delete the newline and merge paragraphs.
      ||
      [ParagraphAttributesUtils handleParagraphStylesMergeOnBackspace:range
                                                      replacementText:text
                                                                input:self]) {
    [self anyTextMayHaveBeenModified];
    return NO;
  }

  // To be sure, we re-run typingAttributes management right before the
  // character actually lands. Sometimes, between a selection change and the
  // next keystroke, typing attributes might get removed - this seems like a
  // native TextKit issue.
  if (textView.markedTextRange == nil && text.length > 0) {
    [attributesManager repeatRecentTypingAttributesManagement];

    // Replacing a selection - we need to manually extend typing attributes that
    // were there before, as by default the attributes manager only takes a
    // preceding index into account. Must run after the repeat above, which
    // resets the typing attributes.
    if (range.length > 0 && textView.selectedRange.length > 0) {
      [attributesManager extendTypingAttributesFromReplacedRange:range];
    }
    // Keep metadata for partial edits. Replacing the whole label starts
    // plain text, just as it does for an unstyled link.
    if (range.length && ![text containsString:@"\n"]) {
      LinkStyle *links = stylesDict[@(Link)];
      [links preserveLinkForReplacement:range];
    }
  }

  return YES;
}

/**
 * Vendored (patch 0023): typing an opening or closing quote or bracket over a
 * selection within one line wraps it in the pair and keeps it selected, as
 * Apple Notes does. The same rule as the web editor's wrapPairs.ts.
 */
- (BOOL)wrapSelectionInRange:(NSRange)range replacementText:(NSString *)text {
  if (range.length == 0 || text.length != 1 ||
      textView.selectedRange.length == 0 || textView.markedTextRange != nil) {
    return NO;
  }
  static NSDictionary<NSString *, NSArray<NSString *> *> *pairs;
  static dispatch_once_t once;
  dispatch_once(&once, ^{
    NSMutableDictionary *built = [NSMutableDictionary dictionary];
    NSArray *all = @[
      @[ @"\"", @"\"" ], @[ @"'", @"'" ], @[ @"(", @")" ], @[ @"[", @"]" ],
      @[ @"{", @"}" ], @[ @"\u201C", @"\u201D" ], @[ @"\u2018", @"\u2019" ]
    ];
    for (NSArray *pair in all) {
      built[pair[0]] = pair;
      built[pair[1]] = pair;
    }
    pairs = built;
  });
  NSArray<NSString *> *pair = pairs[text];
  if (pair == nil || NSMaxRange(range) > textView.textStorage.length) {
    return NO;
  }
  NSString *inner = [textView.textStorage.string substringWithRange:range];
  if ([inner rangeOfCharacterFromSet:NSCharacterSet.newlineCharacterSet]
          .location != NSNotFound) {
    return NO;
  }
  // The closing half first, so the opening half doesn't move where it goes.
  [TextInsertionUtils insertText:pair[1]
                              at:NSMaxRange(range)
            additionalAttributes:nullptr
                            host:self
                   withSelection:NO];
  [TextInsertionUtils insertText:pair[0]
                              at:range.location
            additionalAttributes:nullptr
                            host:self
                   withSelection:NO];
  textView.selectedRange =
      NSMakeRange(range.location + pair[0].length, range.length);
  return YES;
}

- (void)textViewDidChangeSelection:(UITextView *)textView {
  [self emitCurrentSelection];
  [self manageSelectionBasedChanges];
}

// Also called once after a link transaction. Delegate callbacks inside
// the transaction run with events blocked until storage and marks agree.
- (void)emitCurrentSelection {
  NSString *textAtSelection = [textView.textStorage notesTextInRange:textView.selectedRange];
  NSRange visibleRange = [textView.textStorage notesRange:textView.selectedRange];

  auto emitter = [self getEventEmitter];
  if (emitter != nullptr) {
    // iOS range works differently because it specifies location and length
    // here, start is the location, but end is the first index BEHIND the end.
    // So a 0 length range will have equal start and end
    emitter->onChangeSelection(
        {.start = static_cast<int>(visibleRange.location),
         .end = static_cast<int>(NSMaxRange(visibleRange)),
         .text = [textAtSelection toCppString]});
  }
}

// this function isn't called always when some text changes (for example setting
// link or starting mention with indicator doesn't fire it) so all the logic is
// in anyTextMayHaveBeenModified
- (void)textViewDidChange:(UITextView *)textView {
  [self clearFindMatch];
  [self anyTextMayHaveBeenModified];
}

/**
 * Handles iOS Dynamic Type changes (User changing font size in System
 * Settings).
 *
 * Unlike Android, iOS Views do not automatically rescale existing
 * NSAttributedStrings when the system font size changes. The text attributes
 * are static once drawn.
 *
 * This method detects the change and performs a "Hard Refresh" of the content.
 */
- (void)traitCollectionDidChange:(UITraitCollection *)previousTraitCollection {
  [super traitCollectionDidChange:previousTraitCollection];

  if ([self.traitCollection hasDifferentColorAppearanceComparedToTraitCollection:previousTraitCollection]) {
    [textView.layoutManager invalidateDisplayForCharacterRange:NSMakeRange(0, textView.textStorage.length)];
  }
  if (!config.allowFontScaling) {
    return;
  }

  if (previousTraitCollection.preferredContentSizeCategory ==
      self.traitCollection.preferredContentSizeCategory) {
    return;
  }

  [config invalidateFonts];

  NSMutableDictionary *newTypingAttrs = [defaultTypingAttributes mutableCopy];
  newTypingAttrs[NSFontAttributeName] = [config primaryFont];

  defaultTypingAttributes = newTypingAttrs;
  textView.typingAttributes = defaultTypingAttributes;

  [self refreshPlaceholderLabelStyles];

  NSRange prevSelectedRange = textView.selectedRange;

  NSString *currentHtml = [HtmlParser
      parseToHtmlFromRange:NSMakeRange(0, textView.textStorage.string.length)
                      host:self];
  NSString *initiallyProcessedHtml = [parser initiallyProcessHtml:currentHtml];
  [parser replaceWholeFromHtml:initiallyProcessedHtml];

  textView.selectedRange = prevSelectedRange;
  [self anyTextMayHaveBeenModified];
}

- (void)onTextBlockTap:(TextBlockTapGestureRecognizer *)gr {
  if (gr.state != UIGestureRecognizerStateEnded)
    return;
  if (![self->textView isFirstResponder]) {
    [self->textView becomeFirstResponder];
  }

  switch (gr.tapKind) {

  case TextBlockTapKindCheckbox: {
    CheckboxListStyle *checkboxStyle =
        (CheckboxListStyle *)stylesDict[@([CheckboxListStyle getType])];

    if (checkboxStyle) {
      NSUInteger charIndex = (NSUInteger)gr.characterIndex;
      [checkboxStyle toggleCheckedAt:charIndex withDirtyRange:YES];
      [self anyTextMayHaveBeenModified];

      NSString *fullText = textView.textStorage.string;
      NSRange paragraphRange =
          [fullText paragraphRangeForRange:NSMakeRange(charIndex, 0)];
      // Vendored: here and not in `toggleCheckedAt`, which loading a note also
      // uses: opening a note must not replay its ticks.
      [textView.layoutManager animateTickAtLocation:paragraphRange.location];
      NSUInteger endOfLineIndex = NSMaxRange(paragraphRange);

      // If the paragraph ends with a newline, step back by 1 so the cursor
      // stays on the current line instead of jumping to the next one.
      if (endOfLineIndex > 0 && endOfLineIndex <= fullText.length) {
        unichar lastChar = [fullText characterAtIndex:endOfLineIndex - 1];
        if ([[NSCharacterSet newlineCharacterSet] characterIsMember:lastChar]) {
          endOfLineIndex--;
        }
      }

      // Move the cursor to the end of the currently tapped checkbox line.
      // Without this, the cursor may remain at its previous position,
      // potentially inside a different checkbox line.
      textView.selectedRange = NSMakeRange(endOfLineIndex, 0);
    }
    break;
  }

  default:
    break;
  }
}

- (void)textStorage:(NSTextStorage *)textStorage
    didProcessEditing:(NSTextStorageEditActions)editedMask
                range:(NSRange)editedRange
       changeInLength:(NSInteger)delta {
  // iOS replacing quick double space with ". " attributes fix.
  [DotReplacementUtils handleDotReplacement:self
                                textStorage:textStorage
                                 editedMask:editedMask
                                editedRange:editedRange
                                      delta:delta];

  // Needed dirty ranges adjustments happen on every character edition.
  if ((editedMask & NSTextStorageEditedCharacters) != 0) {
    _freshRule = nil;
    if (_literalRuleStart != NSNotFound) {
      NSInteger oldEnd = NSMaxRange(editedRange) - delta;
      if (editedRange.location < _literalRuleStart && oldEnd <= _literalRuleStart)
        _literalRuleStart += delta;
      else if (editedRange.location <= _literalRuleStart && oldEnd > _literalRuleStart)
        _literalRuleStart = NSNotFound;
    }
    // Re-stamp custom meta-attributes captured in shouldChangeTextInRange: onto
    // the new range so autocorrect/predictive replacements keep their styling.
    if (_capturedAttributesBeforeChange != nil) {
      // Skip while an IME composition is in progress; restamp on commit.
      if (textView.markedTextRange == nil) {
        NSRange restampRange = NSIntersectionRange(
            _capturedReplacementRange, NSMakeRange(0, textStorage.length));
        NSSet *customKeys = [attributesManager customAttributesKeys];
        for (NSString *key in _capturedAttributesBeforeChange) {
          if ([customKeys containsObject:key]) {
            [textStorage addAttribute:key
                                value:_capturedAttributesBeforeChange[key]
                                range:restampRange];
          }
        }
      }

      // Clear after consuming
      _capturedAttributesBeforeChange = nil;
    }
    // Always try shifting dirty ranges (happens only with delta != 0).
    [attributesManager shiftDirtyRangesWithEditedRange:editedRange
                                        changeInLength:delta];

    // Add dirty ranges. We also add zero-length ranges because they are useful
    // for word modification-based changes.
    [attributesManager addDirtyRange:editedRange];
  }
}

// MARK: - Space under headings and lists (vendored, patch 0028)

// Whether the paragraph ends a block that gets space under it: a heading, or
// the last item in a run of list items. The note's last line never does.
static BOOL ParagraphEndsBlock(NSAttributedString *text, NSRange paragraph) {
  NSUInteger end = NSMaxRange(paragraph);
  if (paragraph.length == 0 ||
      ![[NSCharacterSet newlineCharacterSet]
          characterIsMember:[text.string characterAtIndex:end - 1]]) {
    return NO;
  }
  NSString * (^formatAt)(NSUInteger) = ^NSString *(NSUInteger index) {
    NSParagraphStyle *style = [text attribute:NSParagraphStyleAttributeName
                                      atIndex:index
                               effectiveRange:nil];
    return [TextListsUtils deepestListMarkerFormatInArray:style.textLists];
  };
  NSString *format = formatAt(paragraph.location);
  if ([TextListsUtils isListFormat:format]) {
    return end >= text.length || ![TextListsUtils isListFormat:formatAt(end)];
  }
  return [format hasPrefix:@"EnrichedH"];
}

- (BOOL)layoutManager:(NSLayoutManager *)layout
    shouldSetLineFragmentRect:(inout CGRect *)rect lineFragmentUsedRect:(inout CGRect *)used
    baselineOffset:(inout CGFloat *)baseline inTextContainer:(NSTextContainer *)container
    forGlyphRange:(NSRange)glyphs {
  return [CodePanel.shared layoutManager:layout shouldSetLineFragmentRect:rect
      lineFragmentUsedRect:used baselineOffset:baseline inTextContainer:container forGlyphRange:glyphs];
}

- (CGFloat)layoutManager:(NSLayoutManager *)layoutManager
    paragraphSpacingAfterGlyphAtIndex:(NSUInteger)glyphIndex
         withProposedLineFragmentRect:(CGRect)rect {
  if (_blockSpacing <= 0) {
    return 0;
  }
  NSTextStorage *text = textView.textStorage;
  NSUInteger index = [layoutManager characterIndexForGlyphAtIndex:glyphIndex];
  if (index >= text.length) {
    return 0;
  }
  NSRange paragraph =
      [text.string paragraphRangeForRange:NSMakeRange(index, 0)];
  return ParagraphEndsBlock(text, paragraph) ? _blockSpacing : 0;
}

- (CGRect)caretRect:(CGRect)rect withoutSpaceBelowAt:(NSUInteger)index {
  NSTextStorage *text = textView.textStorage;
  if (text.length && index <= text.length) {
    NSUInteger at = MIN(index, text.length - 1);
    if ([CodePanel contains:text at:at] &&
        !(index == text.length && [text.string characterAtIndex:at] == '\n')) {
      NSLayoutManager *layout = textView.layoutManager;
      NSUInteger glyph = [layout glyphIndexForCharacterAtIndex:at];
      CGRect line = [layout lineFragmentRectForGlyphAtIndex:glyph effectiveRange:nil];
      UIFont *font = [text attribute:NSFontAttributeName atIndex:at effectiveRange:nil];
      rect.origin.y = line.origin.y + textView.textContainerInset.top +
          [layout locationForGlyphAtIndex:glyph].y - font.ascender;
      rect.size.height = ceil(font.lineHeight);
      return rect;
    }
  }
  if (_blockSpacing <= 0 || index > text.length) {
    return rect;
  }
  NSRange paragraph =
      [text.string paragraphRangeForRange:NSMakeRange(index, 0)];
  if (!ParagraphEndsBlock(text, paragraph)) {
    return rect;
  }
  // The space is under the paragraph's last line only.
  NSLayoutManager *layoutManager = textView.layoutManager;
  NSUInteger lastGlyph =
      [layoutManager glyphIndexForCharacterAtIndex:NSMaxRange(paragraph) - 1];
  CGRect lastLine = [layoutManager lineFragmentRectForGlyphAtIndex:lastGlyph
                                                    effectiveRange:nil];
  CGFloat top = CGRectGetMinY(lastLine) + textView.textContainerInset.top;
  if (CGRectGetMidY(rect) > top) {
    CGFloat bottom = CGRectGetMaxY(lastLine) +
                     textView.textContainerInset.top - _blockSpacing;
    rect.size.height =
        MIN(CGRectGetHeight(rect), MAX(0, bottom - CGRectGetMinY(rect)));
  }
  return rect;
}

// Whether a list item gets space depends on the line after it, and only the
// edited paragraph is laid out again by itself. The debounced full relayout
// would catch up a moment later, which showed as a small jump.
- (void)relayoutParagraphsBefore:(NSArray<NSValue *> *)ranges {
  NSString *string = textView.textStorage.string;
  for (NSValue *value in ranges) {
    NSUInteger at = value.rangeValue.location;
    if (at > string.length) {
      continue;
    }
    NSUInteger start =
        [string paragraphRangeForRange:NSMakeRange(at, 0)].location;
    NSUInteger next = NSMaxRange([string paragraphRangeForRange:NSMakeRange(at, 0)]);
    if (next < string.length && [CodePanel contains:textView.textStorage at:next]) {
      [textView.layoutManager invalidateLayoutForCharacterRange:
          [string paragraphRangeForRange:NSMakeRange(next,0)] actualCharacterRange:nil];
    }
    if (start == 0 || (_blockSpacing <= 0 &&
        (start < 2 || ![CodePanel contains:textView.textStorage at:start-2]))) continue;
    NSRange before =
        [string paragraphRangeForRange:NSMakeRange(start - 1, 0)];
    [textView.layoutManager invalidateLayoutForCharacterRange:before
                                         actualCharacterRange:nil];
  }
}

// The same space for a height measured from the text alone, which is what sets
// how far the note scrolls.
- (NSAttributedString *)withBlockSpacing:(NSAttributedString *)text {
  if (_blockSpacing <= 0 || text.length == 0) {
    return text;
  }
  NSMutableAttributedString *spaced = [text mutableCopy];
  NSUInteger at = 0;
  while (at < text.length) {
    NSRange paragraph =
        [text.string paragraphRangeForRange:NSMakeRange(at, 0)];
    if (ParagraphEndsBlock(text, paragraph)) {
      NSMutableParagraphStyle *style =
          [[text attribute:NSParagraphStyleAttributeName
                   atIndex:paragraph.location
            effectiveRange:nil] mutableCopy];
      style.paragraphSpacing = _blockSpacing;
      [spaced addAttribute:NSParagraphStyleAttributeName
                     value:style
                     range:paragraph];
    }
    at = NSMaxRange(paragraph);
  }
  return [spaced copy];
}

// MARK: - Media attachments delegate

- (void)mediaAttachmentDidUpdate:(MediaAttachment *)attachment {
  [AttachmentLayoutUtils handleAttachmentUpdate:attachment
                                       textView:textView
                                  onLayoutBlock:^{
                                    [self layoutAttachments];
                                  }];
}

// MARK: - Image/GIF Overlay Management

- (void)layoutAttachments {
  _attachmentViews =
      [AttachmentLayoutUtils layoutAttachmentsInTextView:textView
                                                  config:config
                                           existingViews:_attachmentViews];
}
@end
