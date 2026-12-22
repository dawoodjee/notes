#import "LayoutManagerExtension.h"
#import "ColorExtension.h"
#import "interfaces/EnrichedViewHost.h"
#import "interfaces/MentionStyleProps.h"
#import "interfaces/StyleHeaders.h"
#import "utils/RangeUtils.h"
#import "utils/TextListsUtils.h"
#import "utils/WeakBox.h"
#import <objc/runtime.h>

// Vendored: one checkbox on its way between empty and filled. It asks for its
// own line to be redrawn each frame, and `drawCheckbox` reads how far along it
// is. Nothing runs, and nothing is redrawn, at any other time.
@interface TickAnimation : NSObject
@property(nonatomic, weak) NSLayoutManager *layoutManager;
@property(nonatomic) NSUInteger location;
@property(nonatomic) CFTimeInterval start;
@property(nonatomic, strong) CADisplayLink *link;
- (CGFloat)progress;
@end

static const CFTimeInterval kTickDuration = 0.18;
static void const *kTickKey = &kTickKey;

@implementation TickAnimation

- (CGFloat)progress {
  if (self.start == 0) {
    return 0;
  }
  CGFloat t = MIN(1, (CACurrentMediaTime() - self.start) / kTickDuration);
  return 1 - (1 - t) * (1 - t);
}

- (void)step {
  // The clock starts at the first frame, not at the tap: a tap can also open
  // the keyboard, and the animation must not be half over by the time that ends.
  if (self.start == 0) {
    self.start = CACurrentMediaTime();
  }
  NSLayoutManager *layoutManager = self.layoutManager;
  BOOL done = layoutManager == nil ||
              CACurrentMediaTime() - self.start >= kTickDuration;
  if (done) {
    [self.link invalidate];
    if (objc_getAssociatedObject(layoutManager, kTickKey) == self) {
      objc_setAssociatedObject(layoutManager, kTickKey, nil,
                               OBJC_ASSOCIATION_RETAIN_NONATOMIC);
    }
  }
  if (self.location < layoutManager.textStorage.length) {
    [layoutManager
        invalidateDisplayForCharacterRange:NSMakeRange(self.location, 1)];
  }
}

@end

@implementation NSLayoutManager (LayoutManagerExtension)

- (void)animateTickAtLocation:(NSUInteger)location {
  if (UIAccessibilityIsReduceMotionEnabled()) {
    return;
  }
  TickAnimation *previous = objc_getAssociatedObject(self, kTickKey);
  [previous.link invalidate];
  if (previous != nil && previous.location < self.textStorage.length) {
    [self invalidateDisplayForCharacterRange:NSMakeRange(previous.location, 1)];
  }

  TickAnimation *tick = [TickAnimation new];
  tick.layoutManager = self;
  tick.location = location;
  tick.link = [CADisplayLink displayLinkWithTarget:tick
                                          selector:@selector(step)];
  objc_setAssociatedObject(self, kTickKey, tick,
                           OBJC_ASSOCIATION_RETAIN_NONATOMIC);
  [tick.link addToRunLoop:NSRunLoop.mainRunLoop forMode:NSRunLoopCommonModes];
}

static void const *kInputKey = &kInputKey;

- (id)input {
  WeakBox *box = objc_getAssociatedObject(self, kInputKey);
  return box.value;
}

- (void)setInput:(id)value {
  WeakBox *box = [WeakBox new];
  box.value = value;
  objc_setAssociatedObject(self, kInputKey, box,
                           OBJC_ASSOCIATION_RETAIN_NONATOMIC);
}

static void const *kFindMatchKey = &kFindMatchKey;

- (NSRange)findMatchRange {
  NSValue *value = objc_getAssociatedObject(self, kFindMatchKey);
  return value ? value.rangeValue : NSMakeRange(NSNotFound, 0);
}

- (void)setFindMatchRange:(NSRange)range {
  NSRange old = self.findMatchRange;
  objc_setAssociatedObject(self, kFindMatchKey,
                           range.length > 0 ? [NSValue valueWithRange:range]
                                            : nil,
                           OBJC_ASSOCIATION_RETAIN_NONATOMIC);
  NSUInteger length = self.textStorage.length;
  for (NSValue *value in @[ [NSValue valueWithRange:old],
                            [NSValue valueWithRange:range] ]) {
    NSRange r = value.rangeValue;
    if (r.location != NSNotFound && r.length > 0 && r.location < length) {
      r.length = MIN(r.length, length - r.location);
      [self invalidateDisplayForCharacterRange:r];
    }
  }
}

