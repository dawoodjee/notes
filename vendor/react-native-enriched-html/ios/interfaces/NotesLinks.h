#pragma once
#import <UIKit/UIKit.h>
@class EnrichedTextInputView;

@interface NotesLinks : NSObject
- (instancetype)initWithInput:(EnrichedTextInputView *)input;
- (void)command:(NSString *)payload;
- (void)editSelection;
- (void)dismiss;
- (BOOL)typedSpaceAt:(NSRange)range;
- (void)changeRange:(NSRange)range to:(NSDictionary *)change;
@property(nonatomic, readonly) NSString *changeKind;
@property(nonatomic, readonly) BOOL enabled;
@end
