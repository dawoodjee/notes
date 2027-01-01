#pragma once
#import <UIKit/UIKit.h>

@interface ImageData : NSObject

@property NSString *uri;
@property(nonatomic, copy) NSString *alt;
@property CGFloat width;
@property CGFloat height;

@end