+ (void)swizzle:(SEL)originalSelector with:(SEL)swizzledSelector {
  Class myClass = [NSLayoutManager class];
  Method originalMethod = class_getInstanceMethod(myClass, originalSelector);
  Method swizzledMethod = class_getInstanceMethod(myClass, swizzledSelector);
  if (class_addMethod(myClass, originalSelector,
                      method_getImplementation(swizzledMethod),
                      method_getTypeEncoding(swizzledMethod))) {
    class_replaceMethod(myClass, swizzledSelector,
                        method_getImplementation(originalMethod),
                        method_getTypeEncoding(originalMethod));
  } else {
    method_exchangeImplementations(originalMethod, swizzledMethod);
  }
}

// Vendored (patch 0025): the Find match, painted after the words are drawn:
// a solid yellow block over them, then the same glyphs drawn again inside it
// and recoloured to dark ink (source-in keeps each glyph's shape and swaps its
// colour), so it reads the same whatever colour the note's text is.
- (void)my_drawGlyphsForGlyphRange:(NSRange)glyphRange atPoint:(CGPoint)origin {
  [self my_drawGlyphsForGlyphRange:glyphRange atPoint:origin];

  NSRange match = self.findMatchRange;
  if (match.location == NSNotFound || self.input == nil ||
      NSMaxRange(match) > self.textStorage.length) {
    return;
  }
  NSRange matchGlyphs =
      NSIntersectionRange([self glyphRangeForCharacterRange:match
                                       actualCharacterRange:NULL],
                          glyphRange);
  CGContextRef context = UIGraphicsGetCurrentContext();
  if (matchGlyphs.length == 0 || context == NULL) {
    return;
  }
  NSTextContainer *container =
      [self textContainerForGlyphAtIndex:matchGlyphs.location
                          effectiveRange:NULL];
  if (container == nil) {
    return;
  }
  UIBezierPath *path = [UIBezierPath bezierPath];
  [self enumerateEnclosingRectsForGlyphRange:matchGlyphs
                    withinSelectedGlyphRange:NSMakeRange(NSNotFound, 0)
                             inTextContainer:container
                                  usingBlock:^(CGRect rect, BOOL *stop) {
                                    CGRect r = CGRectInset(
                                        CGRectOffset(rect, origin.x, origin.y),
                                        -2, 0);
                                    [path appendPath:[UIBezierPath
                                                         bezierPathWithRoundedRect:r
                                                                      cornerRadius:3]];
                                  }];
  if (path.isEmpty) {
    return;
  }
  CGContextSaveGState(context);
  [[UIColor colorWithRed:1.0 green:214 / 255.0 blue:10 / 255.0 alpha:1] setFill];
  [path fill];
  [path addClip];
  CGContextBeginTransparencyLayer(context, NULL);
  [self my_drawGlyphsForGlyphRange:matchGlyphs atPoint:origin];
  CGContextSetBlendMode(context, kCGBlendModeSourceIn);
  [[UIColor colorWithRed:29 / 255.0 green:29 / 255.0 blue:31 / 255.0 alpha:1]
      setFill];
  CGContextFillRect(context, path.bounds);
  CGContextEndTransparencyLayer(context);
  CGContextRestoreGState(context);
}

+ (void)load {
  static dispatch_once_t onceToken;
  dispatch_once(&onceToken, ^{
    [self swizzle:@selector(drawGlyphsForGlyphRange:atPoint:)
             with:@selector(my_drawGlyphsForGlyphRange:atPoint:)];
    Class myClass = [NSLayoutManager class];
    SEL originalSelector = @selector(drawBackgroundForGlyphRange:atPoint:);
    SEL swizzledSelector = @selector(my_drawBackgroundForGlyphRange:atPoint:);
    Method originalMethod = class_getInstanceMethod(myClass, originalSelector);
    Method swizzledMethod = class_getInstanceMethod(myClass, swizzledSelector);

    BOOL didAddMethod = class_addMethod(
        myClass, originalSelector, method_getImplementation(swizzledMethod),
        method_getTypeEncoding(swizzledMethod));

    if (didAddMethod) {
      class_replaceMethod(myClass, swizzledSelector,
                          method_getImplementation(originalMethod),
                          method_getTypeEncoding(originalMethod));
    } else {
      method_exchangeImplementations(originalMethod, swizzledMethod);
    }
  });
}

