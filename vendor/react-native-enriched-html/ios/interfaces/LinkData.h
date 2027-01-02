#pragma once
#import <Foundation/Foundation.h>

@class LinkCard;
@interface LinkData : NSObject <NSCopying>

@property(nonatomic, copy) NSString *text;
@property(nonatomic, copy) NSString *url;
@property(nonatomic, copy) NSDictionary<NSString *, NSString *> *notes;
// Only set for an editable text fallback. Code blocks have no inline
// formatting of their own, but must round-trip the label's original marks.
@property(nonatomic, strong) LinkCard *sourceCard;
- (NSString *)originalHTMLForLabel:(NSString *)label;
+ (BOOL)allowsURL:(NSString *)url;
@property(nonatomic, assign) BOOL isManual;
- (BOOL)isEqualToLinkData:(LinkData *)linkData;

@end
