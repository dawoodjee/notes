#import "TextInsertionUtils.h"
#import "interfaces/LinkCard.h"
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
  [copiedAttrs removeObjectForKey:LinkCardKey];
  [copiedAttrs removeObjectForKey:@"EnrichedImage"];
  [copiedAttrs removeObjectForKey:NSAttachmentAttributeName];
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
  [textView.textStorage replaceCharactersInRange:range withString:text];
  // The new text takes on the first replaced character's attributes. Empty
  // list, quote and code lines rely on that, but a divider or image must not
  // spread to the letters that replace it.
  NSRange newRange = NSMakeRange(range.location, text.length);
  for (NSString *key in @[ @"EnrichedDivider", @"EnrichedImage", LinkCardKey, NSAttachmentAttributeName ]) {
    [textView.textStorage removeAttribute:key range:newRange];
  }
  if (additionalAttrs != nullptr) {
    [textView.textStorage addAttributes:additionalAttrs range:newRange];
  }

  if (withSelection) {
    if (![textView isFirstResponder]) {
      [textView reactFocus];
    }
    textView.selectedRange = NSMakeRange(range.location + text.length, 0);
  }
}
@end
