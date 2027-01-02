#import "LinkCard.h"
#import "extensions/StringExtension.h"

NSAttributedStringKey const LinkCardKey = @"EnrichedLinkCard";

@implementation LinkCard

- (LinkData *)fallbackLink {
  // Keep an independent copy to avoid a reference cycle through link.
  LinkData *fallback = [self.link copy];
  fallback.sourceCard = self;
  return fallback;
}

// Preserve the exact spelling/order of escaped attributes and marks. Even
// <html>-wrapped clipboard data is untrusted. Accept only a complete Notes
// anchor, with balanced inline tags and no events, media or arbitrary CSS.
// Anything else goes through the editor's ordinary link parser.
+ (instancetype)cardInHTML:(NSString *)html atIndex:(NSUInteger)start {
  static NSRegularExpression *attribute, *mark;
  static dispatch_once_t once;
  dispatch_once(&once, ^{
    attribute = [NSRegularExpression regularExpressionWithPattern:
        @" +(href|data-notes-[a-z0-9-]+)=\"([^\"<>]*)\"" options:0 error:nil];
    mark = [NSRegularExpression regularExpressionWithPattern:
        @"<(/?)(b|i|u|s|code|span)( style=\"(?: *(?:color|background-color): *#[a-fA-F0-9]{3,8} *;?)+\")?>"
        options:0 error:nil];
  });
  if (start + 3 > html.length ||
      [html compare:@"<a " options:0 range:NSMakeRange(start, 3)] != NSOrderedSame) return nil;
  NSUInteger at = start + 2;
  NSMutableDictionary *fields = [NSMutableDictionary dictionary];
  while (at < html.length && [html characterAtIndex:at] != '>') {
    NSTextCheckingResult *attr = [attribute firstMatchInString:html options:NSMatchingAnchored
        range:NSMakeRange(at, html.length - at)];
    if (!attr) return nil;
    NSString *name = [html substringWithRange:[attr rangeAtIndex:1]];
    if (fields[name]) return nil;
    fields[name] = [NSString stringByUnescapingHtmlAttribute:
        [html substringWithRange:[attr rangeAtIndex:2]]];
    at = NSMaxRange(attr.range);
  }
  NSString *url = fields[@"href"];
  NSString *layout = fields[@"data-notes-layout"];
  if (!layout || ![@[@"pill", @"square", @"title", @"url"] containsObject:layout] || ![LinkData allowsURL:url] ||
      at >= html.length) return nil;
  [fields removeObjectForKey:@"href"];
  at++;
  NSMutableArray *stack = [NSMutableArray array];
  NSMutableString *label = [NSMutableString string];
  while (at < html.length) {
    NSRange tag = [html rangeOfString:@"<" options:0 range:NSMakeRange(at, html.length - at)];
    if (tag.location == NSNotFound) return nil;
    [label appendString:[NSString stringByUnescapingHtmlAttribute:
        [html substringWithRange:NSMakeRange(at, tag.location - at)]]];
    at = tag.location;
    if (at + 4 <= html.length &&
        [html compare:@"</a>" options:0 range:NSMakeRange(at, 4)] == NSOrderedSame) break;
    NSTextCheckingResult *token = [mark firstMatchInString:html options:NSMatchingAnchored
        range:NSMakeRange(at, html.length - at)];
    if (!token) return nil;
    NSString *name = [html substringWithRange:[token rangeAtIndex:2]];
    BOOL closing = [token rangeAtIndex:1].length > 0;
    if ([token rangeAtIndex:3].length && (closing || ![name isEqual:@"span"])) return nil;
    if (closing) {
      if (![stack.lastObject isEqual:name]) return nil;
      [stack removeLastObject];
    } else {
      [stack addObject:name];
    }
    at = NSMaxRange(token.range);
  }
  if (at >= html.length || stack.count || !label.length ||
      [label rangeOfCharacterFromSet:NSCharacterSet.newlineCharacterSet].length ||
      [label containsString:@"\u200B"] || [label containsString:@"\uFFFC"]) return nil;

  LinkCard *card = [LinkCard new];
  card->_html = [html substringWithRange:NSMakeRange(start, at + 4 - start)];
  card->_link = [LinkData new];
  card.link.isManual = YES;
  card.link.url = url;
  card.link.notes = fields;
  card.link.text = label;
  NSString *host = [NSURLComponents componentsWithString:url].host;
  if ([host.lowercaseString hasPrefix:@"www."]) host = [host substringFromIndex:4];
  card->_site = host.length ? host : [url stringByReplacingOccurrencesOfString:@"^(mailto:|tel:)"
      withString:@"" options:NSRegularExpressionSearch | NSCaseInsensitiveSearch range:NSMakeRange(0, url.length)];
  NSString *bare = [url stringByReplacingOccurrencesOfString:@"^https?://" withString:@""
      options:NSRegularExpressionSearch | NSCaseInsensitiveSearch range:NSMakeRange(0, url.length)];
  NSString *title = fields[@"data-notes-title"];
  card->_caption = [label isEqual:url] || [label isEqual:bare]
      ? (title.length ? title : card.site) : card.link.text;
  card->_attachment = [layout isEqual:@"pill"] || [layout isEqual:@"square"];
  // Android uses the full address until a title arrives. A custom label wins.
  card->_display = [layout isEqual:@"url"] ? url :
      (!title.length && ([label isEqual:url] || [label isEqual:bare])) ? url : card.caption;
  if ([card.display rangeOfCharacterFromSet:NSCharacterSet.newlineCharacterSet].length ||
      [card.display containsString:@"\u200B"] || [card.display containsString:@"\uFFFC"])
    card->_display = label;
  return card;
}

