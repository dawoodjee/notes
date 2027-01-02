#pragma once
#import "LinkCard.h"
#import <UIKit/UIKit.h>

@interface LinkCardAttachment : NSTextAttachment
- (instancetype)initWithCard:(LinkCard *)card
                         ink:(UIColor *)ink
                        tint:(UIColor *)tint
                        fill:(UIColor *)fill
                      traits:(UITraitCollection *)traits
                     scaling:(BOOL)scaling;
@end