- (void)my_drawBackgroundForGlyphRange:(NSRange)glyphRange
                               atPoint:(CGPoint)origin {
  [self my_drawBackgroundForGlyphRange:glyphRange atPoint:origin];

  id<EnrichedViewHost> host = self.input;
  if (host == nullptr) {
    return;
  }

  NSRange visibleCharRange = [self characterRangeForGlyphRange:glyphRange
                                              actualGlyphRange:NULL];

  [self drawBlockQuotes:host origin:origin visibleCharRange:visibleCharRange];
  [self drawLists:host origin:origin visibleCharRange:visibleCharRange];
  [self drawCodeBlocks:host origin:origin visibleCharRange:visibleCharRange];
  [self drawMentionBackgrounds:host
                        origin:origin
              visibleCharRange:visibleCharRange];
}

- (void)drawMentionBackgrounds:(id<EnrichedViewHost>)host
                        origin:(CGPoint)origin
              visibleCharRange:(NSRange)visibleCharRange {
  NSTextStorage *textStorage = host.textView.textStorage;
  NSRange wholeText = NSMakeRange(0, textStorage.length);
  NSMutableArray<NSValue *> *ranges = [[NSMutableArray alloc] init];
  [textStorage enumerateAttribute:@"EnrichedMention"
                          inRange:visibleCharRange
                          options:0
                       usingBlock:^(id _Nullable value, NSRange range,
                                    BOOL *_Nonnull stop) {
                         if (value == nullptr || range.length == 0) {
                           return;
                         }
                         NSRange fullRange;
                         [textStorage attribute:@"EnrichedMention"
                                           atIndex:range.location
                             longestEffectiveRange:&fullRange
                                           inRange:wholeText];
                         [ranges addObject:[NSValue valueWithRange:fullRange]];
                       }];

  for (NSValue *rangeValue in ranges) {
    NSRange range = [rangeValue rangeValue];
    UIColor *bgColor =
        [textStorage attribute:[MentionStyle getBackgroundAttributeName]
                       atIndex:range.location
                effectiveRange:nullptr];
    if (bgColor == nullptr || CGColorGetAlpha(bgColor.CGColor) == 0) {
      continue;
    }
    MentionParams *params = [textStorage attribute:@"EnrichedMention"
                                           atIndex:range.location
                                    effectiveRange:nullptr];
    MentionStyleProps *props =
        [host.config mentionStylePropsForIndicator:params.indicator];
    UIFont *font = [textStorage attribute:NSFontAttributeName
                                  atIndex:range.location
                           effectiveRange:nullptr];
    [bgColor setFill];

    NSMutableArray<NSValue *> *lineRects = [[NSMutableArray alloc] init];
    NSArray *nonNewlineRanges = [RangeUtils getNonNewlineRangesIn:host.textView
                                                            range:range];
    for (NSValue *subRangeValue in nonNewlineRanges) {
      NSRange glyphRange =
          [self glyphRangeForCharacterRange:[subRangeValue rangeValue]
                       actualCharacterRange:nullptr];
      [self
          enumerateLineFragmentsForGlyphRange:glyphRange
                                   usingBlock:^(CGRect rect, CGRect usedRect,
                                                NSTextContainer *container,
                                                NSRange lineGlyphRange,
                                                BOOL *stop) {
                                     NSRange lineRange = NSIntersectionRange(
                                         lineGlyphRange, glyphRange);
                                     // trailing whitespace at a soft wrap
                                     // would get a background with nothing
                                     // after it, so trim it off
                                     if (NSMaxRange(lineRange) <
                                         NSMaxRange(glyphRange)) {
                                       lineRange = [self
                                           trimTrailingWhitespaceFromGlyphRange:
                                               lineRange
                                                                    textStorage:
                                                                        textStorage];
                                     }
                                     if (lineRange.length == 0) {
                                       return;
                                     }
                                     CGRect lineRect = [self
                                         boundingRectForGlyphRange:lineRange
                                                   inTextContainer:container];
                                     [lineRects
                                         addObject:[NSValue valueWithCGRect:
                                                                lineRect]];
                                   }];
    }

    // only the mention's start and end get rounded, so a wrapped mention
    // still has 4 rounded corners in total
    for (NSUInteger i = 0; i < lineRects.count; i++) {
      CGRect bgRect = [self getTextAlignedUsedRect:[lineRects[i] CGRectValue]
                                              font:font];
      bgRect.origin.x += origin.x;
      bgRect.origin.y += origin.y;

      if (props.borderRadius <= 0) {
        [[UIBezierPath bezierPathWithRect:bgRect] fill];
        continue;
      }

      UIRectCorner corners = 0;
      if (i == 0) {
        corners = UIRectCornerTopLeft | UIRectCornerBottomLeft;
      }
      if (i == lineRects.count - 1) {
        corners |= UIRectCornerTopRight | UIRectCornerBottomRight;
      }

      CGFloat radius = MIN(props.borderRadius, bgRect.size.height / 2);
      [[UIBezierPath bezierPathWithRoundedRect:bgRect
                             byRoundingCorners:corners
                                   cornerRadii:CGSizeMake(radius, radius)]
          fill];
    }
  }
}

