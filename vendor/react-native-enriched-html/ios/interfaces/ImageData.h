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
+ (NSString *)linesIn:(NSString *)text range:(NSRange *)range code:(NSRange)code count:(NSUInteger)count;
@end
