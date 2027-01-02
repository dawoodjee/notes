// From the root, after checking load:
// lib=vendor/react-native-enriched-html
// clang++ -std=c++17 -fobjc-arc -framework Foundation -framework ImageIO -framework CoreGraphics -I$lib/ios tests/iosPictures.mm $lib/ios/interfaces/{ImageData,NoteImageCodec}.mm $lib/ios/extensions/StringExtension.mm -o /tmp/iosPictures && /tmp/iosPictures
#import "interfaces/ImageData.h"
#import "interfaces/NoteImageCodec.h"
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

int main() {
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
    NSString *text = @"🚲 beforeafter";
    NSRange range = NSMakeRange(9,0);
    NSString *insert = [ImageData linesIn:text range:&range code:NSMakeRange(NSNotFound,0) count:2];
    assert([insert isEqual:@"\n\ufffc\n\ufffc\n"]);
    assert([[text stringByReplacingCharactersInRange:range withString:insert] isEqual:@"🚲 before\n\ufffc\n\ufffc\nafter"]);
    text = @"one\ntwo\nnext";
    range = NSMakeRange(1,2);
    insert = [ImageData linesIn:text range:&range code:NSMakeRange(0,7) count:1];
    assert([[text stringByReplacingCharactersInRange:range withString:insert] isEqual:@"one\ntwo\n\ufffc\nnext"]);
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
    puts("Image HTML, orientation, metadata, dimensions and thumbnails passed");
  }
}
