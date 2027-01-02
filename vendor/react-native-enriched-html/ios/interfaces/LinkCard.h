#pragma once
#import "LinkData.h"

FOUNDATION_EXPORT NSAttributedStringKey const LinkCardKey;

// Immutable after parsing. The attachment is disposable, the model is not.
@interface LinkCard : NSObject
@property(nonatomic, readonly) LinkData *link;
- (LinkData *)fallbackLink;
@property(nonatomic, readonly) BOOL attachment;
@property(nonatomic, readonly) NSString *display;
@property(nonatomic, readonly) NSString *innerHTML;
+ (instancetype)cardWithLink:(LinkData *)link innerHTML:(NSString *)inner;

@property(nonatomic, readonly) NSString *html;
@property(nonatomic, readonly) NSString *caption;
@property(nonatomic, readonly) NSString *site;
+ (instancetype)cardInHTML:(NSString *)html atIndex:(NSUInteger)start;
@end

// TextKit indexes one placeholder, JS indexes the original UTF-16 label.
// Images and rules continue to count as one and empty-line spacers as zero.
@interface NSAttributedString (NotesText)
- (NSString *)notesText;
- (NSString *)notesTextInRange:(NSRange)range;
- (NSRange)notesRange:(NSRange)range;
- (NSRange)storageRangeFrom:(NSInteger)start to:(NSInteger)end;
@end
