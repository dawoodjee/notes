#import "interfaces/StyleHeaders.h"

static NSString *const DividerKey = @"EnrichedDivider";

@interface DividerAttachment : NSTextAttachment
@property(nonatomic, weak) id<EnrichedViewHost> host;
@end

@implementation DividerAttachment

- (CGRect)attachmentBoundsForTextContainer:(NSTextContainer *)container
                      proposedLineFragment:(CGRect)line
                             glyphPosition:(CGPoint)position
                            characterIndex:(NSUInteger)index {
  CGFloat width = MAX(1, line.size.width - 2 * container.lineFragmentPadding);
  UIFont *font = self.host.config.primaryFont;
  return CGRectMake(0, font.descender - 6, width, font.lineHeight + 12);
}

- (UIImage *)imageForBounds:(CGRect)bounds
              textContainer:(NSTextContainer *)container
             characterIndex:(NSUInteger)index {
  UIGraphicsImageRenderer *renderer =
      [[UIGraphicsImageRenderer alloc] initWithSize:bounds.size];
  UIColor *color = self.host.config.primaryColor ?: UIColor.labelColor;
  return [renderer imageWithActions:^(UIGraphicsImageRendererContext *context) {
    [[color colorWithAlphaComponent:95.0 / 255] setFill];
    UIRectFill(CGRectMake(14, floor(bounds.size.height / 2),
                          MAX(0, bounds.size.width - 28), 1));
  }];
}
@end

@implementation DividerStyle

+ (StyleType)getType { return Divider; }
- (NSString *)getKey { return DividerKey; }
- (AttributeEntry *)getEntryIfPresent:(NSRange)range { return nil; }

- (BOOL)styleCondition:(id)value range:(NSRange)range {
  NSString *text = self.host.textView.textStorage.string;
  return [super styleCondition:value range:range] &&
         range.location < text.length && [text characterAtIndex:range.location] == 0xFFFC;
}

- (void)applyStyling:(NSRange)range {
  DividerAttachment *rule = [DividerAttachment new];
  rule.host = self.host;
  rule.accessibilityLabel = NSLocalizedString(@"Divider", @"Horizontal rule in a note");
  [self.host.textView.textStorage addAttributes:@{
    DividerKey : self.getValue,
    NSAttachmentAttributeName : rule
  } range:range];
}

- (void)insertAt:(NSUInteger)location {
  UITextView *view = self.host.textView;
  NSAttributedString *atom = [[NSAttributedString alloc]
      initWithString:@"\uFFFC" attributes:self.host.defaultTypingAttributes];
  [view.textStorage insertAttributedString:atom atIndex:location];
  [self applyStyling:NSMakeRange(location, 1)];
}

+ (BOOL)onlyDivider:(UITextView *)view at:(NSInteger)index {
  NSString *s = view.textStorage.string;
  return index >= 0 && index < s.length && [s characterAtIndex:index] == 0xFFFC &&
         (index == 0 || [s characterAtIndex:index - 1] == '\n') &&
         (index + 1 == s.length || [s characterAtIndex:index + 1] == '\n') &&
         [view.textStorage attribute:DividerKey atIndex:index effectiveRange:nil] != nil;
}

+ (BOOL)editInView:(UITextView *)view range:(NSRange)range text:(NSString *)text {
  if (view.selectedRange.length) return NO;
  NSInteger at = range.location;
  NSUInteger caret = at;
  if (range.length == 1 && !text.length &&
      [view.textStorage.string characterAtIndex:at] == '\n') {
    // Backspace selects the preceding newline, Delete the following one.
    BOOL backward = view.selectedRange.location == at + 1;
    if (![self onlyDivider:view at:at + (backward ? -1 : 1)]) return NO;
    caret = backward ? at - 1 : at;
    range = NSMakeRange(caret, 2);
  } else if (!range.length && text.length && ![text isEqualToString:@"\n"]) {
    if ([self onlyDivider:view at:at]) {
      caret += text.length;
      text = [text stringByAppendingString:@"\n"];
    } else if ([self onlyDivider:view at:at - 1]) {
      text = [@"\n" stringByAppendingString:text];
      caret += text.length;
    } else return NO;
  } else return NO;

  NSMutableDictionary *attrs = [view.typingAttributes mutableCopy];
  [attrs removeObjectForKey:DividerKey];
  [attrs removeObjectForKey:NSAttachmentAttributeName];
  NSAttributedString *replacement =
      [[NSAttributedString alloc] initWithString:text attributes:attrs];
  [view.textStorage replaceCharactersInRange:range withAttributedString:replacement];
  view.selectedRange = NSMakeRange(caret, 0);
  return YES;
}
@end
