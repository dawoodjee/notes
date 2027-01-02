// From the root, after checking load:
// lib=vendor/react-native-enriched-html
// clang++ -std=c++17 -fobjc-arc -framework Foundation -framework ImageIO -framework CoreGraphics -framework Security -I$(brew --prefix openssl@3)/include -L$(brew --prefix openssl@3)/lib -lcrypto -I$lib/ios tests/iosPictures.mm $lib/ios/interfaces/{ImageData,NoteImageCodec,NoteImageFile}.mm $lib/ios/extensions/StringExtension.mm -o /tmp/iosPictures && /tmp/iosPictures
#import "interfaces/ImageData.h"
#import "interfaces/NoteImageCodec.h"
#import "interfaces/NoteImageFile.h"
#import <ImageIO/ImageIO.h>
#include <cassert>

static NSData *example(bool transparent, NSString *type) {
  CGColorSpaceRef space = CGColorSpaceCreateDeviceRGB();
  CGContextRef ctx = CGBitmapContextCreate(NULL, 3000, 1500, 8, 0, space, kCGImageAlphaPremultipliedLast);
  CGColorSpaceRelease(space);
  CGContextSetRGBFillColor(ctx, .2, .5, .8, transparent ? .4 : 1);
  CGContextFillRect(ctx, CGRectMake(0, 0, 3000, 1500));
  CGImageRef image = CGBitmapContextCreateImage(ctx);
  CGContextRelease(ctx);
  NSMutableData *data = [NSMutableData data];
  CGImageDestinationRef dest = CGImageDestinationCreateWithData((__bridge CFMutableDataRef)data,
      (__bridge CFStringRef)type, 1, NULL);
  NSDictionary *metadata = @{(id)kCGImagePropertyOrientation:@6,
    (id)kCGImagePropertyGPSDictionary:@{(id)kCGImagePropertyGPSLatitude:@54.2, (id)kCGImagePropertyGPSLatitudeRef:@"N"},
    (id)kCGImagePropertyTIFFDictionary:@{(id)kCGImagePropertyTIFFMake:@"private camera"}};
  CGImageDestinationAddImage(dest, image, (__bridge CFDictionaryRef)metadata);
  assert(CGImageDestinationFinalize(dest));
  CFRelease(dest);
  CGImageRelease(image);
  return data;
}

