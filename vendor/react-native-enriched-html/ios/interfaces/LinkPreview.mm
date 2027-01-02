#import "LinkPreview.h"
#import <CommonCrypto/CommonDigest.h>
#import <ImageIO/ImageIO.h>
#import <arpa/inet.h>
#import <netdb.h>
#include "GumboParser.h"

static const NSUInteger pictureLimit = 6 * 1024 * 1024, pageLimit = 262144;

static BOOL routable(int family, const void *address) {
  auto bytes = (const unsigned char *)address;
  int a = bytes[0], b = bytes[1];
  if (family == AF_INET6)
    return a >= 32 && a < 64 && !(a == 32 && (b == 2 ||
        (b == 1 && ((!bytes[2] && !bytes[3]) || (bytes[2] == 13 && bytes[3] == 184)))));
  return family == AF_INET && a != 0 && a != 10 && a != 127 && a < 224 &&
      !(a == 100 && b >= 64 && b < 128) && !(a == 169 && b == 254) &&
      !(a == 172 && b >= 16 && b < 32) && !(a == 192 && (b == 168 || (b == 0 && (bytes[2] == 0 || bytes[2] == 2)))) &&
      !(a == 198 && (b == 18 || b == 19));
}

// URLSession resolves independently. Reject even mixed answers before each
// request. This cannot pin the connection against a later DNS change.
static BOOL resolvesPublicly(NSURL *url) {
  addrinfo hints = {}, *answers = nullptr;
  hints.ai_socktype = SOCK_STREAM;
  if (getaddrinfo(url.host.UTF8String, nullptr, &hints, &answers)) return NO;
  BOOL ok = answers != nullptr;
  for (auto p = answers; p && ok; p = p->ai_next) {
    if (p->ai_family == AF_INET)
      ok = routable(AF_INET, &((sockaddr_in *)p->ai_addr)->sin_addr);
    else if (p->ai_family == AF_INET6)
      ok = routable(AF_INET6, &((sockaddr_in6 *)p->ai_addr)->sin6_addr);
    else ok = NO;
  }
  freeaddrinfo(answers);
  return ok;
}

// One hop, streaming decompressed bytes. Never follow the session's proposed
// request (it can carry headers); build a clean one after checking the new URL.
@interface NotesDownload : NSObject <NSURLSessionDataDelegate>
@property NSMutableData *bytes;
@property NSURL *redirect;
@property BOOL picture, accepted, truncated;
@property dispatch_semaphore_t finished;
@end

@implementation NotesDownload
- (void)URLSession:(NSURLSession *)session task:(NSURLSessionTask *)task
    willPerformHTTPRedirection:(NSHTTPURLResponse *)response newRequest:(NSURLRequest *)request
    completionHandler:(void (^)(NSURLRequest *))complete {
  self.redirect = [LinkPreview publicURL:request.URL.absoluteString];
  complete(nil);
}
- (void)URLSession:(NSURLSession *)session dataTask:(NSURLSessionDataTask *)task
    didReceiveResponse:(NSURLResponse *)response completionHandler:(void (^)(NSURLSessionResponseDisposition))complete {
  NSInteger status = [(NSHTTPURLResponse *)response statusCode];
  self.accepted = status >= 200 && status < 300 && (self.picture ?
      [response.MIMEType hasPrefix:@"image/"] && response.expectedContentLength <= (int64_t)pictureLimit :
      [response.MIMEType isEqual:@"text/html"]);
  complete(self.accepted ? NSURLSessionResponseAllow : NSURLSessionResponseCancel);
}
- (void)URLSession:(NSURLSession *)session dataTask:(NSURLSessionDataTask *)task didReceiveData:(NSData *)data {
  NSUInteger left = (self.picture ? pictureLimit : pageLimit) - self.bytes.length;
  [self.bytes appendBytes:data.bytes length:MIN(left, data.length)];
  if (data.length > left || (!self.picture && data.length == left)) {
    self.truncated = YES;
    [task cancel];
  }
}
- (void)URLSession:(NSURLSession *)session task:(NSURLSessionTask *)task didCompleteWithError:(NSError *)error {
  if (self.picture ? (self.truncated || error) : (error && !self.truncated)) self.accepted = NO;
  dispatch_semaphore_signal(self.finished);
}
@end

