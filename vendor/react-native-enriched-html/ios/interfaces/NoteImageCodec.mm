#import "NoteImageCodec.h"
#import <ImageIO/ImageIO.h>

@implementation NoteImageCodec
+ (CGImageRef)thumbnail:(NSData *)bytes longest:(NSUInteger)longest {
  if (!bytes.length || bytes.length > 50*1024*1024) return nil;
  CGImageSourceRef source = CGImageSourceCreateWithData((__bridge CFDataRef)bytes, NULL);
  if (!source) return nil;
  NSDictionary *props = CFBridgingRelease(CGImageSourceCopyPropertiesAtIndex(source, 0, NULL));
  double w = [props[(id)kCGImagePropertyPixelWidth] doubleValue];
  double h = [props[(id)kCGImagePropertyPixelHeight] doubleValue];
  CGImageRef result = NULL;
  if (w >= 1 && h >= 1 && w*h <= 80000000) {
    NSDictionary *options = @{(id)kCGImageSourceCreateThumbnailFromImageAlways:@YES,
        (id)kCGImageSourceCreateThumbnailWithTransform:@YES, (id)kCGImageSourceShouldCacheImmediately:@YES,
        (id)kCGImageSourceThumbnailMaxPixelSize:@(MIN(longest,MAX(w,h)))};
    result = CGImageSourceCreateThumbnailAtIndex(source, 0, (__bridge CFDictionaryRef)options);
  }
  CFRelease(source);
  return result;
}

// As in lib/images/metadata.ts, strip even metadata added by the encoder.
// Only for new, baseline JPEG or RGBA PNG output, never the source file.
static NSData *clean(NSData *data, BOOL png) {
  const uint8_t *p = (const uint8_t *)data.bytes;
  NSUInteger offset = png ? 8 : 2;
  if (data.length < offset) return nil;
  NSMutableData *result = [NSMutableData dataWithBytes:p length:offset];
  while (offset < data.length) {
    const uint8_t *chunk = p + offset;
    if (data.length-offset < (png ? 12 : 4)) return nil;
    if (!png && chunk[1] == 0xda) {
      [result appendBytes:chunk length:data.length-offset];
      break;
    }
    NSUInteger length = png ? 12UL + CFSwapInt32BigToHost(*(const uint32_t *)chunk)
                            : 2 + chunk[2]*256 + chunk[3];
    if (length > data.length-offset) return nil;
    BOOL skip = png ? (chunk[4] & 32) && memcmp(chunk+4, "tRNS", 4)
                    : (chunk[1] >= 0xe0 && chunk[1] <= 0xef) || chunk[1] == 0xfe;
    if (!skip) [result appendBytes:chunk length:length];
    offset += length;
  }
  return result;
}

static NSData *encode(CGImageRef image, NSString *type, float quality) {
  NSMutableData *data = [NSMutableData data];
  CGImageDestinationRef dest = CGImageDestinationCreateWithData((__bridge CFMutableDataRef)data,
      (__bridge CFStringRef)type, 1, NULL);
  if (!dest) return nil;
  NSDictionary *options = @{(id)kCGImageDestinationLossyCompressionQuality:@(quality)};
  CGImageDestinationAddImage(dest, image, (__bridge CFDictionaryRef)options);
  BOOL ok = CGImageDestinationFinalize(dest);
  CFRelease(dest);
  if (!ok) return nil;
  return [type isEqual:@"org.webmproject.webp"] ? data : clean(data, [type isEqual:@"public.png"]);
}

+ (NSDictionary *)prepare:(NSData *)bytes {
  NSArray *formats = CFBridgingRelease(CGImageDestinationCopyTypeIdentifiers());
  BOOL webp = [formats containsObject:@"org.webmproject.webp"];
  for (NSUInteger longest = 2048; longest; longest = longest*4/5) @autoreleasepool {
    CGImageRef thumb = [self thumbnail:bytes longest:longest];
    if (!thumb) return nil;
    size_t w = CGImageGetWidth(thumb), h = CGImageGetHeight(thumb);
    CGColorSpaceRef space = CGColorSpaceCreateWithName(kCGColorSpaceSRGB);
    CGContextRef ctx = CGBitmapContextCreate(NULL,w,h,8,w*4,space,kCGImageAlphaPremultipliedLast | kCGBitmapByteOrder32Big);
    CGColorSpaceRelease(space);
    if (!ctx) { CGImageRelease(thumb); return nil; }
    CGContextDrawImage(ctx, CGRectMake(0,0,w,h), thumb);
    CGImageRelease(thumb);
    const uint8_t *pixels = (const uint8_t *)CGBitmapContextGetData(ctx);
    BOOL alpha = NO;
    for (NSUInteger i=3; i<w*h*4; i+=4) if (pixels[i] != 255) { alpha = YES; break; }
    CGImageRef image = CGBitmapContextCreateImage(ctx);
    CGContextRelease(ctx);
    if (!image) return nil;
    NSData *png = encode(image, @"public.png", 1);
    NSData *other = webp ? encode(image, @"org.webmproject.webp", .85) : nil;
    NSString *type = @"image/webp";
    if (!other && !alpha) {
      other = encode(image, @"public.jpeg", .7);
      type = @"image/jpeg";
    }
    CGImageRelease(image);
    if (!other || (png && png.length <= other.length)) { other = png; type = @"image/png"; }
    if (!other) return nil;
    if (other.length + 45 <= 5*1024*1024)
      return @{@"type":type, @"bytes":other, @"width":@(w), @"height":@(h)};
  }
  return nil;
}
@end