- (void)drawCodeBlocks:(id<EnrichedViewHost>)host
                origin:(CGPoint)origin
      visibleCharRange:(NSRange)visibleCharRange {
  CodeBlockStyle *codeBlockStyle = host.stylesDict[@([CodeBlockStyle getType])];
  if (codeBlockStyle == nullptr) {
    return;
  }

  NSArray<StylePair *> *allCodeBlocks = [codeBlockStyle all:visibleCharRange];
  NSArray<StylePair *> *mergedCodeBlocks =
      [self mergeContiguousStylePairs:allCodeBlocks];
  UIColor *bgColor = [[host.config codeBlockBgColor] colorWithResolvedAlpha];
  CGFloat radius = [host.config codeBlockBorderRadius];
  [bgColor setFill];

  for (StylePair *pair in mergedCodeBlocks) {
    NSRange blockCharacterRange = [pair.rangeValue rangeValue];
    if (blockCharacterRange.length == 0)
      continue;

    NSArray *paragraphs =
        [RangeUtils getSeparateParagraphsRangesIn:host.textView
                                            range:blockCharacterRange];
    if (paragraphs.count == 0)
      continue;

    NSRange firstParagraphRange =
        [((NSValue *)[paragraphs firstObject]) rangeValue];
    NSRange lastParagraphRange =
        [((NSValue *)[paragraphs lastObject]) rangeValue];

    for (NSValue *paragraphValue in paragraphs) {
      NSRange paragraphCharacterRange = [paragraphValue rangeValue];

      BOOL isFirstParagraph =
          NSEqualRanges(paragraphCharacterRange, firstParagraphRange);
      BOOL isLastParagraph =
          NSEqualRanges(paragraphCharacterRange, lastParagraphRange);

      NSRange paragraphGlyphRange =
          [self glyphRangeForCharacterRange:paragraphCharacterRange
                       actualCharacterRange:NULL];

      __block BOOL isFirstLineOfParagraph = YES;

      [self
          enumerateLineFragmentsForGlyphRange:paragraphGlyphRange
                                   usingBlock:^(
                                       CGRect rect, CGRect usedRect,
                                       NSTextContainer *_Nonnull textContainer,
                                       NSRange glyphRange,
                                       BOOL *_Nonnull stop) {
                                     CGRect lineBgRect = rect;
                                     lineBgRect.origin.x = origin.x;
                                     lineBgRect.origin.y += origin.y;
                                     lineBgRect.size.width =
                                         textContainer.size.width;

                                     UIRectCorner cornersForThisLine = 0;

                                     if (isFirstParagraph &&
                                         isFirstLineOfParagraph) {
                                       cornersForThisLine =
                                           UIRectCornerTopLeft |
                                           UIRectCornerTopRight;
                                     }

                                     BOOL isLastLineOfParagraph =
                                         (NSMaxRange(glyphRange) >=
                                          NSMaxRange(paragraphGlyphRange));

                                     if (isLastParagraph &&
                                         isLastLineOfParagraph) {
                                       cornersForThisLine =
                                           cornersForThisLine |
                                           UIRectCornerBottomLeft |
                                           UIRectCornerBottomRight;
                                     }

                                     UIBezierPath *path = [UIBezierPath
                                         bezierPathWithRoundedRect:lineBgRect
                                                 byRoundingCorners:
                                                     cornersForThisLine
                                                       cornerRadii:CGSizeMake(
                                                                       radius,
                                                                       radius)];
                                     [path fill];

                                     isFirstLineOfParagraph = NO;
                                   }];
    }
  }
}

