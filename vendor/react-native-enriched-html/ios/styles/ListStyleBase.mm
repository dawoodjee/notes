#import "EnrichedTextInputView.h"
#import "interfaces/StyleHeaders.h"
#import "utils/RangeUtils.h"
#import "utils/TextListsUtils.h"

// Vendored (patch 0012): the deepest a list may start
static const NSUInteger kMaxListIndent = 8;

@implementation ListStyleBase

- (NSArray<NSTextList *> *)textListsByAddingValue:(NSString *)value
                                          toArray:
                                              (NSArray<NSTextList *> *)existing
                                      withNesting:(BOOL)withNesting {
  NSString *deepestFormat =
      [TextListsUtils deepestListMarkerFormatInArray:existing];

  if (!withNesting && [deepestFormat isEqualToString:value]) {
    return existing;
  }

  NSString *markerPrefix = [self getMarkerPrefix];
  if (!withNesting && markerPrefix != nil && deepestFormat != nil &&
      [deepestFormat hasPrefix:markerPrefix]) {
    return [TextListsUtils textListsByReplacingDeepestChainEntry:value
                                                         toArray:existing];
  }

  return [TextListsUtils textListsByAppendingToChain:value toArray:existing];
}

- (BOOL)styleCondition:(id)value range:(NSRange)range {
  NSParagraphStyle *pStyle = (NSParagraphStyle *)value;
  if (pStyle == nil) {
    return NO;
  }

  // check the deepest textLists marker - the nested list leaf
  NSString *ownFormat =
      [TextListsUtils deepestListMarkerFormatInArray:pStyle.textLists];
  if (ownFormat == nil) {
    return false;
  }

  NSString *markerPrefix = [self getMarkerPrefix];

  if (markerPrefix != nil) {
    return [ownFormat hasPrefix:[self getMarkerPrefix]];
  } else {
    return [ownFormat isEqualToString:[self getValue]];
  }
}

- (BOOL)isList {
  return YES;
}

- (void)add:(NSRange)range
         withValue:(NSString *)value
        withTyping:(BOOL)withTyping
    withDirtyRange:(BOOL)withDirtyRange {
  [self add:range
           withValue:value
         withNesting:NO
          withTyping:withTyping
      withDirtyRange:withDirtyRange];
}

- (void)add:(NSRange)range
         withValue:(NSString *)value
       withNesting:(BOOL)withNesting
        withTyping:(BOOL)withTyping
    withDirtyRange:(BOOL)withDirtyRange {
  NSRange actualRange = [self actualUsedRange:range];

  [self.host.textView.textStorage
      enumerateAttribute:NSParagraphStyleAttributeName
                 inRange:actualRange
                 options:0
              usingBlock:^(id _Nullable existingValue, NSRange subRange,
                           BOOL *_Nonnull stop) {
                NSParagraphStyle *currentStyle =
                    (NSParagraphStyle *)existingValue;
                if (currentStyle == nil)
                  return;

                NSArray<NSTextList *> *updatedTextLists =
                    [self textListsByAddingValue:value
                                         toArray:currentStyle.textLists
                                     withNesting:withNesting];
                if (updatedTextLists == currentStyle.textLists) {
                  return;
                }

                NSMutableParagraphStyle *pStyle = [currentStyle mutableCopy];
                pStyle.textLists = updatedTextLists;
                [self.host.textView.textStorage
                    addAttribute:NSParagraphStyleAttributeName
                           value:pStyle
                           range:subRange];
              }];

  if (withTyping) {
    [self addTypingWithValue:value withNesting:withNesting];
  }

  // Notify attributes manager of styling to be re-done if needed.
  if (withDirtyRange) {
    [self.host.attributesManager addDirtyRange:actualRange];
  }
}

- (void)toggle:(NSRange)range withConflictReplaced:(BOOL)conflictReplaced {
  // during the toggle, a conflicting style (a different list)
  // might have been removed. If so, we just add a new value to
  // the textLists. Otherwise we follow the base flow
  if (!conflictReplaced) {
    [self toggle:range];
    return;
  }
  [self add:[self actualUsedRange:range]
           withValue:[self getValue]
         withNesting:YES
          withTyping:YES
      withDirtyRange:YES];
}

- (void)remove:(NSRange)range withDirtyRange:(BOOL)withDirtyRange {
  NSRange actualRange = [self actualUsedRange:range];

  [self.host.textView.textStorage
      enumerateAttribute:NSParagraphStyleAttributeName
                 inRange:actualRange
                 options:0
              usingBlock:^(id _Nullable existingValue, NSRange subRange,
                           BOOL *_Nonnull stop) {
                NSMutableParagraphStyle *pStyle =
                    [(NSParagraphStyle *)existingValue mutableCopy];
                if (pStyle == nullptr)
                  return;
                pStyle.textLists = [TextListsUtils
                    textListsByRemovingDeepestChainEntry:pStyle.textLists];
                [self.host.textView.textStorage
                    addAttribute:NSParagraphStyleAttributeName
                           value:pStyle
                           range:subRange];
              }];
  [self removeTyping];

  // Notify attributes manager of styling to be re-done if needed.
  if (withDirtyRange) {
    [self.host.attributesManager addDirtyRange:actualRange];
  }
}

