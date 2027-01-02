#import "LinkData.h"
#import "LinkCard.h"

@implementation LinkData

// Keep explicit opening in the app's address(). This recognises a typed
// token synchronously so the link and Space are one editing transaction.
+ (NSString *)typedAddress:(NSString *)raw {
  if (!raw.length || [raw rangeOfString:@"[\\s<>\"\\\\\\x00-\\x1f]" options:NSRegularExpressionSearch].length) return nil;
  if ([raw rangeOfString:@"(?i)^(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,63}(?:[/?#]|$)"
                 options:NSRegularExpressionSearch].length) raw = [@"https://" stringByAppendingString:raw];
  if ([raw rangeOfString:@"(?i)^(mailto:[^@]+@[^@]+|tel:\\+?[\\d().-]+)$" options:NSRegularExpressionSearch].length)
    return raw;
  if (![raw rangeOfString:@"(?i)^https?://[^/]" options:NSRegularExpressionSearch].length) return nil;
  NSURL *url = [NSURL URLWithString:raw];
  return url.host.length && !url.user && !url.password && ![[raw componentsSeparatedByString:@"/"][2] containsString:@"@"] ? raw : nil;
}

- (NSDictionary *)fieldsForAddress:(NSString *)url style:(NSString *)style preview:(NSDictionary *)preview {
  NSMutableDictionary *fields = self.notes.mutableCopy ?: [NSMutableDictionary dictionary];
  if (![url isEqual:self.url]) {
    [fields removeObjectForKey:@"data-notes-image"];
    [fields removeObjectForKey:@"data-notes-title"];
  }
  if (style) fields[@"data-notes-layout"] = style;
  if (!fields[@"data-notes-layout"]) fields[@"data-notes-layout"] = @"title";
  if (preview) [fields addEntriesFromDictionary:preview];
  return fields;
}

+ (BOOL)allowsURL:(NSString *)url {
  NSString *compact = [url stringByReplacingOccurrencesOfString:@"[\\x00-\\x20]"
                                                   withString:@""
                                                      options:NSRegularExpressionSearch
                                                        range:NSMakeRange(0, url.length)];
  return compact.length && ![compact.lowercaseString hasPrefix:@"javascript:"];
}

- (id)copyWithZone:(NSZone *)zone {
  LinkData *copy = [[[self class] allocWithZone:zone] init];
  if (copy) {
    copy.text = [self.text copyWithZone:zone];
    copy.url = [self.url copyWithZone:zone];
    copy.notes = self.notes;
    copy.occurrence = self.occurrence;
    copy.sourceCard = self.sourceCard;
    copy.projection = self.projection;
    copy.isManual = self.isManual;
  }
  return copy;
}

- (BOOL)isEqualToLinkData:(LinkData *)linkData {
  if (!linkData) {
    return NO;
  }

  BOOL equalText = (!self.text && !linkData.text) ||
                   [self.text isEqualToString:linkData.text];
  BOOL equalUrl =
      (!self.url && !linkData.url) || [self.url isEqualToString:linkData.url];
  BOOL equalIsManual = (self.isManual == linkData.isManual);

  return self.occurrence == linkData.occurrence && equalText && equalUrl && equalIsManual && self.sourceCard == linkData.sourceCard &&
         (self.notes == linkData.notes || [self.notes isEqual:linkData.notes]);
}

- (NSString *)originalHTMLForLabel:(NSString *)label {
  LinkData *original = self.sourceCard.link;
  if (!original || ![original.url isEqual:self.url] || ![original.notes isEqual:self.notes] ||
      [(self.projection ?: original.text) compare:label options:NSLiteralSearch] != NSOrderedSame) return nil;
  return self.sourceCard.html;
}

- (BOOL)isEqual:(id)other {
  if (other == self) {
    return YES;
  }
  if (![other isKindOfClass:[LinkData class]]) {
    return NO;
  }
  return [self isEqualToLinkData:(LinkData *)other];
}

- (NSUInteger)hash {
  NSUInteger hash = self.text.hash ^ self.url.hash ^ self.isManual;
  for (NSString *key in self.notes) {
    hash ^= key.hash ^ self.notes[key].hash;
  }
  return hash;
}

@end