- (NSArray<StylePair *> *)mergeContiguousStylePairs:
    (NSArray<StylePair *> *)pairs {
  if (pairs.count == 0) {
    return @[];
  }

  NSMutableArray<StylePair *> *mergedPairs = [[NSMutableArray alloc] init];
  StylePair *currentPair = pairs[0];
  NSRange currentRange = [currentPair.rangeValue rangeValue];
  for (NSUInteger i = 1; i < pairs.count; i++) {
    StylePair *nextPair = pairs[i];
    NSRange nextRange = [nextPair.rangeValue rangeValue];

    // The Gap Check:
    // NSMaxRange(currentRange) is where the current block ends.
    // nextRange.location is where the next block starts.
    if (NSMaxRange(currentRange) == nextRange.location) {
      // They touch perfectly (no gap). Merge them.
      currentRange.length += nextRange.length;
    } else {
      // There is a gap (indices don't match).
      // 1. Save the finished block.
      StylePair *mergedPair = [[StylePair alloc] init];
      mergedPair.rangeValue = [NSValue valueWithRange:currentRange];
      mergedPair.styleValue = currentPair.styleValue;
      [mergedPairs addObject:mergedPair];

      // 2. Start a brand new block.
      currentPair = nextPair;
      currentRange = nextRange;
    }
  }

  // Add the final block
  StylePair *lastPair = [[StylePair alloc] init];
  lastPair.rangeValue = [NSValue valueWithRange:currentRange];
  lastPair.styleValue = currentPair.styleValue;
  [mergedPairs addObject:lastPair];

  return mergedPairs;
}

- (void)drawBlockQuotes:(id<EnrichedViewHost>)host
                 origin:(CGPoint)origin
       visibleCharRange:(NSRange)visibleCharRange {
  BlockQuoteStyle *bqStyle = host.stylesDict[@([BlockQuoteStyle getType])];
  if (bqStyle == nullptr) {
    return;
  }

  NSArray *allBlockquotes = [bqStyle all:visibleCharRange];

  for (StylePair *pair in allBlockquotes) {
    NSRange paragraphRange = [host.textView.textStorage.string
        paragraphRangeForRange:[pair.rangeValue rangeValue]];
    NSRange paragraphGlyphRange =
        [self glyphRangeForCharacterRange:paragraphRange
                     actualCharacterRange:nullptr];
    [self
        enumerateLineFragmentsForGlyphRange:paragraphGlyphRange
                                 usingBlock:^(
                                     CGRect rect, CGRect usedRect,
                                     NSTextContainer *_Nonnull textContainer,
                                     NSRange glyphRange, BOOL *_Nonnull stop) {
                                   CGFloat paddingLeft = origin.x;
                                   CGFloat paddingTop = origin.y;
                                   CGFloat x = paddingLeft;
                                   CGFloat y = paddingTop + rect.origin.y;
                                   CGFloat width =
                                       [host.config blockquoteBorderWidth];
                                   CGFloat height = rect.size.height;

                                   CGRect lineRect =
                                       CGRectMake(x, y, width, height);
                                   [[host.config blockquoteBorderColor]
                                       setFill];
                                   UIRectFill(lineRect);
                                 }];
  }
}