static NSData *readURL(NSURL *url, BOOL picture, NSURL **finalURL) {
  for (int hop = 0; url && hop < 4; hop++) {
    if (!resolvesPublicly(url)) return nil;
    NotesDownload *d = [NotesDownload new];
    d.picture = picture;
    d.finished = dispatch_semaphore_create(0);
    d.bytes = [NSMutableData data];
    NSURLSessionConfiguration *config = NSURLSessionConfiguration.ephemeralSessionConfiguration;
    config.URLCache = nil;
    config.HTTPCookieStorage = nil;
    config.HTTPShouldSetCookies = NO;
    config.URLCredentialStorage = nil;
    config.timeoutIntervalForRequest = config.timeoutIntervalForResource = 6;
    NSURLSession *session = [NSURLSession sessionWithConfiguration:config delegate:d delegateQueue:nil];
    [[session dataTaskWithURL:url] resume];
    long timeout = dispatch_semaphore_wait(d.finished, dispatch_time(DISPATCH_TIME_NOW, 7 * NSEC_PER_SEC));
    [session invalidateAndCancel];
    if (timeout) return nil;
    if (d.accepted) {
      *finalURL = url;
      return d.bytes;
    }
    url = d.redirect;
  }
  return nil;
}

static NSOperationQueue *workers() {
  static NSOperationQueue *queue;
  static dispatch_once_t once;
  dispatch_once(&once, ^{
    queue = [NSOperationQueue new];
    queue.maxConcurrentOperationCount = 2;
    queue.qualityOfService = NSQualityOfServiceUtility;
  });
  return queue;
}

static NSString *attribute(GumboElement *el, const char *name) {
  auto a = gumbo_get_attribute(&el->attributes, name);
  return a ? [NSString stringWithUTF8String:a->value] : nil;
}

@implementation LinkPreview
+ (NSURL *)publicURL:(NSString *)raw {
  if (![raw.lowercaseString hasPrefix:@"https://"] || [raw rangeOfString:@"[\\s<>\"\\\\\\x00-\\x1f]" options:NSRegularExpressionSearch].length)
    return nil;
  NSURL *url = [NSURL URLWithString:raw];
  if (![url.scheme.lowercaseString isEqual:@"https"] || !url.host.length || url.user || url.password ||
      (url.port && url.port.integerValue != 443)) return nil;
  NSString *authority = [raw componentsSeparatedByString:@"/"][2];
  if ([authority containsString:@"@"] || [authority containsString:@"%"]) return nil;
  NSString *host = url.host.lowercaseString;
  if ([host hasSuffix:@"."]) host = [host substringToIndex:host.length-1];
  in_addr ip;
  in6_addr ip6;
  if (inet_aton(host.UTF8String, &ip)) return routable(AF_INET, &ip) ? url : nil;
  if (inet_pton(AF_INET6, host.UTF8String, &ip6)) return routable(AF_INET6, &ip6) ? url : nil;
  if (![host rangeOfString:@"^(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+[a-z][a-z0-9-]*$"
                   options:NSRegularExpressionSearch].length ||
      [host rangeOfString:@"\\.(local|localhost|internal|lan|home|arpa)$"
                   options:NSRegularExpressionSearch].length) return nil;
  return url;
}

