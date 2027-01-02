#pragma once
#import <Foundation/Foundation.h>

/// The file in lib/images/imageFile.ts, byte for byte: tests/fixtures/imageFiles.json.
/// Here because JavaScript needs a second for each megabyte, with the app standing still.
@interface NoteImageFile : NSObject
+ (NSData *)seal:(NSData *)picture type:(NSString *)type identifier:(NSString *)identifier key:(NSData *)key;
/// {type, bytes}. Nil when it is cut off, changed, for another image, or under another key.
+ (NSDictionary *)open:(NSData *)file identifier:(NSString *)identifier key:(NSData *)key;
@end