- (void)drawLists:(id<EnrichedViewHost>)host
              origin:(CGPoint)origin
    visibleCharRange:(NSRange)visibleCharRange {
  UnorderedListStyle *ulStyle =
      host.stylesDict[@([UnorderedListStyle getType])];
  OrderedListStyle *olStyle = host.stylesDict[@([OrderedListStyle getType])];
  CheckboxListStyle *cbStyle = host.stylesDict[@([CheckboxListStyle getType])];
  DashedListStyle *dlStyle = host.stylesDict[@([DashedListStyle getType])];

  NSMutableArray *allLists = [[NSMutableArray alloc] init];

  if (dlStyle != nullptr) {
    [allLists addObjectsFromArray:[dlStyle all:visibleCharRange]];
  }

  if (ulStyle != nullptr) {
    [allLists addObjectsFromArray:[ulStyle all:visibleCharRange]];
  }
  if (olStyle != nullptr) {
    [allLists addObjectsFromArray:[olStyle all:visibleCharRange]];
  }
  if (cbStyle != nullptr) {
    [allLists addObjectsFromArray:[cbStyle all:visibleCharRange]];
  }

  for (StylePair *pair in allLists) {
    NSParagraphStyle *pStyle = (NSParagraphStyle *)pair.styleValue;
    NSDictionary *markerAttributes = @{
      NSFontAttributeName : [host.config orderedListMarkerFont],
      NSForegroundColorAttributeName : [host.config orderedListMarkerColor]
    };
    CGFloat indent = pStyle.firstLineHeadIndent;
    UIFont *referenceFont = [host.config primaryFont];

    NSArray *paragraphs =
        [RangeUtils getSeparateParagraphsRangesIn:host.textView
                                            range:[pair.rangeValue rangeValue]];

    for (NSValue *paragraph in paragraphs) {
      NSRange paragraphGlyphRange =
          [self glyphRangeForCharacterRange:[paragraph rangeValue]
                       actualCharacterRange:nullptr];

      [self
          enumerateLineFragmentsForGlyphRange:paragraphGlyphRange
                                   usingBlock:^(CGRect rect, CGRect usedRect,
                                                NSTextContainer *container,
                                                NSRange lineGlyphRange,
                                                BOOL *stop) {
                                     NSUInteger charIdx =
                                         [self characterIndexForGlyphAtIndex:
                                                   lineGlyphRange.location];
                                     CGRect textUsedRect = [self
                                         getTextAlignedUsedRect:usedRect
                                                           font:referenceFont];

                                     NSString *markerFormat = [TextListsUtils
                                         deepestListMarkerFormatInArray:
                                             pStyle.textLists];

                                     if ([markerFormat
                                             isEqualToString:
                                                 @"EnrichedOrderedList"]) {
                                       CGPoint glyphLocation =
                                           [self locationForGlyphAtIndex:
                                                     lineGlyphRange.location];
                                       CGFloat absoluteBaselineY =
                                           origin.y + rect.origin.y +
                                           glyphLocation.y;
                                       NSString *marker = [self
                                           getDecimalMarkerForList:host
                                                         charIndex:charIdx];

                                       [self drawDecimal:host
                                                     marker:marker
                                           markerAttributes:markerAttributes
                                                     origin:origin
                                                  baselineY:absoluteBaselineY
                                                     indent:indent];
                                     } else if ([markerFormat
                                                    isEqualToString:
                                                        @"EnrichedUnordered"
                                                        @"Lis"
                                                        @"t"]) {
                                       [self drawBullet:host
                                                 origin:origin
                                               usedRect:textUsedRect
                                                 indent:indent];

                                     } else if ([markerFormat
                                                    isEqualToString:
                                                        @"EnrichedDashedList"]) {
                                       [self drawDash:host
                                               origin:origin
                                             usedRect:textUsedRect
                                               indent:indent];

                                     } else if ([markerFormat
                                                    hasPrefix:@"EnrichedChe"
                                                              @"ckbox"]) {
                                       [self drawCheckbox:host
                                             markerFormat:markerFormat
                                                charIndex:charIdx
                                                   origin:origin
                                                 usedRect:textUsedRect
                                                   indent:indent];
                                     }
                                     // only first line of a list gets its
                                     // marker drawn
                                     *stop = YES;
                                   }];
    }
  }
}

// Returns the markerFormat strings of chain, excluding the last (own) entry -
// i.e. the lineage of ancestor list types this paragraph is nested under.
- (NSArray<NSString *> *)ancestorFormatsForChain:
    (NSArray<NSTextList *> *)chain {
  NSMutableArray<NSString *> *formats =
      [NSMutableArray arrayWithCapacity:MAX(0, (NSInteger)chain.count - 1)];
  for (NSUInteger i = 0; i + 1 < chain.count; i++) {
    [formats addObject:chain[i].markerFormat];
  }
  return formats;
}