- (void)addTypingWithValue:(NSString *)value {
  [self addTypingWithValue:value withNesting:NO];
}

- (void)addTypingWithValue:(NSString *)value withNesting:(BOOL)withNesting {
  NSMutableDictionary *newTypingAttrs =
      [self.host.textView.typingAttributes mutableCopy];

  NSParagraphStyle *currentStyle =
      newTypingAttrs[NSParagraphStyleAttributeName];
  if (currentStyle == nil)
    return;

  NSArray<NSTextList *> *updatedTextLists =
      [self textListsByAddingValue:value
                           toArray:currentStyle.textLists
                       withNesting:withNesting];
  if (updatedTextLists == currentStyle.textLists) {
    return;
  }

  NSMutableParagraphStyle *pStyle = [currentStyle mutableCopy];
  pStyle.textLists = updatedTextLists;
  newTypingAttrs[NSParagraphStyleAttributeName] = pStyle;
  self.host.textView.typingAttributes = newTypingAttrs;
}

- (void)removeTyping {
  NSMutableDictionary *newTypingAttrs =
      [self.host.textView.typingAttributes mutableCopy];
  NSMutableParagraphStyle *pStyle =
      [newTypingAttrs[NSParagraphStyleAttributeName] mutableCopy];
  if (pStyle == nil)
    return;
  pStyle.textLists =
      [TextListsUtils textListsByRemovingDeepestChainEntry:pStyle.textLists];
  newTypingAttrs[NSParagraphStyleAttributeName] = pStyle;
  self.host.textView.typingAttributes = newTypingAttrs;
}

- (void)reapplyFromStylePair:(StylePair *)pair {
  NSRange range = [pair.rangeValue rangeValue];
  [self add:range withTyping:NO withDirtyRange:NO];
  // restore nested list metadata
  [self restoreListChainFromStylePair:pair range:range];
}

- (CGFloat)cumulativeHeadIndentForChain:(NSArray<NSTextList *> *)chain {
  CGFloat total = 0;
  for (NSTextList *entry in chain) {
    NSString *format = entry.markerFormat;
    if ([format isEqualToString:@"EnrichedUnorderedList"] ||
        [format isEqualToString:@"EnrichedDashedList"]) {
      total += [self.host.config unorderedListMarginLeft] +
               [self.host.config unorderedListGapWidth];
    } else if ([format isEqualToString:@"EnrichedOrderedList"]) {
      total += [self.host.config orderedListMarginLeft] +
               [self.host.config orderedListGapWidth];
    } else if ([format hasPrefix:@"EnrichedCheckbox"]) {
      total += [self.host.config checkboxListMarginLeft] +
               [self.host.config checkboxListGapWidth] +
               [self.host.config checkboxListBoxSize];
    }
  }
  return total;
}

- (NSArray<NSTextList *> *)textListsAtParagraphRange:(NSRange)paragraphRange {
  NSParagraphStyle *pStyle;
  if (paragraphRange.length == 0) {
    pStyle = self.host.textView.typingAttributes[NSParagraphStyleAttributeName];
  } else {
    pStyle =
        [self.host.textView.textStorage attribute:NSParagraphStyleAttributeName
                                          atIndex:paragraphRange.location
                                   effectiveRange:NULL];
  }
  return pStyle.textLists;
}

