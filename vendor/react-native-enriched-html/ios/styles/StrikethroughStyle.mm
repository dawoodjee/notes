#import "EnrichedTextInputView.h"
#import "interfaces/StyleHeaders.h"

@implementation StrikethroughStyle : StyleBase

+ (StyleType)getType {
  return Strikethrough;
}

- (NSString *)getKey {
  return @"EnrichedStrikethrough";
}

- (BOOL)isParagraph {
  return NO;
}

- (void)applyStyling:(NSRange)range {
  NSTextStorage *storage = self.host.textView.textStorage;
  [storage addAttribute:NSStrikethroughStyleAttributeName
                  value:@(NSUnderlineStyleSingle)
                  range:range];

  // Vendored: struck text steps back, its letters a little and its line more.
  // Only how it's drawn: what is saved comes from the key above, never from
  // these colours. Text with a colour of its own (a quote, a link) keeps it, and
  // a highlight is applied after this.
  UIColor *primary = [self.host.config primaryColor];
  if (primary == nil)
    return;
  CGFloat alpha = CGColorGetAlpha(primary.CGColor);
  [storage enumerateAttribute:NSForegroundColorAttributeName
                      inRange:range
                      options:0
                   usingBlock:^(id value, NSRange subRange, BOOL *stop) {
                     if (value != nil && ![value isEqual:primary])
                       return;
                     [storage addAttributes:@{
                       NSForegroundColorAttributeName :
                           [primary colorWithAlphaComponent:alpha * 0.68],
                       NSStrikethroughColorAttributeName :
                           [primary colorWithAlphaComponent:alpha * 0.5]
                     }
                                      range:subRange];
                   }];
}

@end