- (NSString *)getDecimalMarkerForList:(id<EnrichedViewHost>)host
                            charIndex:(NSUInteger)index {
  NSString *fullText = host.textView.textStorage.string;
  NSInteger itemNumber = 1;

  NSRange currentParagraph =
      [fullText paragraphRangeForRange:NSMakeRange(index, 0)];

  NSParagraphStyle *currentPStyle =
      [host.textView.textStorage attribute:NSParagraphStyleAttributeName
                                   atIndex:currentParagraph.location
                            effectiveRange:NULL];
  NSArray<NSTextList *> *currentChain =
      [TextListsUtils listChainInArray:currentPStyle.textLists];
  NSInteger currentDepth = currentChain.count;
  NSArray<NSString *> *currentAncestorFormats =
      [self ancestorFormatsForChain:currentChain];

  if (currentParagraph.location > 0) {
    OrderedListStyle *olStyle = host.stylesDict[@([OrderedListStyle getType])];

    NSInteger prevParagraphsCount = 0;
    NSInteger recentParagraphLocation =
        [fullText paragraphRangeForRange:NSMakeRange(
                                             currentParagraph.location - 1, 0)]
            .location;

    // seek for previous items nested under the same ancestor lineage; a
    // shallower paragraph (or same-depth one from a different lineage) ends
    // this run
    while (true) {
      NSParagraphStyle *pStyle =
          [host.textView.textStorage attribute:NSParagraphStyleAttributeName
                                       atIndex:recentParagraphLocation
                                effectiveRange:NULL];
      NSArray<NSTextList *> *chain =
          [TextListsUtils listChainInArray:pStyle.textLists];
      NSInteger depth = chain.count;

      if (depth < currentDepth) {
        break;
      }

      if (depth == currentDepth) {
        NSArray<NSString *> *ancestorFormats =
            [self ancestorFormatsForChain:chain];
        BOOL sameLineage =
            [ancestorFormats isEqualToArray:currentAncestorFormats];
        if (sameLineage &&
            [olStyle detect:NSMakeRange(recentParagraphLocation, 0)]) {
          prevParagraphsCount += 1;
        } else {
          break;
        }
      }
      // depth > currentDepth: a nested descendant of an earlier sibling,
      // we continue the search

      if (recentParagraphLocation > 0) {
        recentParagraphLocation =
            [fullText
                paragraphRangeForRange:NSMakeRange(recentParagraphLocation - 1,
                                                   0)]
                .location;
      } else {
        break;
      }
    }

    itemNumber = prevParagraphsCount + 1;
  }

  return [NSString stringWithFormat:@"%ld.", (long)(itemNumber)];
}

// Drops whitespace glyphs from the end of a glyph range, used so a mention
// background that wraps doesn't extend past its last visible character.
- (NSRange)trimTrailingWhitespaceFromGlyphRange:(NSRange)glyphRange
                                    textStorage:(NSTextStorage *)textStorage {
  NSCharacterSet *whitespace = [NSCharacterSet whitespaceCharacterSet];
  while (glyphRange.length > 0) {
    NSUInteger charIndex =
        [self characterIndexForGlyphAtIndex:NSMaxRange(glyphRange) - 1];
    if (charIndex >= textStorage.length ||
        ![whitespace characterIsMember:[textStorage.string
                                           characterAtIndex:charIndex]]) {
      break;
    }
    glyphRange.length--;
  }
  return glyphRange;
}

// Returns a usedRect adjusted to cover only the text portion of the line.
// When minimumLineHeight expands the line box, extra space is added at the top
// and text stays at the bottom. This strips that padding so markers align with
// the text, not the full line box.
- (CGRect)getTextAlignedUsedRect:(CGRect)usedRect font:(UIFont *)font {
  if (font && usedRect.size.height > font.lineHeight) {
    CGFloat extraSpace = usedRect.size.height - font.lineHeight;
    usedRect.origin.y += extraSpace;
    usedRect.size.height = font.lineHeight;
  }
  return usedRect;
}

