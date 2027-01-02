#pragma once
#import <Foundation/Foundation.h>
#import <CoreGraphics/CoreGraphics.h>

@interface LinkPreview : NSObject
+ (NSURL *)publicURL:(NSString *)raw;
+ (NSDictionary *)metadata:(NSData *)html base:(NSURL *)base;
+ (void)lookup:(NSString *)raw completion:(void (^)(NSDictionary *fields))done;
+ (void)picture:(NSString *)raw pixels:(CGSize)pixels
     completion:(void (^)(CGImageRef image, NSString *address))done;
@end
