#pragma once
#import <UIKit/UIKit.h>

@interface EnrichedInputTextView : UITextView
@property(nonatomic, weak) id input;
@property(nonatomic, readonly) BOOL insertingDictation;
@end
