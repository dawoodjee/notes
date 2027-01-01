#import "TextInsertionUtils.h"
#import <React/UIView+React.h>

@implementation TextInsertionUtils
+ (void)insertText:(NSString *)text
                      at:(NSInteger)index
    additionalAttributes:
        (NSDictionary<NSAttributedStringKey, id> *)additionalAttrs
                    host:(id<EnrichedViewHost>)host
           withSelection:(BOOL)withSelection {
  if (host == nullptr) {
    return;
  }

  UITextView *textView = host.textView;

  NSMutableDictionary<NSAttributedStringKey, id> *copiedAttrs =
      [textView.typingAttributes mutableCopy];
  if (additionalAttrs != nullptr) {
    [copiedAttrs addEntriesFromDictionary:additionalAttrs];
  }

  NSAttributedString *newAttrStr =
      [[NSAttributedString alloc] initWithString:text attributes:copiedAttrs];
  [textView.textStorage insertAttributedString:newAttrStr atIndex:index];

  if (withSelection) {
    if (![textView isFirstResponder]) {
      [textView reactFocus];
    }
    textView.selectedRange = NSMakeRange(index + text.length, 0);
  }
}

+ (void)replaceText:(NSString *)text
                      at:(NSRange)range
    additionalAttributes:
        (NSDictionary<NSAttributedStringKey, id> *)additionalAttrs
                    host:(id<EnrichedViewHost>)host
           withSelection:(BOOL)withSelection {
  if (host == nullptr) {
    return;
  }

  UITextView *textView = host.textView;
  // Plain replacement inherits the first selected character's attributes,
  // including its attachment. Only an explicit insertion may add one back.
  NSMutableDictionary *attrs = [textView.typingAttributes mutableCopy];
  [attrs removeObjectForKey:@"EnrichedDivider"];
  [attrs removeObjectForKey:@"EnrichedImage"];
  [attrs removeObjectForKey:NSAttachmentAttributeName];
  if (additionalAttrs) {
    [attrs addEntriesFromDictionary:additionalAttrs];
  }
  NSAttributedString *replacement =
      [[NSAttributedString alloc] initWithString:text attributes:attrs];
  [textView.textStorage replaceCharactersInRange:range
                           withAttributedString:replacement];

  if (withSelection) {
    if (![textView isFirstResponder]) {
      [textView reactFocus];
    }
    textView.selectedRange = NSMakeRange(range.location + text.length, 0);
  }
}
@end