int main(int argc, char **argv) {
  @autoreleasepool {
    NSData *json = [NSData dataWithContentsOfFile:@"tests/fixtures/editorNotes.json"];
    NSRegularExpression *img = [NSRegularExpression regularExpressionWithPattern:@"<img ([^>]+)/>" options:0 error:nil];
    int count = 0;
    for (NSDictionary *sample in [NSJSONSerialization JSONObjectWithData:json options:0 error:nil]) {
      NSString *html = sample[@"html"];
      for (NSTextCheckingResult *match in [img matchesInString:html options:0 range:NSMakeRange(0,html.length)]) {
        ImageData *data = [ImageData fromAttributes:[html substringWithRange:[match rangeAtIndex:1]]];
        assert([data.html isEqual:[html substringWithRange:match.range]]);
        if (data.identifier) count++;
      }
    }
    assert(count >= 5);
    for (NSString *bad in @[@"file:///tmp/x", @"blob:local", @"data:image/png,foo", @"notes-image:../x", @"/tmp/a"]) {
      ImageData *data = [ImageData fromAttributes:[NSString stringWithFormat:@"src=\"%@\"",bad]];
      assert(!data.html.length);
    }
    assert([ImageData fromAttributes:@"src=\"https://example.org/a.png\""].identifier == nil);
    struct { NSString *text; NSUInteger at, end, count; NSString *result; NSUInteger caret; } places[] = {
      {@"🚲 beforeafter", 9, NSNotFound, 2, @"🚲 before\n\ufffc\n\ufffc\nafter", 14},
      {@"before\nafter", 6, NSNotFound, 1, @"before\n\ufffc\nafter", 9},
      {@"before\nafter", 7, NSNotFound, 1, @"before\n\ufffc\nafter", 9},
      {@"before\n\nafter", 7, NSNotFound, 1, @"before\n\ufffc\nafter", 9},
      {@"before", 6, NSNotFound, 1, @"before\n\ufffc\n", 9},
      {@"", 0, NSNotFound, 1, @"\ufffc\n", 2},
      // Inside code, lists, quotes and headings: after all of it.
      {@"one\ntwo\nnext", 1, 7, 1, @"one\ntwo\n\ufffc\nnext", 10},
      {@"one\ntwo", 1, 7, 1, @"one\ntwo\n\ufffc\n", 10},
    };
    for (auto &place : places) {
      NSUInteger at = place.at, caret;
      NSString *lines = [ImageData linesIn:place.text at:&at after:place.end count:place.count caret:&caret];
      NSString *result = [place.text stringByReplacingCharactersInRange:NSMakeRange(at,0) withString:lines];
      if (![result isEqual:place.result] || caret != place.caret) { NSLog(@"%@ %lu", result, caret); abort(); }
    }
    assert(![NoteImageCodec prepare:[NSData data]]);
    for (NSString *type in @[@"public.jpeg", @"public.heic", @"public.png"]) {
      bool transparent = [type isEqual:@"public.png"];
      NSData *source = example(transparent, type);
      NSDictionary *output = [NoteImageCodec prepare:source];
      NSData *bytes = output[@"bytes"];
      assert(bytes.length && bytes.length + 45 <= 5*1024*1024);
      if (transparent) assert([output[@"type"] isEqual:@"image/png"]);
      else assert([output[@"width"] intValue] == 1024 && [output[@"height"] intValue] == 2048);
      CGImageSourceRef file = CGImageSourceCreateWithData((__bridge CFDataRef)bytes, NULL);
      NSDictionary *props = CFBridgingRelease(CGImageSourceCopyPropertiesAtIndex(file, 0, NULL));
      CFRelease(file);
      for (id key in @[(id)kCGImagePropertyGPSDictionary, (id)kCGImagePropertyExifDictionary,
                        (id)kCGImagePropertyTIFFDictionary, (id)kCGImagePropertyOrientation]) assert(!props[key]);
      CGImageRef thumbnail = [NoteImageCodec thumbnail:bytes longest:480];
      assert(thumbnail && MAX(CGImageGetWidth(thumbnail), CGImageGetHeight(thumbnail)) == 480);
      CGImageRelease(thumbnail);
      printf("%s -> %s, %lu bytes\n", type.UTF8String, [output[@"type"] UTF8String], bytes.length);
    }
    NSData *(^raw)(NSString *) = ^(NSString *value) { return [[NSData alloc] initWithBase64EncodedString:value options:0]; };
    json = [NSData dataWithContentsOfFile:@"tests/fixtures/imageFiles.json"];
    for (NSDictionary *sample in [NSJSONSerialization JSONObjectWithData:json options:0 error:nil]) {
      NSData *file = raw(sample[@"file"]), *key = raw(sample[@"key"]), *bytes = raw(sample[@"bytes"]);
      NSString *name = sample[@"id"];
      NSDictionary *opened = [NoteImageFile open:file identifier:name key:key];
      assert([opened[@"type"] isEqual:sample[@"type"]] && [opened[@"bytes"] isEqual:bytes]);
      assert([NoteImageFile open:file identifier:name.uppercaseString key:key]);
      assert(![NoteImageFile open:file identifier:NSUUID.UUID.UUIDString key:key]);
      assert(![NoteImageFile open:[file subdataWithRange:NSMakeRange(0,file.length-1)] identifier:name key:key]);
      NSMutableData *other = [key mutableCopy];
      ((uint8_t *)other.mutableBytes)[3] ^= 1;
      assert(![NoteImageFile open:file identifier:name key:other]);
      NSData *again = [NoteImageFile seal:bytes type:sample[@"type"] identifier:name key:key];
      assert(again.length == file.length && ![again isEqual:file]);
      assert([[NoteImageFile open:again identifier:name key:key][@"bytes"] isEqual:bytes]);
    }
    if (argc > 1) {
      // For JavaScript to open: NODE reads it back with lib/images/imageFile.ts.
      NSData *big = [NSMutableData dataWithLength:3000001];
      NSDate *start = NSDate.date;
      NSData *file = [NoteImageFile seal:big type:@"image/png" identifier:@"3F0C9A52-6a1e-4c0b-9a57-0d6a1a2b3c4d" key:[NSMutableData dataWithLength:32]];
      printf("3 MB sealed in %.1f ms\n", -1000*start.timeIntervalSinceNow);
      [file writeToFile:@(argv[1]) atomically:YES];
    }
    puts("Image HTML, files, orientation, metadata, dimensions and thumbnails passed");
  }
}
