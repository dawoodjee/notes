#import "LinkData.h"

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

  return equalText && equalUrl && equalIsManual &&
         (self.notes == linkData.notes || [self.notes isEqual:linkData.notes]);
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
