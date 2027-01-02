#import "NotesPictures.h"
#import "EnrichedTextInputView.h"
#import "ImageData.h"
#import "NoteImageCodec.h"
#import "NotePictureViewer.h"
#import "StyleHeaders.h"
#import "extensions/LayoutManagerExtension.h"
#import <PhotosUI/PhotosUI.h>
#import <React/RCTEventEmitter.h>
#import <UniformTypeIdentifiers/UniformTypeIdentifiers.h>

// The editor never receives a file name or a key. A request has no relationship
// to text storage until JS returns a committed id. Confine replies and the
// cache to the main queue, and all ImageIO work to one worker.
typedef void (^Reply)(NSDictionary *);
@interface NotesPictureBridge : RCTEventEmitter
- (void)request:(NSDictionary *)message reply:(Reply)reply;
@end

static __weak NotesPictureBridge *bridge;
static NSDictionary *words;
static NSUInteger epoch;
static NSCache<NSString *, UIImage *> *cache;
static NSString *const changed = @"NotesPicturesChanged";

static dispatch_queue_t worker() {
  static dispatch_queue_t queue;
  static dispatch_once_t once;
  dispatch_once(&once, ^{ queue = dispatch_queue_create("notes.picture.codec", DISPATCH_QUEUE_SERIAL); });
  return queue;
}

static NSDictionary *prepared(NSData *source) {
  NSDictionary *picture = [NoteImageCodec prepare:source];
  if (!picture) return @{@"error":@YES};
  return @{@"width":picture[@"width"], @"height":picture[@"height"], @"type":picture[@"type"],
           @"encoded":[picture[@"bytes"] base64EncodedStringWithOptions:0]};
}

@implementation NotesPictureBridge {
  NSMutableDictionary<NSString *, Reply> *_replies;
}
RCT_EXPORT_MODULE(NotesPictures)
+ (BOOL)requiresMainQueueSetup { return YES; }
- (dispatch_queue_t)methodQueue { return dispatch_get_main_queue(); }
- (NSArray *)supportedEvents { return @[@"NotesPicture"]; }
- (NSDictionary *)constantsToExport {
  NSURL *root = [NSFileManager.defaultManager URLsForDirectory:NSApplicationSupportDirectory
                                                    inDomains:NSUserDomainMask].firstObject;
  return @{@"directory":[root URLByAppendingPathComponent:@"NoteImages" isDirectory:YES].absoluteString};
}

RCT_EXPORT_METHOD(configure:(NSDictionary *)strings) {
  bridge = self;
  words = strings;
  _replies = [NSMutableDictionary dictionary];
  cache = [NSCache new];
  cache.totalCostLimit = 32*1024*1024;
  [self refresh];
}

RCT_EXPORT_METHOD(refresh) {
  [NSNotificationCenter.defaultCenter postNotificationName:changed object:nil];
}

RCT_EXPORT_METHOD(clear) {
  epoch++;
  bridge = nil;
  [_replies removeAllObjects];
  [cache removeAllObjects];
  [self refresh];
}

- (void)request:(NSDictionary *)message reply:(Reply)reply {
  NSString *token = NSUUID.UUID.UUIDString;
  NSMutableDictionary *event = [message mutableCopy];
  event[@"token"] = token;
  _replies[token] = reply;
  [self sendEventWithName:@"NotesPicture" body:event];
}

RCT_EXPORT_METHOD(reply:(NSString *)token result:(NSDictionary *)result) {
  Reply reply = _replies[token];
  [_replies removeObjectForKey:token];
  if (reply) reply(result);
}

RCT_EXPORT_METHOD(prepare:(NSString *)encoded reuse:(BOOL)reuse resolve:(RCTPromiseResolveBlock)resolve
                  reject:(RCTPromiseRejectBlock)reject) {
  dispatch_async(worker(), ^{
    @autoreleasepool {
      NSData *data = [[NSData alloc] initWithBase64EncodedString:encoded options:0];
      if (reuse) {
        CGImageRef image = [NoteImageCodec thumbnail:data longest:2048];
        if (image) {
          resolve(@{@"width":@(CGImageGetWidth(image)), @"height":@(CGImageGetHeight(image))});
          CGImageRelease(image);
          return;
        }
      } else {
        NSDictionary *result = prepared(data);
        if (!result[@"error"]) { resolve(result); return; }
      }
      reject(@"invalid_image", @"Invalid image", nil);
    }
  });
}
@end

