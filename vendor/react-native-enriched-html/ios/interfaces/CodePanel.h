#pragma once
#import <UIKit/UIKit.h>

// TextKit must reserve the panel's padding even at the start and end of
// the document, where paragraph spacing is ignored. The sizing snapshot
// uses the same line fragment delegate as the live editor.
@interface CodePanel : NSObject <NSLayoutManagerDelegate>
+ (instancetype)shared;
+ (BOOL)contains:(NSAttributedString *)text at:(NSUInteger)index;
+ (BOOL)presentIn:(NSAttributedString *)text;
+ (CGFloat)heightOf:(NSAttributedString *)text width:(CGFloat)width;
@end
