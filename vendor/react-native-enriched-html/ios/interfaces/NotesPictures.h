#pragma once
#import <UIKit/UIKit.h>
@class EnrichedTextInputView, ImageData;

@interface NotesPictures : NSObject
- (instancetype)initWithInput:(EnrichedTextInputView *)input;
- (void)pick;
/// The clipboard's pictures, unless they only accompany words. NO when there are none to insert.
- (BOOL)paste:(UIPasteboard *)pasteboard;
@end

@interface NotePictureAttachment : NSTextAttachment
- (instancetype)initWithData:(ImageData *)data ink:(UIColor *)ink;
/// Its file is here and could be opened.
@property(nonatomic, readonly) BOOL ready;
@end
