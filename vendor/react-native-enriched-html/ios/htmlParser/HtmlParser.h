#pragma once
#import "interfaces/EnrichedViewHost.h"
#import <UIKit/UIKit.h>

@class EnrichedConfig;

@interface HtmlParser : NSObject
+ (NSString *_Nullable)initiallyProcessHtml:(NSString *_Nonnull)html
                          useHtmlNormalizer:(BOOL)useHtmlNormalizer;
// Vendored (patch 0022): the same, for a paste -- external HTML keeps only
// the app's highlight of its styling (GumboParser::normalizePastedHtml).
+ (NSString *_Nullable)initiallyProcessHtml:(NSString *_Nonnull)html
                          useHtmlNormalizer:(BOOL)useHtmlNormalizer
                                     pasted:(BOOL)pasted;
+ (NSArray *_Nonnull)getTextAndStylesFromHtml:(NSString *_Nonnull)fixedHtml
                                       config:(EnrichedConfig *_Nullable)config;
// NSNotFound leaves the read-only viewer on the ordinary link path.
+ (NSArray *_Nonnull)getTextAndStylesFromHtml:(NSString *_Nonnull)fixedHtml
                                     cardsFrom:(NSUInteger)firstCard;
+ (NSString *_Nonnull)parseToHtmlFromRange:(NSRange)range
                                      host:(id<EnrichedViewHost>)host;
@end