- (void)modifyListNestingInRange:(NSRange)range
                      increasing:(BOOL)increasingNesting {
  NSRange actualRange = [self actualUsedRange:range];
  NSMutableArray<NSValue *> *paragraphRanges =
      [[RangeUtils getSeparateParagraphsRangesIn:self.host.textView
                                           range:actualRange] mutableCopy];
  NSUInteger ownCount = paragraphRanges.count;
  [paragraphRanges
      addObjectsFromArray:[self subItemRangesAfterParagraph:paragraphRanges
                                                                .lastObject]];

  BOOL moved = NO;
  for (NSUInteger index = 0; index < paragraphRanges.count; index++) {
    // Vendored (patch 0012): sub-items move with their parent, or not at all
    if (index >= ownCount && !moved) {
      break;
    }
    moved = NO;

    NSRange paragraphRange = [paragraphRanges[index] rangeValue];
    NSArray<NSTextList *> *chain = [TextListsUtils
        listChainInArray:[self textListsAtParagraphRange:paragraphRange]];
    if (![TextListsUtils isListFormat:chain.lastObject.markerFormat]) {
      continue;
    }
    NSUInteger currentDepth = chain.count;
    NSArray<NSTextList *> *ancestors;

    if (increasingNesting) {
      if (currentDepth > kMaxListIndent) {
        continue;
      }

      // we look at the line before, to inherit the parent list's textLists
      NSArray<NSTextList *> *prevChain = @[];
      if (paragraphRange.location > 0) {
        NSRange prevRange = [self.host.textView.textStorage.string
            paragraphRangeForRange:NSMakeRange(paragraphRange.location - 1, 0)];
        prevChain = [TextListsUtils
            listChainInArray:[self textListsAtParagraphRange:prevRange]];
      }
      if (![TextListsUtils isListFormat:prevChain.lastObject.markerFormat]) {
        // Vendored (patch 0012): the first item of a list
        prevChain = [TextListsUtils missingAncestors:currentDepth];
      }
      if (prevChain.count < currentDepth) {
        continue;
      }
      ancestors = [prevChain subarrayWithRange:NSMakeRange(0, currentDepth)];
    } else {
      if (currentDepth < 2) {
        continue;
      }
      ancestors = [chain subarrayWithRange:NSMakeRange(0, currentDepth - 2)];
    }

    [self setAncestors:ancestors inRange:paragraphRange];
    moved = YES;
  }
}

// The list lines right below a paragraph that are deeper than it.
- (NSArray<NSValue *> *)subItemRangesAfterParagraph:(NSValue *)paragraph {
  NSMutableArray<NSValue *> *ranges = [NSMutableArray array];
  if (paragraph == nil) {
    return ranges;
  }
  NSString *string = self.host.textView.textStorage.string;
  NSInteger depth = [TextListsUtils
      listDepthInArray:[self textListsAtParagraphRange:paragraph.rangeValue]];
  NSUInteger position =
      NSMaxRange([string paragraphRangeForRange:paragraph.rangeValue]);
  while (position < string.length) {
    NSRange next = [string paragraphRangeForRange:NSMakeRange(position, 0)];
    NSArray<NSTextList *> *textLists = [self textListsAtParagraphRange:next];
    if (![TextListsUtils isListFormat:[TextListsUtils
                                          deepestListMarkerFormatInArray:
                                              textLists]] ||
        [TextListsUtils listDepthInArray:textLists] <= depth) {
      break;
    }
    [ranges addObject:[NSValue valueWithRange:next]];
    position = NSMaxRange(next);
  }
  return ranges;
}

// Puts the list item in range under other levels, keeping its own kind.
- (void)setAncestors:(NSArray<NSTextList *> *)ancestors
             inRange:(NSRange)range {
  NSRange actualRange = [self actualUsedRange:range];
  NSArray<NSTextList *> * (^withAncestors)(NSArray<NSTextList *> *) =
      ^(NSArray<NSTextList *> *textLists) {
        NSTextList *own = [TextListsUtils listChainInArray:textLists].lastObject;
        if (own == nil) {
          return textLists;
        }
        return [TextListsUtils
            textListsByReplacingChainWith:[ancestors
                                              arrayByAddingObject:own]
                                  inArray:textLists];
      };

  [self.host.textView.textStorage
      enumerateAttribute:NSParagraphStyleAttributeName
                 inRange:actualRange
                 options:0
              usingBlock:^(id _Nullable existingValue, NSRange subRange,
                           BOOL *_Nonnull stop) {
                NSMutableParagraphStyle *pStyle =
                    [(NSParagraphStyle *)existingValue mutableCopy];
                if (pStyle == nullptr)
                  return;
                pStyle.textLists = withAncestors(pStyle.textLists);
                [self.host.textView.textStorage
                    addAttribute:NSParagraphStyleAttributeName
                           value:pStyle
                           range:subRange];
              }];

  // keep the typing attributes in sync
  NSUInteger cursor = self.host.textView.selectedRange.location;
  if (cursor >= actualRange.location && cursor <= NSMaxRange(actualRange)) {
    NSMutableDictionary *newTypingAttrs =
        [self.host.textView.typingAttributes mutableCopy];
    NSMutableParagraphStyle *typingStyle =
        [newTypingAttrs[NSParagraphStyleAttributeName] mutableCopy];
    if (typingStyle != nil) {
      typingStyle.textLists = withAncestors(typingStyle.textLists);
      newTypingAttrs[NSParagraphStyleAttributeName] = typingStyle;
      self.host.textView.typingAttributes = newTypingAttrs;
    }
  }

  [self.host.attributesManager addDirtyRange:actualRange];
}

@end
