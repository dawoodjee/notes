#pragma once

#import "EnrichedTextInputView.h"
#import "interfaces/StyleTypeEnum.h"
#import <UIKit/UIKit.h>

NS_ASSUME_NONNULL_BEGIN

@interface ShortcutsUtils : NSObject

+ (NSRange)dividerLineIn:(NSString *)string
                   range:(NSRange)range
                    text:(NSString *)text;
+ (BOOL)isTypedDividerIn:(NSString *)string at:(NSUInteger)start;

+ (BOOL)tryHandlingParagraphShortcutsInRange:(NSRange)range
                             replacementText:(NSString *)text
                                       input:(EnrichedTextInputView *)input;

+ (BOOL)tryHandlingInlineShortcutsInRange:(NSRange)range
                          replacementText:(NSString *)text
                                    input:(EnrichedTextInputView *)input;

@end

NS_ASSUME_NONNULL_END