static void loadPicture(NSString *identifier, NSUInteger size, void (^done)(UIImage *)) {
  NSUInteger session = epoch;
  [bridge request:@{@"id":identifier} reply:^(NSDictionary *result) {
    NSString *encoded = result[@"encoded"];
    if (!encoded) { done(nil); return; }
    dispatch_async(worker(), ^{
      @autoreleasepool {
        NSData *data = [[NSData alloc] initWithBase64EncodedString:encoded options:0];
        CGImageRef cg = [NoteImageCodec thumbnail:data longest:size];
        UIImage *image = cg ? [UIImage imageWithCGImage:cg] : nil;
        if (cg) CGImageRelease(cg);
        dispatch_async(dispatch_get_main_queue(), ^{ if (session == epoch) done(image); });
      }
    });
  }];
}

@implementation NotePictureAttachment {
  ImageData *_data;
  UIColor *_ink;
  __weak NSLayoutManager *_layout;
  NSUInteger _index;
  NSString *_loading;
  BOOL _missing;
}

- (instancetype)initWithData:(ImageData *)data ink:(UIColor *)ink {
  if ((self = [super initWithData:nil ofType:nil])) {
    _data = data;
    _ink = ink ?: UIColor.labelColor;
    self.accessibilityTraits = UIAccessibilityTraitImage | UIAccessibilityTraitButton;
    self.accessibilityLabel = data.alt.length ? data.alt : words[@"image"];
    [NSNotificationCenter.defaultCenter addObserver:self selector:@selector(refresh:) name:changed object:nil];
  }
  return self;
}

- (CGRect)attachmentBoundsForTextContainer:(NSTextContainer *)container proposedLineFragment:(CGRect)line
                             glyphPosition:(CGPoint)position characterIndex:(NSUInteger)index {
  CGFloat width = MIN(MIN(MAX(1,_data.width),480), MAX(1,line.size.width-2*container.lineFragmentPadding));
  CGFloat height = width * MAX(1,_data.height) / MAX(1,_data.width);
  return CGRectMake(0,0,width,MAX(1,MIN(2048,height)));
}

- (void)redraw {
  NSTextStorage *storage = _layout.textStorage;
  if (_index < storage.length && [storage attribute:NSAttachmentAttributeName atIndex:_index effectiveRange:nil] == self)
    [_layout invalidateDisplayForCharacterRange:NSMakeRange(_index,1)];
}

- (void)refresh:(NSNotification *)notification {
  if (!_missing && !_loading && bridge) return;
  _loading = nil;
  _missing = NO;
  [self redraw];
}

- (UIImage *)imageForBounds:(CGRect)bounds textContainer:(NSTextContainer *)container characterIndex:(NSUInteger)index {
  if (CGRectIsEmpty(bounds)) return nil;
  _layout = container.layoutManager;
  _index = index;
  CGFloat scale = MIN(UIScreen.mainScreen.scale, 1440/MAX(bounds.size.width,bounds.size.height));
  NSUInteger size = MAX(1,ceil(MAX(bounds.size.width,bounds.size.height)*scale));
  NSString *key = [NSString stringWithFormat:@"%@/%lu",_data.identifier,(unsigned long)size];
  UIImage *photo = [cache objectForKey:key];
  if (!photo && !_missing && !_loading && _layout.input && bridge) {
    _loading = key;
    __weak NotePictureAttachment *weak = self;
    loadPicture(_data.identifier, size, ^(UIImage *result) {
      if (result) [cache setObject:result forKey:key
                             cost:CGImageGetBytesPerRow(result.CGImage)*CGImageGetHeight(result.CGImage)];
      NotePictureAttachment *att = weak;
      if (!att || att->_loading != key) return;
      att->_loading = nil;
      att->_missing = !result;
      if (result) [att redraw];
    });
  }
  UIGraphicsImageRendererFormat *format = [UIGraphicsImageRendererFormat preferredFormat];
  format.scale = scale;
  UIGraphicsImageRenderer *renderer = [[UIGraphicsImageRenderer alloc] initWithSize:bounds.size format:format];
  return [renderer imageWithActions:^(UIGraphicsImageRendererContext *context) {
    CGRect box = { CGPointZero, bounds.size };
    [[UIBezierPath bezierPathWithRoundedRect:box cornerRadius:16] addClip];
    [[UIColor colorWithWhite:.5 alpha:.14] setFill];
    UIRectFill(box);
    if (photo) { [photo drawInRect:box]; return; }
    NSMutableParagraphStyle *style = [NSMutableParagraphStyle new];
    style.alignment = NSTextAlignmentCenter;
    NSDictionary *attrs = @{NSFontAttributeName:[UIFont preferredFontForTextStyle:UIFontTextStyleFootnote],
        NSForegroundColorAttributeName:self->_ink, NSParagraphStyleAttributeName:style};
    NSString *label = words[@"waiting"];
    CGFloat height = ceil([label boundingRectWithSize:bounds.size options:NSStringDrawingUsesLineFragmentOrigin
                                          attributes:attrs context:nil].size.height);
    [label drawInRect:CGRectMake(0,MAX(0,(bounds.size.height-height)/2),bounds.size.width,height) withAttributes:attrs];
  }];
}
@end
