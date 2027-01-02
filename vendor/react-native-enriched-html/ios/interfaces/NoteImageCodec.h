#pragma once
#import <Foundation/Foundation.h>
#import <CoreGraphics/CoreGraphics.h>

@interface NoteImageCodec : NSObject
+ (CGImageRef)thumbnail:(NSData *)bytes longest:(NSUInteger)longest CF_RETURNS_RETAINED;
+ (NSDictionary *)prepare:(NSData *)bytes;
@end
