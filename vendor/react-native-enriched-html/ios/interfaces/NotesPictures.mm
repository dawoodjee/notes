#import "NotesPictures.h"
#import "EnrichedTextInputView.h"
#import "ImageData.h"
#import "LinkCard.h"
#import "NoteImageCodec.h"
#import "NoteImageFile.h"
#import "NotePictureViewer.h"
#import "StyleHeaders.h"
#import "extensions/LayoutManagerExtension.h"
#import <PhotosUI/PhotosUI.h>
#import <React/RCTEventEmitter.h>
#import <React/RCTUtils.h>
#import <UniformTypeIdentifiers/UniformTypeIdentifiers.h>

// The editor never receives a file name or a key. A request has no relationship
// to text storage until JS returns a committed id. Confine replies and the
// cache to the main queue, and all ImageIO work to one worker.
typedef void (^Reply)(NSDictionary *);
@interface NotesPictureBridge : RCTEventEmitter
- (void)request:(NSDictionary *)message reply:(Reply)reply;
- (void)prepare:(NSData *)source done:(void (^)(NSDictionary *))done;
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

static const NSUInteger MaxFile = 5*1024*1024;

static NSURL *folder() {
  NSURL *root = [NSFileManager.defaultManager URLsForDirectory:NSApplicationSupportDirectory
                                                    inDomains:NSUserDomainMask].firstObject;
  return [root URLByAppendingPathComponent:@"NoteImages" isDirectory:YES];
}

static NSURL *place(NSString *identifier) {
  return [[NSUUID alloc] initWithUUIDString:identifier] ? [folder() URLByAppendingPathComponent:identifier.lowercaseString] : nil;
}

// Whole or not at all, with the same protection and backup as the notes database: iOS's defaults.
static BOOL keep(NSData *file, NSString *identifier) {
  NSURL *url = place(identifier);
  if (!url || file.length > MaxFile) return NO;
  [NSFileManager.defaultManager createDirectoryAtURL:folder() withIntermediateDirectories:YES attributes:nil error:nil];
  return [file writeToURL:url options:NSDataWritingAtomic error:nil];
}

static NSData *decoded(NSString *value) {
  return [value isKindOfClass:NSString.class] ? [[NSData alloc] initWithBase64EncodedString:value options:0] : nil;
}

static NSDictionary *opened(NSString *identifier, NSString *key) {
  NSURL *url = place(identifier);
  NSData *file = url ? [NSData dataWithContentsOfURL:url] : nil;
  return file ? [NoteImageFile open:file identifier:identifier key:decoded(key)] : nil;
}

@implementation NotesPictureBridge {
  NSMutableDictionary<NSString *, Reply> *_replies;
  // Made smaller, and waiting for JavaScript to name them.
  NSMutableDictionary<NSString *, NSDictionary *> *_prepared;
  NSURLSession *_network;
}
RCT_EXPORT_MODULE(NotesPictures)
+ (BOOL)requiresMainQueueSetup { return YES; }
- (dispatch_queue_t)methodQueue { return dispatch_get_main_queue(); }
- (NSArray *)supportedEvents { return @[@"NotesPicture"]; }
- (NSDictionary *)constantsToExport {
  return @{@"directory":folder().absoluteString};
}

RCT_EXPORT_METHOD(configure:(NSDictionary *)strings) {
  bridge = self;
  words = strings;
  _replies = [NSMutableDictionary dictionary];
  _prepared = [NSMutableDictionary dictionary];
  [_network invalidateAndCancel];
  NSURLSessionConfiguration *plain = NSURLSessionConfiguration.ephemeralSessionConfiguration;
  // Long, for 5 MB over a slow connection. Clearing cuts it short.
  plain.timeoutIntervalForResource = 180;
  plain.URLCache = nil;
  _network = [NSURLSession sessionWithConfiguration:plain];
  cache = [NSCache new];
  cache.totalCostLimit = 64*1024*1024;
  [self refresh];
}

RCT_EXPORT_METHOD(refresh) {
  [NSNotificationCenter.defaultCenter postNotificationName:changed object:nil];
}

