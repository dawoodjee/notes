#pragma once
#import <Foundation/Foundation.h>

@interface ImageData : NSObject

@property NSString *uri;
@property(nonatomic, copy) NSString *alt;
@property CGFloat width;
@property CGFloat height;

+ (instancetype)fromAttributes:(NSString *)attributes;
@property(nonatomic, readonly) NSString *identifier;
@property(nonatomic, readonly) NSString *html;
+ (NSString *)linesIn:(NSString *)text at:(NSUInteger *)at after:(NSUInteger)end count:(NSUInteger)count caret:(NSUInteger *)caret;
@end
