#import "interfaces/LinkCardAttachment.h"
#import "interfaces/StyleHeaders.h"

// Like a divider, a card participates in dirty-range restoration but never
// extends to the next keystroke. It has no automatic/manual link attributes.
@implementation LinkCardStyle
+ (StyleType)getType { return Card; }
- (NSString *)getKey { return LinkCardKey; }
- (AttributeEntry *)getEntryIfPresent:(NSRange)range { return nil; }

- (BOOL)styleCondition:(id)value range:(NSRange)range {
  return [value isKindOfClass:LinkCard.class] && range.length == 1 &&
      [self.host.textView.textStorage.string characterAtIndex:range.location] == 0xFFFC;
}

- (void)reapplyFromStylePair:(StylePair *)pair {
  [self applyCard:pair.styleValue range:pair.rangeValue.rangeValue];
}

- (void)applyCard:(LinkCard *)card range:(NSRange)range {
  if (![self styleCondition:card range:range]) return;
  EnrichedConfig *config = self.host.config;
  UITextView *view = self.host.textView;
  LinkCardAttachment *attachment = [[LinkCardAttachment alloc]
      initWithCard:card ink:config.primaryColor tint:config.linkColor
              fill:config.codeBlockBgColor traits:view.traitCollection
           scaling:config.allowFontScaling];
  [view.textStorage addAttributes:@{LinkCardKey:card, NSAttachmentAttributeName:attachment}
                           range:range];
}
@end
