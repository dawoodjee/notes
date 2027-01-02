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
// A projected Title/URL is editable. Only a literal match can stand in
// for the hidden label. A real text edit takes the ordinary writer path.
@property(nonatomic, copy) NSString *projection;
- (NSString *)originalHTMLForLabel:(NSString *)label;
@property(nonatomic, strong) NSObject *occurrence;
+ (NSString *)typedAddress:(NSString *)raw;
- (NSDictionary *)fieldsForAddress:(NSString *)url style:(NSString *)style preview:(NSDictionary *)preview;
+ (BOOL)allowsURL:(NSString *)url;
@property(nonatomic, assign) BOOL isManual;
- (BOOL)isEqualToLinkData:(LinkData *)linkData;

@end