- (NSString *)innerHTML {
  NSUInteger start = NSMaxRange([self.html rangeOfString:@">"]);
  return [self.html substringWithRange:NSMakeRange(start, self.html.length - start - 4)];
}

+ (instancetype)cardWithLink:(LinkData *)link innerHTML:(NSString *)inner {
  NSMutableString *html = [NSMutableString stringWithFormat:@"<a href=\"%@\"",
      [NSString stringByEscapingHtmlAttribute:link.url]];
  for (NSString *name in [link.notes.allKeys sortedArrayUsingSelector:@selector(compare:)]) {
    [html appendFormat:@" %@=\"%@\"", name, [NSString stringByEscapingHtmlAttribute:link.notes[name]]];
  }
  [html appendFormat:@">%@</a>", inner];
  LinkCard *card = [self cardInHTML:html atIndex:0];
  return card && [card.link.text compare:link.text options:NSLiteralSearch] == NSOrderedSame ? card : nil;
}
@end

@implementation NSAttributedString (NotesText)

- (NSString *)notesText {
  return [self notesTextInRange:NSMakeRange(0, self.length)];
}

- (NSString *)notesTextInRange:(NSRange)range {
  NSString *s = self.string;
  NSMutableString *text = [NSMutableString string];
  NSUInteger at = range.location, end = NSMaxRange(range);
  while (at < end) {
    NSRange next = [s rangeOfString:@"\uFFFC" options:NSLiteralSearch range:NSMakeRange(at, end - at)];
    if (!next.length) break;
    [text appendString:[s substringWithRange:NSMakeRange(at, next.location - at)]];
    LinkCard *card = [self attribute:LinkCardKey atIndex:next.location effectiveRange:nil];
    [text appendString:card.link.text ?: @"\uFFFC"];
    at = NSMaxRange(next);
  }
  [text appendString:[s substringWithRange:NSMakeRange(at, end - at)]];
  return [text stringByReplacingOccurrencesOfString:@"\u200B" withString:@""];
}

// Cache the string for each walk. Calling NSTextStorage.string per UTF-16
// unit would put a storage lookup on every character of every caret move.
static NSUInteger notesWidth(NSAttributedString *storage, NSString *string, NSUInteger i) {
  unichar c = [string characterAtIndex:i];
  if (c == 0x200B) return 0;
  if (c != 0xFFFC) return 1;
  LinkCard *card = [storage attribute:LinkCardKey atIndex:i effectiveRange:nil];
  return card ? card.link.text.length : 1;
}

- (NSRange)notesRange:(NSRange)range {
  NSString *string = self.string;
  NSUInteger start = 0, end = 0, limit = MIN(string.length, NSMaxRange(range));
  for (NSUInteger i = 0; i < limit; i++) {
    end += notesWidth(self, string, i);
    if (i < range.location) start = end;
  }
  return NSMakeRange(start, end - start);
}

- (NSRange)storageRangeFrom:(NSInteger)start to:(NSInteger)end {
  NSUInteger left = MAX(0, MIN(start, end)), right = MAX(0, MAX(start, end));
  NSString *string = self.string;
  NSUInteger i = 0, offset = 0, length = string.length;
  // A partial Find match covers the whole card. A caret inside its label
  // snaps to the leading edge and never becomes a destructive selection.
  while (i < length && offset < left) {
    NSUInteger next = offset + notesWidth(self, string, i);
    if (next > left) break;
    offset = next;
    i++;
  }
  NSUInteger first = i;
  if (left != right) {
    while (i < length && offset < right) offset += notesWidth(self, string, i++);
  }
  return NSMakeRange(first, i - first);
}
@end