RCT_EXPORT_METHOD(clear) {
  epoch++;
  bridge = nil;
  [_replies removeAllObjects];
  [_prepared removeAllObjects];
  [_network invalidateAndCancel];
  _network = nil;
  [cache removeAllObjects];
  [NSNotificationCenter.defaultCenter postNotificationName:@"NotesPicturesErased" object:nil];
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

// {token, width, height}, or nil when it isn't a picture. Calls back on the main queue.
- (void)prepare:(NSData *)source done:(void (^)(NSDictionary *))done {
  NSUInteger session = epoch;
  dispatch_async(worker(), ^{
    NSDictionary *picture;
    @autoreleasepool { picture = [NoteImageCodec prepare:source]; }
    dispatch_async(dispatch_get_main_queue(), ^{
      if (!picture || session != epoch) { done(nil); return; }
      NSString *token = NSUUID.UUID.UUIDString;
      self->_prepared[token] = picture;
      done(@{@"picture":token, @"width":picture[@"width"], @"height":picture[@"height"]});
    });
  });
}

// For import. With an id, first looks whether that image is here with these very bytes.
RCT_EXPORT_METHOD(prepare:(NSString *)encoded identifier:(NSString *)identifier key:(NSString *)key
                  resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject) {
  dispatch_async(worker(), ^{
    NSData *data = decoded(encoded);
    if (key.length && [opened(identifier, key)[@"bytes"] isEqual:data]) {
      CGImageRef image = [NoteImageCodec thumbnail:data longest:2048];
      if (image) {
        resolve(@{@"same":@YES, @"width":@(CGImageGetWidth(image)), @"height":@(CGImageGetHeight(image))});
        CGImageRelease(image);
        return;
      }
    }
    dispatch_async(dispatch_get_main_queue(), ^{
      [self prepare:data done:^(NSDictionary *result) {
        if (result) resolve(result);
        else reject(@"invalid_image", @"Invalid image", nil);
      }];
    });
  });
}

// Encrypts and saves a prepared picture. Resolves with the file's size.
RCT_EXPORT_METHOD(store:(NSString *)token identifier:(NSString *)identifier key:(NSString *)key
                  resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject) {
  NSDictionary *picture = _prepared[token];
  [_prepared removeObjectForKey:token];
  dispatch_async(worker(), ^{
    NSData *file = picture ? [NoteImageFile seal:picture[@"bytes"] type:picture[@"type"] identifier:identifier key:decoded(key)] : nil;
    if (file && keep(file, identifier)) resolve(@(file.length));
    else reject(@"not_saved", @"Couldn't save the image", nil);
  });
}

// For export: {type, encoded}, or null.
RCT_EXPORT_METHOD(read:(NSString *)identifier key:(NSString *)key
                  resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject) {
  dispatch_async(worker(), ^{
    NSDictionary *picture = opened(identifier, key);
    resolve(picture ? @{@"type":picture[@"type"], @"encoded":[picture[@"bytes"] base64EncodedStringWithOptions:0]} : nil);
  });
}

static BOOL accepted(NSURLResponse *response) {
  NSInteger status = [response isKindOfClass:NSHTTPURLResponse.class] ? ((NSHTTPURLResponse *)response).statusCode : 0;
  return status >= 200 && status < 300;
}

RCT_EXPORT_METHOD(upload:(NSString *)identifier to:(NSString *)address
                  resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject) {
  NSURL *file = place(identifier), *url = [NSURL URLWithString:address];
  if (!file || !url || !_network) { reject(@"not_sent", @"Upload failed", nil); return; }
  NSMutableURLRequest *request = [NSMutableURLRequest requestWithURL:url];
  request.HTTPMethod = @"PUT";
  [request setValue:@"application/octet-stream" forHTTPHeaderField:@"Content-Type"];
  [[_network uploadTaskWithRequest:request fromFile:file completionHandler:^(NSData *data, NSURLResponse *response, NSError *error) {
    if (accepted(response) && !error) resolve(nil);
    else reject(@"not_sent", @"Upload failed", error);
  }] resume];
}

// YES when it opened and is kept, NO when the store doesn't have a good one.
RCT_EXPORT_METHOD(download:(NSString *)identifier from:(NSString *)address key:(NSString *)key
                  resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject) {
  NSURL *url = [NSURL URLWithString:address];
  if (!url || !_network) { reject(@"not_fetched", @"Download failed", nil); return; }
  NSUInteger session = epoch;
  [[_network downloadTaskWithURL:url completionHandler:^(NSURL *file, NSURLResponse *response, NSError *error) {
    if (!error && [(NSHTTPURLResponse *)response statusCode] == 404) { resolve(@NO); return; }
    NSNumber *size;
    [file getResourceValue:&size forKey:NSURLFileSizeKey error:nil];
    if (error || !accepted(response) || size.unsignedIntegerValue > MaxFile) { reject(@"not_fetched", @"Download failed", error); return; }
    NSData *bytes = [NSData dataWithContentsOfURL:file];
    dispatch_async(worker(), ^{
      if (session != epoch) { reject(@"not_fetched", @"Stopped", nil); return; }
      if (!bytes || ![NoteImageFile open:bytes identifier:identifier key:decoded(key)]) resolve(@NO);
      else if (keep(bytes, identifier)) resolve(@YES);
      else reject(@"not_saved", @"Couldn't save the image", nil);
    });
  }] resume];
}
@end

// JavaScript only hands over the key. The file is read, opened and made small on the worker.
static void loadPicture(NSString *identifier, NSUInteger size, void (^done)(UIImage *, NSData *, NSString *)) {
  NSUInteger session = epoch;
  [bridge request:@{@"id":identifier} reply:^(NSDictionary *result) {
    NSString *key = result[@"key"];
    if (!key) { done(nil, nil, nil); return; }
    dispatch_async(worker(), ^{
      @autoreleasepool {
        NSDictionary *picture = opened(identifier, key);
        NSData *data = picture[@"bytes"];
        CGImageRef cg = [NoteImageCodec thumbnail:data longest:size];
        UIImage *image = cg ? [UIImage imageWithCGImage:cg] : nil;
        if (cg) CGImageRelease(cg);
        dispatch_async(dispatch_get_main_queue(), ^{ if (session == epoch) done(image, data, picture[@"type"]); });
      }
    });
  }];
}

// Keeps pictures on neighbouring lines apart.
static const CGFloat Gap = 4;

@implementation NotePictureAttachment {
  ImageData *_data;
  UIColor *_ink;
  __weak NSLayoutManager *_layout;
  NSString *_loading;
  BOOL _missing, _shown;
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
  return CGRectMake(0,0,width,MAX(1,MIN(2048,height))+2*Gap);
}

- (BOOL)ready { return _shown; }

- (void)redraw {
  // Its place may have moved since it was drawn. The size never changes, so the layout stays.
  NSTextStorage *storage = _layout.textStorage;
  [storage enumerateAttribute:NSAttachmentAttributeName inRange:NSMakeRange(0,storage.length) options:0
      usingBlock:^(id value, NSRange range, BOOL *stop) {
    if (value != self) return;
    *stop = YES;
    [self->_layout invalidateDisplayForCharacterRange:range];
  }];
}

- (void)refresh:(NSNotification *)notification {
  // Also one drawn before the app was ready to hand over pictures.
  if (_shown && bridge) return;
  _loading = nil;
  _missing = _shown = NO;
  [self redraw];
}

- (UIImage *)imageForBounds:(CGRect)bounds textContainer:(NSTextContainer *)container characterIndex:(NSUInteger)index {
  if (CGRectIsEmpty(bounds)) return nil;
  _layout = container.layoutManager;
  CGFloat scale = MIN(UIScreen.mainScreen.scale, 1440/MAX(bounds.size.width,bounds.size.height));
  NSUInteger size = MAX(1,ceil(MAX(bounds.size.width,bounds.size.height)*scale));
  NSString *key = [NSString stringWithFormat:@"%@/%lu",_data.identifier,(unsigned long)size];
  UIImage *photo = [cache objectForKey:key];
  _shown = _shown || photo;
  if (!photo && !_missing && !_loading && _layout.input && bridge) {
    _loading = key;
    __weak NotePictureAttachment *weak = self;
    loadPicture(_data.identifier, size, ^(UIImage *result, NSData *bytes, NSString *type) {
      if (result) [cache setObject:result forKey:key
                             cost:CGImageGetBytesPerRow(result.CGImage)*CGImageGetHeight(result.CGImage)];
      NotePictureAttachment *att = weak;
      if (!att || att->_loading != key) return;
      att->_loading = nil;
      att->_missing = !result;
      att->_shown = result != nil;
      [att redraw];
    });
  }
  UIGraphicsImageRendererFormat *format = [UIGraphicsImageRendererFormat preferredFormat];
  format.scale = scale;
  UIGraphicsImageRenderer *renderer = [[UIGraphicsImageRenderer alloc] initWithSize:bounds.size format:format];
  return [renderer imageWithActions:^(UIGraphicsImageRendererContext *context) {
    CGRect box = CGRectMake(0, Gap, bounds.size.width, bounds.size.height-2*Gap);
    [[UIBezierPath bezierPathWithRoundedRect:box cornerRadius:16] addClip];
    [[UIColor colorWithWhite:.5 alpha:.14] setFill];
    UIRectFill(box);
    if (photo) { [photo drawInRect:box]; return; }
    // Not while it is only being read: nothing is waited for then.
    if (!self->_missing) return;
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

@interface NotesPictures () <PHPickerViewControllerDelegate, UIGestureRecognizerDelegate, UIDropInteractionDelegate,
                             UITextDropDelegate>
@end

@implementation NotesPictures {
  __weak EnrichedTextInputView *_input;
  __weak UITextView *_view;
  UITapGestureRecognizer *_tap;
  BOOL _opening;
}

- (instancetype)initWithInput:(EnrichedTextInputView *)input {
  if ((self = [super init])) {
    _input = input;
    _view = input.textView;
    _tap = [[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(tapped:)];
    _tap.delegate = self;
    [_view addGestureRecognizer:_tap];
    // The text view refuses pictures that come alone, and they then reach the view around it.
    [input addInteraction:[[UIDropInteraction alloc] initWithDelegate:self]];
    // Those that come with their address (from Safari) it would take as a link.
    _view.textDropDelegate = self;
  }
  return self;
}

// MARK: - Adding

- (void)pick {
  if (!_view.editable) return;
  PHPickerConfiguration *config = [PHPickerConfiguration new];
  config.filter = PHPickerFilter.imagesFilter;
  config.selectionLimit = 0;
  if (@available(iOS 15, *)) config.selection = PHPickerConfigurationSelectionOrdered;
  // Runs outside the app, so it needs no access to the library.
  PHPickerViewController *picker = [[PHPickerViewController alloc] initWithConfiguration:config];
  picker.delegate = self;
  [RCTPresentedViewController() presentViewController:picker animated:YES completion:nil];
}

- (void)picker:(PHPickerViewController *)picker didFinishPicking:(NSArray<PHPickerResult *> *)results {
  [picker dismissViewControllerAnimated:YES completion:nil];
  [self insertProviders:[results valueForKey:@"itemProvider"] at:NSMaxRange(_view.selectedRange)];
}

- (BOOL)paste:(UIPasteboard *)pasteboard {
  if (!_view.editable || !pasteboard.hasImages) return NO;
  // Copied cells and paragraphs often carry a picture of themselves. The words are what was copied.
  NSMutableArray *words = [pasteboard.strings ?: @[] mutableCopy];
  for (NSURL *url in pasteboard.URLs) [words removeObject:url.absoluteString];
  for (id html in [pasteboard valuesForPasteboardType:UTTypeHTML.identifier inItemSet:nil]) {
    NSString *text = [html isKindOfClass:NSData.class] ? [[NSString alloc] initWithData:html encoding:NSUTF8StringEncoding] : html;
    if (![text isKindOfClass:NSString.class]) continue;
    [words addObject:[text stringByReplacingOccurrencesOfString:@"(?s)<style.*?</style>|<title.*?</title>|<!--.*?-->|<[^>]*>|&nbsp;"
        withString:@"" options:NSRegularExpressionSearch range:NSMakeRange(0,text.length)]];
  }
  if ([[words componentsJoinedByString:@""] stringByTrimmingCharactersInSet:NSCharacterSet.whitespaceAndNewlineCharacterSet].length)
    return NO;
  return [self insertProviders:pasteboard.itemProviders at:NSMaxRange(_view.selectedRange)];
}

static BOOL onlyPictures(id<UIDropSession> session) {
  return [session hasItemsConformingToTypeIdentifiers:@[UTTypeImage.identifier]] &&
      ![session hasItemsConformingToTypeIdentifiers:@[UTTypePlainText.identifier, UTTypeRTF.identifier]];
}

- (BOOL)dropInteraction:(UIDropInteraction *)interaction canHandleSession:(id<UIDropSession>)session {
  return _view.editable && !session.localDragSession && onlyPictures(session);
}

- (UIDropProposal *)dropInteraction:(UIDropInteraction *)interaction sessionDidUpdate:(id<UIDropSession>)session {
  return [[UIDropProposal alloc] initWithDropOperation:UIDropOperationCopy];
}

- (void)dropInteraction:(UIDropInteraction *)interaction performDrop:(id<UIDropSession>)session {
  UITextPosition *place = [_view closestPositionToPoint:[session locationInView:_view]];
  [self drop:session at:place];
}

- (UITextDropProposal *)textDroppableView:(UIView<UITextDroppable> *)view proposalForDrop:(id<UITextDropRequest>)drop {
  if (!_view.editable || drop.isSameView || !onlyPictures(drop.dropSession)) return drop.suggestedProposal;
  UITextDropProposal *proposal = [[UITextDropProposal alloc] initWithDropOperation:UIDropOperationCopy];
  proposal.dropPerformer = UITextDropPerformerDelegate;
  return proposal;
}

- (void)textDroppableView:(UIView<UITextDroppable> *)view willPerformDrop:(id<UITextDropRequest>)drop {
  if (_view.editable && !drop.isSameView && onlyPictures(drop.dropSession)) [self drop:drop.dropSession at:drop.dropPosition];
}

- (void)drop:(id<UIDropSession>)session at:(UITextPosition *)place {
  NSInteger at = place ? [_view offsetFromPosition:_view.beginningOfDocument toPosition:place] : _view.textStorage.length;
  [self insertProviders:[session.items valueForKey:@"itemProvider"] at:at];
}

- (BOOL)insertProviders:(NSArray<NSItemProvider *> *)providers at:(NSUInteger)start {
  NSMutableArray *queue = [NSMutableArray array];
  for (NSItemProvider *item in providers)
    if ([item hasItemConformingToTypeIdentifier:UTTypeImage.identifier]) [queue addObject:item];
  if (!queue.count || !bridge) return NO;
  // Follow edits made here or by another device while pictures are prepared.
  __block NSUInteger at = start;
  __block BOOL replaced = NO;
  NSTextStorage *storage = _view.textStorage;
  id observer = [NSNotificationCenter.defaultCenter addObserverForName:NSTextStorageDidProcessEditingNotification
      object:storage queue:nil usingBlock:^(NSNotification *note) {
    if (!(storage.editedMask & NSTextStorageEditedCharacters)) return;
    NSRange now = storage.editedRange;
    NSUInteger oldEnd = NSMaxRange(now) - storage.changeInLength;
    if (!now.location && now.length == storage.length) replaced = YES;
    if (at >= oldEnd) at += storage.changeInLength;
    else if (at > now.location) at = NSMaxRange(now);
  }];
  [self prepare:queue into:[NSMutableArray array] session:epoch done:^(NSArray *pictures) {
    [NSNotificationCenter.defaultCenter removeObserver:observer];
    // A new version of the whole note keeps the caret's place, so go there.
    UITextView *view = self->_view;
    [self insert:pictures at:MIN(replaced ? NSMaxRange(view.selectedRange) : at, view.textStorage.length)];
  }];
  return YES;
}

// One at a time, so that only one full size is ever decoded.
- (void)prepare:(NSMutableArray<NSItemProvider *> *)queue into:(NSMutableArray *)pictures session:(NSUInteger)session
           done:(void (^)(NSArray *))done {
  NSItemProvider *item = queue.firstObject;
  if (!item || session != epoch) { done(session == epoch ? pictures : @[]); return; }
  [queue removeObjectAtIndex:0];
  [item loadDataRepresentationForTypeIdentifier:UTTypeImage.identifier completionHandler:^(NSData *data, NSError *error) {
    dispatch_async(dispatch_get_main_queue(), ^{
      if (session != epoch || !bridge) { done(@[]); return; }
      [bridge prepare:data done:^(NSDictionary *prepared) {
        if (session != epoch || !bridge) { done(@[]); return; }
        // The file and its row are saved before the note may mention it.
        [bridge request:prepared ?: @{@"error":@YES} reply:^(NSDictionary *result) {
          if (result[@"id"]) {
            ImageData *image = [ImageData new];
            image.uri = [@"notes-image:" stringByAppendingString:result[@"id"]];
            image.alt = @"";
            image.width = [result[@"width"] doubleValue];
            image.height = [result[@"height"] doubleValue];
            if (image.identifier) [pictures addObject:image];
          }
          [self prepare:queue into:pictures session:session done:done];
        }];
      }];
    });
  }];
}

// The end of the list, quote, heading or code around a place, where web puts a picture too. NSNotFound in plain text.
- (NSUInteger)endOfBlockAt:(NSUInteger)at {
  NSTextStorage *s = _view.textStorage;
  NSRange line = [s.string paragraphRangeForRange:NSMakeRange(at,0)];
  for (NSArray *kinds in @[@[@(CodeBlock)], @[@(BlockQuote)],
                           @[@(UnorderedList),@(OrderedList),@(CheckboxList),@(DashedList)],
                           @[@(H1)],@[@(H2)],@[@(H3)],@[@(H4)],@[@(H5)],@[@(H6)]]) {
    BOOL (^inside)(NSRange) = ^BOOL(NSRange range) {
      // A last line without text, such as a new note's title, has its style only in what is typed next.
      if (!range.length && self->_view.selectedRange.location != range.location) return NO;
      for (NSNumber *kind in kinds) if ([self->_input.stylesDict[kind] detect:range]) return YES;
      return NO;
    };
    if (!inside(line)) continue;
    while (NSMaxRange(line) < s.length) {
      NSRange next = [s.string paragraphRangeForRange:NSMakeRange(NSMaxRange(line),0)];
      if ([kinds[0] integerValue] >= H1 || !inside(next)) break;
      line = next;
    }
    NSUInteger end = NSMaxRange(line);
    return line.length && [s.string characterAtIndex:end-1] == '\n' ? end-1 : end;
  }
  return NSNotFound;
}

- (void)insert:(NSArray<ImageData *> *)pictures at:(NSUInteger)at {
  if (!pictures.count || !_view.window || !_view.editable) return;
  if (_view.markedTextRange) [_view unmarkText];
  at = MIN(at, _view.textStorage.length);
  NSUInteger end = [self endOfBlockAt:at], caret;
  NSString *lines = [ImageData linesIn:_view.textStorage.string at:&at after:end count:pictures.count caret:&caret];
  NSMutableDictionary *plain = [_input->defaultTypingAttributes mutableCopy];
  NSMutableAttributedString *text = [[NSMutableAttributedString alloc] initWithString:lines attributes:plain];
  // The break that ends the line before belongs to that line.
  if ([lines hasPrefix:@"\n"]) {
    BOOL empty = !at || [_view.textStorage.string characterAtIndex:at-1] == '\n';
    NSMutableDictionary *before = [(empty ? _view.typingAttributes :
        [_view.textStorage attributesAtIndex:at-1 effectiveRange:nil]) mutableCopy];
    for (NSString *key in @[LinkCardKey, NSAttachmentAttributeName, @"EnrichedImage", @"EnrichedManualLink", @"EnrichedAutomaticLink"])
      [before removeObjectForKey:key];
    [text setAttributes:before range:NSMakeRange(0,1)];
  }
  _input.blockEmitting = YES;
  [_view.textStorage insertAttributedString:text atIndex:at];
  NSUInteger from = at;
  for (ImageData *picture in pictures) {
    NSRange place = [_view.textStorage.string rangeOfString:@"\uFFFC" options:NSLiteralSearch
                                                     range:NSMakeRange(from, at+lines.length-from)];
    [self write:picture at:place.location];
    from = NSMaxRange(place);
  }
  [_input.attributesManager addDirtyRange:NSMakeRange(at, lines.length)];
  if (!_view.isFirstResponder) [_view becomeFirstResponder];
  _view.selectedRange = NSMakeRange(MIN(caret, _view.textStorage.length), 0);
  if (caret >= _view.textStorage.length) _view.typingAttributes = plain;
  _input.blockEmitting = NO;
  [_input pictureEdited];
  // Once the editor has laid itself out again and knows its new height.
  __weak UITextView *view = _view;
  dispatch_after(dispatch_time(DISPATCH_TIME_NOW, NSEC_PER_SEC/10), dispatch_get_main_queue(), ^{
    if (view.selectedTextRange) [view scrollRectToVisible:[view caretRectForPosition:view.selectedTextRange.end] animated:YES];
  });
}

- (void)write:(ImageData *)picture at:(NSUInteger)index {
  StylePair *pair = [StylePair new];
  pair.rangeValue = [NSValue valueWithRange:NSMakeRange(index,1)];
  pair.styleValue = picture;
  [_input.stylesDict[@(Image)] reapplyFromStylePair:pair];
}

// MARK: - Opening

- (ImageData *)pictureAt:(CGPoint)p index:(NSUInteger *)index {
  if (!_view.textStorage.length) return nil;
  NSLayoutManager *layout = _view.layoutManager;
  CGPoint point = CGPointMake(p.x-_view.textContainerInset.left, p.y-_view.textContainerInset.top);
  NSUInteger glyph = [layout glyphIndexForPoint:point inTextContainer:_view.textContainer];
  if (glyph >= layout.numberOfGlyphs) return nil;
  *index = [layout characterIndexForGlyphAtIndex:glyph];
  ImageData *image = [_view.textStorage attribute:@"EnrichedImage" atIndex:*index effectiveRange:nil];
  if (!image.identifier) return nil;
  CGRect box = [layout boundingRectForGlyphRange:NSMakeRange(glyph,1) inTextContainer:_view.textContainer];
  return CGRectContainsPoint(box, point) ? image : nil;
}

- (BOOL)gestureRecognizer:(UIGestureRecognizer *)gr shouldReceiveTouch:(UITouch *)touch {
  NSUInteger index;
  ImageData *image = _view.markedTextRange ? nil : [self pictureAt:[touch locationInView:_view] index:&index];
  // Nothing to open while it waits for the other device, so the touch stays the text's.
  return image && [[_view.textStorage attribute:NSAttachmentAttributeName atIndex:index effectiveRange:nil] ready];
}

- (BOOL)gestureRecognizer:(UIGestureRecognizer *)gr shouldBeRequiredToFailByGestureRecognizer:(UIGestureRecognizer *)other {
  // The text view would place the caret, and bring up the keyboard, behind the picture.
  return [NSStringFromClass(other.class) containsString:@"Tap"];
}

- (void)tapped:(UITapGestureRecognizer *)tap {
  NSUInteger index;
  ImageData *image = [self pictureAt:[tap locationInView:_view] index:&index];
  if (!image || _opening) return;
  _opening = YES;
  __weak NotesPictures *weak = self;
  loadPicture(image.identifier, 2048, ^(UIImage *photo, NSData *bytes, NSString *type) {
    NotesPictures *owner = weak;
    if (!owner) return;
    owner->_opening = NO;
    if (!photo || !owner->_view.window) return;
    NotePictureViewer *viewer = [[NotePictureViewer alloc] initWithPicture:photo bytes:bytes type:type
        description:image.alt editable:owner->_view.editable text:words finish:^(NSString *alt) {
      [weak change:image near:index description:alt];
    }];
    [RCTPresentedViewController() presentViewController:viewer animated:YES completion:nil];
  });
}

// The note may have changed under the viewer. The same image, or nothing.
- (void)change:(ImageData *)image near:(NSUInteger)near description:(NSString *)alt {
  NSTextStorage *s = _view.textStorage;
  __block NSUInteger found = NSNotFound, distance = NSUIntegerMax;
  [s enumerateAttribute:@"EnrichedImage" inRange:NSMakeRange(0,s.length)
                options:NSAttributedStringEnumerationLongestEffectiveRangeNotRequired
             usingBlock:^(ImageData *value, NSRange range, BOOL *stop) {
    if (![value.identifier isEqual:image.identifier]) return;
    for (NSUInteger i = range.location; i < NSMaxRange(range); i++) {
      NSUInteger away = i > near ? i-near : near-i;
      if (away < distance) { distance = away; found = i; }
    }
  }];
  if (found == NSNotFound || !_view.editable) return;
  if (_view.markedTextRange) [_view unmarkText];
  _input.blockEmitting = YES;
  if (alt) {
    ImageData *next = [ImageData new];
    next.uri = image.uri;
    next.width = image.width;
    next.height = image.height;
    next.alt = alt;
    [self write:next at:found];
    [_input.attributesManager addDirtyRange:NSMakeRange(found,1)];
  } else {
    // Alone on its line, the line goes too.
    NSRange line = [s.string paragraphRangeForRange:NSMakeRange(found,1)];
    NSRange gone = line.length == 2 && line.location == found ? line : NSMakeRange(found,1);
    [s replaceCharactersInRange:gone withString:@""];
    _view.selectedRange = NSMakeRange(MIN(gone.location, s.length), 0);
    [_input.attributesManager addDirtyRange:NSMakeRange(MIN(gone.location, s.length), 0)];
    [_input.stylesDict[@(Image)] removeTyping];
  }
  _input.blockEmitting = NO;
  [_input pictureEdited];
}
@end