+ (NSDictionary *)metadata:(NSData *)html base:(NSURL *)base {
  if (!html.length) return @{};
  // Bound nesting too: the bundled Gumbo frees its tree recursively.
  NSUInteger length = MIN(pageLimit, html.length), tags = 0;
  for (NSUInteger i = 0; i < length; i++)
    if (((const char *)html.bytes)[i] == '<' && ++tags > 512) { length = i; break; }
  auto output = gumbo_parse_with_options(&kGumboDefaultOptions, (const char *)html.bytes, length);
  if (!output) return @{};
  NSString *title = nil, *fallback = nil, *image = nil;
  auto children = output->root->v.element.children;
  for (unsigned i = 0; i < children.length; i++) {
    auto head = (GumboNode *)children.data[i];
    if (head->type != GUMBO_NODE_ELEMENT || head->v.element.tag != GUMBO_TAG_HEAD) continue;
    auto nodes = head->v.element.children;
    for (unsigned j = 0; j < nodes.length; j++) {
      auto node = (GumboNode *)nodes.data[j];
      if (node->type != GUMBO_NODE_ELEMENT) continue;
      auto el = &node->v.element;
      if (el->tag == GUMBO_TAG_TITLE && el->children.length && !fallback) {
        auto child = (GumboNode *)el->children.data[0];
        if (child->type == GUMBO_NODE_TEXT) fallback = [NSString stringWithUTF8String:child->v.text.text];
      } else if (el->tag == GUMBO_TAG_META) {
        NSString *content = [attribute(el, "content") stringByTrimmingCharactersInSet:NSCharacterSet.whitespaceAndNewlineCharacterSet];
        NSString *property = attribute(el, "property").lowercaseString;
        if (content.length && !title && [property isEqual:@"og:title"]) title = content;
        if (content.length && !image && ([property isEqual:@"og:image"] ||
            [attribute(el, "name").lowercaseString isEqual:@"twitter:image"])) image = content;
      }
    }
  }
  gumbo_destroy_output(&kGumboDefaultOptions, output);
  title = [(title ?: fallback) stringByTrimmingCharactersInSet:NSCharacterSet.whitespaceAndNewlineCharacterSet];
  title = [title stringByReplacingOccurrencesOfString:@"\\s+" withString:@" " options:NSRegularExpressionSearch
                                              range:NSMakeRange(0, title.length)];
  if (title.length > 220) title = [title substringToIndex:[title rangeOfComposedCharacterSequenceAtIndex:220].location];
  NSMutableDictionary *fields = [NSMutableDictionary dictionary];
  if (title.length && ![title containsString:@"\uFFFC"] && ![title containsString:@"\u200B"])
    fields[@"data-notes-title"] = title;
  NSURL *art = image ? [self publicURL:[NSURL URLWithString:image relativeToURL:base].absoluteString] : nil;
  if (art) fields[@"data-notes-image"] = art.absoluteString;
  return fields;
}

+ (void)lookup:(NSString *)raw completion:(void (^)(NSDictionary *))done {
  [workers() addOperationWithBlock:^{
    NSURL *base = nil;
    NSData *html = readURL([self publicURL:raw], NO, &base);
    NSMutableDictionary *fields = [[self metadata:html base:base] mutableCopy];
    NSString *image = fields[@"data-notes-image"];
    if (image) {
      [fields removeObjectForKey:@"data-notes-image"];
      [self picture:image pixels:CGSizeMake(132,132) completion:^(CGImageRef img, NSString *url) {
        if (img) fields[@"data-notes-image"] = url;
        done(fields);
      }];
    } else dispatch_async(dispatch_get_main_queue(), ^{ done(fields); });
  }];
}

