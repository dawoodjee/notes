#import "LinkData.h"
#import "LinkCard.h"

@implementation LinkData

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

  return equalText && equalUrl && equalIsManual && self.sourceCard == linkData.sourceCard &&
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
