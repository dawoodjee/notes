#import "CodePanel.h"
#import "utils/TextListsUtils.h"

@implementation CodePanel
+ (instancetype)shared {
  static CodePanel *panel;
  static dispatch_once_t once;
  dispatch_once(&once, ^{ panel = [CodePanel new]; });
  return panel;
}

static BOOL isCode(NSParagraphStyle *paragraph) {
  return [TextListsUtils textLists:paragraph.textLists containsValue:@"EnrichedCodeBlock"];
}

+ (BOOL)contains:(NSAttributedString *)text at:(NSUInteger)index {
  return index < text.length && isCode([text attribute:NSParagraphStyleAttributeName atIndex:index effectiveRange:nil]);
}

+ (BOOL)presentIn:(NSAttributedString *)text {
  __block BOOL found = NO;
  [text enumerateAttribute:NSParagraphStyleAttributeName inRange:NSMakeRange(0,text.length)
      options:NSAttributedStringEnumerationLongestEffectiveRangeNotRequired
      usingBlock:^(id value, NSRange range, BOOL *stop) {
    if (isCode(value)) found = *stop = YES;
  }];
  return found;
}

+ (CGFloat)heightOf:(NSAttributedString *)text width:(CGFloat)width {
  NSTextStorage *storage = [[NSTextStorage alloc] initWithAttributedString:text];
  NSLayoutManager *layout = [NSLayoutManager new];
  layout.delegate = self.shared;
  NSTextContainer *container = [[NSTextContainer alloc] initWithSize:CGSizeMake(width, CGFLOAT_MAX)];
  container.lineFragmentPadding = 0;
  [layout addTextContainer:container];
  [storage addLayoutManager:layout];
  [layout ensureLayoutForTextContainer:container];
  CGFloat height = CGRectGetMaxY([layout usedRectForTextContainer:container]);
  [storage removeLayoutManager:layout];
  return ceil(height);
}

- (BOOL)layoutManager:(NSLayoutManager *)layout
    shouldSetLineFragmentRect:(inout CGRect *)rect lineFragmentUsedRect:(inout CGRect *)used
    baselineOffset:(inout CGFloat *)baseline inTextContainer:(NSTextContainer *)container
    forGlyphRange:(NSRange)glyphs {
  NSTextStorage *text = layout.textStorage;
  if (!glyphs.length) return NO;
  NSUInteger first = [layout characterIndexForGlyphAtIndex:glyphs.location];
  if (![CodePanel contains:text at:first]) return NO;
  NSRange chars = [layout characterRangeForGlyphRange:glyphs actualGlyphRange:nil];
  NSUInteger end = NSMaxRange(chars);
  BOOL top = first == 0 || (first > 0 && [text.string characterAtIndex:first-1] == '\n' &&
      (first == 1 || ![CodePanel contains:text at:first-2]));
  BOOL bottom = end >= text.length || (end && [text.string characterAtIndex:end-1] == '\n' &&
      ![CodePanel contains:text at:end]);
  UIFont *font = [text attribute:NSFontAttributeName atIndex:first effectiveRange:nil];
  if (!font || [text.string rangeOfString:@"\uFFFC" options:0 range:chars].length) return NO;
  CGFloat line = round(font.pointSize * 1.42);
  CGFloat above = round(font.pointSize * 0.84);
  *baseline = top ? ceil(font.capHeight) + 13 : above;
  rect->size.height = used->size.height = *baseline + (bottom ? 13 : line - above);
  return YES;
}
@end