static id thumbnail(NSData *data, CGSize pixels) {
  if (!data.length || data.length > pictureLimit) return nil;
  CGImageSourceRef source = CGImageSourceCreateWithData((__bridge CFDataRef)data, NULL);
  if (!source) return nil;
  NSDictionary *props = CFBridgingRelease(CGImageSourceCopyPropertiesAtIndex(source, 0, NULL));
  CGFloat w = [props[(id)kCGImagePropertyPixelWidth] doubleValue];
  CGFloat h = [props[(id)kCGImagePropertyPixelHeight] doubleValue];
  id result = nil;
  if (w >= 1 && h >= 1 && w <= 16384 && h <= 16384) {
    CGFloat scale = MIN(1., MAX(pixels.width/w, pixels.height/h));
    NSDictionary *options = @{(id)kCGImageSourceCreateThumbnailFromImageAlways:@YES,
        (id)kCGImageSourceCreateThumbnailWithTransform:@YES, (id)kCGImageSourceShouldCacheImmediately:@YES,
        (id)kCGImageSourceThumbnailMaxPixelSize:@(MIN(1280., ceil(MAX(w,h)*scale)))};
    result = CFBridgingRelease(CGImageSourceCreateThumbnailAtIndex(source, 0, (__bridge CFDictionaryRef)options));
  }
  CFRelease(source);
  return result;
}

static NSURL *cacheFile(NSString *url) {
  NSData *bytes = [url dataUsingEncoding:NSUTF8StringEncoding];
  unsigned char digest[CC_SHA256_DIGEST_LENGTH];
  CC_SHA256(bytes.bytes, (CC_LONG)bytes.length, digest);
  NSMutableString *name = [NSMutableString string];
  for (unsigned char c : digest) [name appendFormat:@"%02x", c];
  NSURL *root = [NSFileManager.defaultManager URLsForDirectory:NSCachesDirectory inDomains:NSUserDomainMask].firstObject;
  NSURL *dir = [root URLByAppendingPathComponent:@"NotesLinkPictures" isDirectory:YES];
  [NSFileManager.defaultManager createDirectoryAtURL:dir withIntermediateDirectories:YES attributes:nil error:nil];
  return [dir URLByAppendingPathComponent:name];
}

static NSCache *pictures() {
  static NSCache *cache;
  static dispatch_once_t once;
  dispatch_once(&once, ^{ cache = [NSCache new]; cache.totalCostLimit = 16*1024*1024; });
  return cache;
}

static NSString *pictureKey(NSString *raw, CGSize pixels) {
  return [NSString stringWithFormat:@"%@|%.0fx%.0f",raw,pixels.width,pixels.height];
}

+ (id)pictureInMemory:(NSString *)raw pixels:(CGSize)pixels {
  return [pictures() objectForKey:pictureKey(raw, pixels)];
}

+ (void)picture:(NSString *)raw pixels:(CGSize)pixels completion:(void (^)(CGImageRef, NSString *))done {
  NSCache *cache = pictures();
  [workers() addOperationWithBlock:^{
    NSURL *url = [self publicURL:raw], *finalURL = url;
    NSString *key = pictureKey(raw, pixels);
    id result = [cache objectForKey:key];
    if (url && !result) {
      NSURL *file = cacheFile(raw);
      NSDate *date;
      [file getResourceValue:&date forKey:NSURLContentModificationDateKey error:nil];
      if (date && date.timeIntervalSinceNow > -604800)
        result = thumbnail([NSData dataWithContentsOfURL:file], pixels);
      if (!result) {
        NSData *data = readURL(url, YES, &finalURL);
        result = thumbnail(data, pixels);
        if (result) {
          NSDataWritingOptions options = NSDataWritingAtomic;
#if TARGET_OS_IOS
          options |= NSDataWritingFileProtectionComplete;
#endif
          [data writeToURL:file options:options error:nil];
          if (![url isEqual:finalURL]) [data writeToURL:cacheFile(finalURL.absoluteString) options:options error:nil];
        }
      }
      CGImageRef img = (__bridge CGImageRef)result;
      if (img) [cache setObject:result forKey:key cost:CGImageGetBytesPerRow(img)*CGImageGetHeight(img)];
    }
    dispatch_async(dispatch_get_main_queue(), ^{ done((__bridge CGImageRef)result, finalURL.absoluteString); });
  }];
}
@end
