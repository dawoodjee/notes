#pragma once
#import <Foundation/Foundation.h>
#import <CoreGraphics/CoreGraphics.h>

@interface LinkPreview : NSObject
+ (NSURL *)publicURL:(NSString *)raw;
+ (NSDictionary *)metadata:(NSData *)html base:(NSURL *)base;
+ (void)lookup:(NSString *)raw completion:(void (^)(NSDictionary *fields))done;
// The picture as a CGImageRef, or nil if it is not in memory. Returned as an object so it stays alive.
+ (id)pictureInMemory:(NSString *)raw pixels:(CGSize)pixels;
+ (void)picture:(NSString *)raw pixels:(CGSize)pixels
     completion:(void (^)(CGImageRef image, NSString *address))done;
@end
