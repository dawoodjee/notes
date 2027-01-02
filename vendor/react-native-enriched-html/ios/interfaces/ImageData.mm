#import "ImageData.h"
#import "extensions/StringExtension.h"

@implementation ImageData
+ (instancetype)fromAttributes:(NSString *)attributes {
  static NSRegularExpression *pattern;
  static dispatch_once_t once;
  dispatch_once(&once, ^{
    pattern = [NSRegularExpression regularExpressionWithPattern:@"(?:^|\\s)([\\w:-]+)\\s*=\\s*\"([^\"]*)\""
        options:0 error:nil];
  });
  NSMutableDictionary *fields = [NSMutableDictionary dictionary];
  for (NSTextCheckingResult *match in [pattern matchesInString:attributes options:0 range:NSMakeRange(0,attributes.length)]) {
    NSString *name = [attributes substringWithRange:[match rangeAtIndex:1]].lowercaseString;
    fields[name] = [NSString stringByUnescapingHtmlAttribute:[attributes substringWithRange:[match rangeAtIndex:2]]];
  }
  ImageData *image = [ImageData new];
  image.uri = fields[@"src"];
  image.alt = fields[@"alt"];
  image.width = [fields[@"width"] integerValue];
  image.height = [fields[@"height"] integerValue];
  return image;
}

- (NSString *)identifier {
  if (self.uri.length != 48 || ![self.uri.lowercaseString hasPrefix:@"notes-image:"]) return nil;
  NSString *value = [self.uri substringFromIndex:12];
  return [[NSUUID alloc] initWithUUIDString:value].UUIDString.lowercaseString;
}

- (NSString *)html {
  // Older notes can contain remote pictures. Never serialize local, blob or data URLs.
  if (!self.identifier && ![self.uri.lowercaseString hasPrefix:@"https://"] &&
      ![self.uri.lowercaseString hasPrefix:@"http://"]) return nil;
  NSString *alt = !self.alt && !self.identifier ? @"" : [NSString stringWithFormat:@" alt=\"%@\"",
      [NSString stringByEscapingHtmlAttribute:self.alt ?: @""]];
  return [NSString stringWithFormat:@"<img src=\"%@\"%@ width=\"%ld\" height=\"%ld\"/>",
      [NSString stringByEscapingHtmlAttribute:self.uri], alt, (long)self.width, (long)self.height];
}
// Where pictures go for a caret at `at`: their own lines, never cutting a structure in two.
+ (NSString *)linesIn:(NSString *)text at:(NSUInteger *)at after:(NSUInteger)end count:(NSUInteger)count caret:(NSUInteger *)caret {
  BOOL block = end != NSNotFound;
  if (block) *at = end;
  BOOL before = block || (*at && [text characterAtIndex:*at-1] != '\n');
  BOOL stop = *at < text.length && [text characterAtIndex:*at] == '\n';
  // Past a break that is there already, which keeps the style of the line it ends.
  if (before && stop) { ++*at; before = stop = NO; }
  else if (before) stop = NO;
  NSMutableString *lines = [NSMutableString stringWithString:before ? @"\n" : @""];
  for (NSUInteger i = 0; i < count; i++) [lines appendString:i+1 == count && stop ? @"\uFFFC" : @"\uFFFC\n"];
  *caret = *at + lines.length + (stop ? 1 : 0);
  return lines;
}
@end