- (void)drawCheckbox:(id<EnrichedViewHost>)host
        markerFormat:(NSString *)markerFormat
           charIndex:(NSUInteger)charIndex
              origin:(CGPoint)origin
            usedRect:(CGRect)usedRect
              indent:(CGFloat)indent {
  BOOL isChecked = [markerFormat isEqualToString:@"EnrichedCheckbox1"];

  CGFloat gapWidth = [host.config checkboxListGapWidth];
  CGFloat configuredBoxSize = [host.config checkboxListBoxSize];

  CGFloat boxSize = MIN(configuredBoxSize, usedRect.size.height);
  CGFloat centerY = CGRectGetMidY(usedRect) + origin.y;
  CGFloat boxX = origin.x + indent - gapWidth - boxSize;
  CGFloat boxY = centerY - boxSize / 2.0;

  CGRect box = CGRectMake(boxX, boxY, boxSize, boxSize);

  TickAnimation *tick = objc_getAssociatedObject(self, kTickKey);
  if (tick != nil && tick.location == charIndex) {
    CGFloat progress = [tick progress];
    CGFloat fill = isChecked ? progress : 1 - progress;
    CGFloat inset = boxSize * 0.3 * (1 - fill);
    [host.config.checkboxUncheckedImage drawInRect:box];
    [host.config.checkboxCheckedImage drawInRect:CGRectInset(box, inset, inset)
                                       blendMode:kCGBlendModeNormal
                                           alpha:fill];
    return;
  }

  [(isChecked ? host.config.checkboxCheckedImage
              : host.config.checkboxUncheckedImage) drawInRect:box];
}

- (void)drawBullet:(id<EnrichedViewHost>)host
            origin:(CGPoint)origin
          usedRect:(CGRect)usedRect
            indent:(CGFloat)indent {
  CGFloat gapWidth = [host.config unorderedListGapWidth];
  CGFloat bulletSize = [host.config unorderedListBulletSize];
  CGFloat bulletX = origin.x + indent - gapWidth - bulletSize / 2;
  CGFloat centerY = CGRectGetMidY(usedRect) + origin.y;

  CGContextRef context = UIGraphicsGetCurrentContext();
  CGContextSaveGState(context);
  {
    [[host.config unorderedListBulletColor] setFill];
    CGContextAddArc(context, bulletX, centerY, bulletSize / 2, 0, 2 * M_PI,
                    YES);
    CGContextFillPath(context);
  }
  CGContextRestoreGState(context);
}

// Vendored: the dashed list's marker. A bar 1.5x the bullet's width with the
// bullet's centre, so mixed lists share one marker line.
- (void)drawDash:(id<EnrichedViewHost>)host
          origin:(CGPoint)origin
        usedRect:(CGRect)usedRect
          indent:(CGFloat)indent {
  CGFloat gapWidth = [host.config unorderedListGapWidth];
  CGFloat bulletSize = [host.config unorderedListBulletSize];
  CGFloat width = bulletSize * 1.5;
  CGFloat height = MAX(1.5, bulletSize * 0.2);
  CGFloat centerX = origin.x + indent - gapWidth;
  CGFloat centerY = CGRectGetMidY(usedRect) + origin.y;

  CGContextRef context = UIGraphicsGetCurrentContext();
  CGContextSaveGState(context);
  {
    [[host.config unorderedListBulletColor] setFill];
    UIBezierPath *bar = [UIBezierPath
        bezierPathWithRoundedRect:CGRectMake(centerX - width / 2,
                                             centerY - height / 2, width,
                                             height)
                     cornerRadius:height / 2];
    [bar fill];
  }
  CGContextRestoreGState(context);
}

- (void)drawDecimal:(id<EnrichedViewHost>)host
              marker:(NSString *)marker
    markerAttributes:(NSDictionary *)markerAttributes
              origin:(CGPoint)origin
           baselineY:(CGFloat)baselineY
              indent:(CGFloat)indent {
  CGFloat gapWidth = [host.config orderedListGapWidth];
  CGSize markerSize = [marker sizeWithAttributes:markerAttributes];
  // Vendored: one digit is centred on the line the other markers share. Longer
  // numbers keep that right edge and grow to the left, up to 12pt past the
  // margin, so the text never moves.
  CGFloat center = indent - gapWidth;
  CGFloat oneDigit = [@"0." sizeWithAttributes:markerAttributes].width;
  CGFloat markerX =
      origin.x + MAX(center + oneDigit / 2 - markerSize.width, -12);
  UIFont *markerFont = markerAttributes[NSFontAttributeName];

  // drawAtPoint draws from the top-left bounding box of the string.
  // (baselineY - ascender) exactly pinpoints the top edge of the text
  CGFloat markerY = baselineY - markerFont.ascender;

  [marker drawAtPoint:CGPointMake(markerX, markerY)
       withAttributes:markerAttributes];
}

@end
