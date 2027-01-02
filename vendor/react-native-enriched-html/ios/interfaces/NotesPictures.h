#pragma once
#import <UIKit/UIKit.h>
@class EnrichedTextInputView, ImageData;

@interface NotesPictures : NSObject
- (instancetype)initWithInput:(EnrichedTextInputView *)input;
- (void)pick;
- (void)insertProviders:(NSArray<NSItemProvider *> *)providers range:(NSRange)range;
- (void)invalidate;
@end

@interface NotePictureAttachment : NSTextAttachment
- (instancetype)initWithData:(ImageData *)data ink:(UIColor *)ink;
@end
