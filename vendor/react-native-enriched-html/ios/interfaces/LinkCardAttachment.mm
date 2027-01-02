#import "LinkCardAttachment.h"

#import "LinkPreview.h"
#import "extensions/LayoutManagerExtension.h"

@protocol NotesPictureHost
- (void)redrawPicture:(NSTextAttachment *)attachment;
@end

@implementation LinkCardAttachment {
  LinkCard *_card;
  UIColor *_ink, *_tint, *_fill;
  UIFont *_title, *_detail;
  CGFloat _scale, _width;
  BOOL _rtl, _requested;
  UIImage *_photo;
}

- (instancetype)initWithCard:(LinkCard *)card
                         ink:(UIColor *)ink
                        tint:(UIColor *)tint
                        fill:(UIColor *)fill
                      traits:(UITraitCollection *)traits
                     scaling:(BOOL)scaling {
  if ((self = [super initWithData:nil ofType:nil])) {
    _card = card;
    _ink = ink ?: UIColor.labelColor;
    _tint = tint ?: UIColor.linkColor;
    _fill = fill ?: UIColor.secondarySystemBackgroundColor;
    _rtl = traits.layoutDirection == UITraitEnvironmentLayoutDirectionRightToLeft;
    _scale = scaling ? [UIFontMetrics.defaultMetrics scaledValueForValue:54
                                           compatibleWithTraitCollection:traits] / 54 : 1;
    _title = [UIFont boldSystemFontOfSize:14 * _scale];
    _detail = [UIFont systemFontOfSize:12 * _scale];
    CGFloat title = [card.caption sizeWithAttributes:@{NSFontAttributeName:_title}].width;
    CGFloat detail = [card.site sizeWithAttributes:@{NSFontAttributeName:_detail}].width;
    _width = ceil(MAX(200, 72 + MAX(title, detail))) + 8;
    self.accessibilityLabel = [NSString localizedStringWithFormat:
        NSLocalizedString(@"Link, %@", @"Link preview followed by its title"), card.caption];
    self.accessibilityTraits = UIAccessibilityTraitLink;
  }
  return self;
}

- (CGSize)picturePixels:(NSTextContainer *)container {
  BOOL wide = [_card.link.notes[@"data-notes-layout"] isEqual:@"square"];
  CGFloat scale = UIScreen.mainScreen.scale;
  CGFloat width = wide ? MIN(480, MAX(1, container.size.width - 8)) : 44;
  return CGSizeMake(width * scale, (wide ? width * 9/16 : width) * scale);
}

- (CGRect)attachmentBoundsForTextContainer:(NSTextContainer *)container
                      proposedLineFragment:(CGRect)line
                             glyphPosition:(CGPoint)position
                            characterIndex:(NSUInteger)index {
  CGFloat available = MAX(1, line.size.width - 2 * container.lineFragmentPadding);
  // A picture already in memory shows from the first layout, or a Wide card would
  // start small and push the text down after every undo and paste.
  NSString *url = _card.link.notes[@"data-notes-image"];
  if (!_photo && !_requested && url.length) {
    id ready = [LinkPreview pictureInMemory:url pixels:[self picturePixels:container]];
    if (ready) {
      _photo = [UIImage imageWithCGImage:(__bridge CGImageRef)ready];
      _requested = YES;
    }
  }
  if (_photo && [_card.link.notes[@"data-notes-layout"] isEqual:@"square"]) {
    CGFloat width = MIN(480, MAX(1, available - 8));
    return CGRectMake(0, 0, MIN(available, width + 8), width * 9 / 16 + 5);
  }
  return CGRectMake(0, 0, MIN(_width, available), ceil(59 * _scale));
}

- (UIImage *)imageForBounds:(CGRect)bounds
              textContainer:(NSTextContainer *)container
             characterIndex:(NSUInteger)index {
  if (CGRectIsEmpty(bounds)) return nil;
  BOOL wide = [_card.link.notes[@"data-notes-layout"] isEqual:@"square"];
  NSString *url = _card.link.notes[@"data-notes-image"];
  if (!_requested && url.length && container.layoutManager.input) {
    _requested = YES;
    CGSize pixels = [self picturePixels:container];
    __weak LinkCardAttachment *weak = self;
    __weak id<NotesPictureHost> host = container.layoutManager.input;
    [LinkPreview picture:url pixels:pixels completion:^(CGImageRef image, NSString *address) {
      LinkCardAttachment *attachment = weak;
      if (!image || !attachment) return;
      attachment->_photo = [UIImage imageWithCGImage:image];
      [host redrawPicture:attachment];
    }];
  }
  UIGraphicsImageRenderer *renderer = [[UIGraphicsImageRenderer alloc] initWithSize:bounds.size];
  return [renderer imageWithActions:^(UIGraphicsImageRendererContext *context) {
    CGFloat width = MAX(1, bounds.size.width - 8);
    CGRect box = CGRectMake(4, 5 * self->_scale, width, 54 * self->_scale);
    BOOL banner = wide && self->_photo;
    if (banner) box = CGRectMake(4, 5, width, MAX(1, bounds.size.height - 5));
    UIBezierPath *border = [UIBezierPath bezierPathWithRoundedRect:CGRectInset(box, 1, 1)
                                                     cornerRadius:16];
    border.lineWidth = 2;

    CGFloat side = MIN(44, MAX(0, width - 10));
    CGRect art = CGRectMake(self->_rtl ? CGRectGetMaxX(box) - 5 - side : 9,
                            CGRectGetMidY(box) - side / 2, side, side);
    if (banner) art = box;
    [self->_fill setFill];
    [[UIBezierPath bezierPathWithRoundedRect:art cornerRadius:12] fill];
    NSString *site = self->_card.site;
    if (self->_photo && art.size.width > 0) {
      CGContextRef ctx = context.CGContext;
      CGContextSaveGState(ctx);
      [[UIBezierPath bezierPathWithRoundedRect:art cornerRadius:banner ? 16 : 12] addClip];
      CGSize source = self->_photo.size;
      CGFloat factor = MAX(art.size.width/source.width, art.size.height/source.height);
      CGFloat w = source.width*factor, h = source.height*factor;
      [self->_photo drawInRect:CGRectMake(CGRectGetMidX(art)-w/2, CGRectGetMidY(art)-h/2,w,h)];
      if (banner) {
        CGFloat colors[] = {0,0,0,0, 0,0,0,0.78};
        CGColorSpaceRef space = CGColorSpaceCreateDeviceRGB();
        CGGradientRef fade = CGGradientCreateWithColorComponents(space, colors, NULL, 2);
        CGContextDrawLinearGradient(ctx, fade, CGPointMake(0,art.origin.y+art.size.height*0.48),
                                     CGPointMake(0,CGRectGetMaxY(art)), 0);
        CGGradientRelease(fade);
        CGColorSpaceRelease(space);
      }
      CGContextRestoreGState(ctx);
    } else if (site.length && side > 0) {
      NSString *initial = [site substringWithRange:[site rangeOfComposedCharacterSequenceAtIndex:0]]
                              .localizedUppercaseString;
      NSDictionary *attrs = @{NSFontAttributeName:[UIFont boldSystemFontOfSize:18],
                              NSForegroundColorAttributeName:[self->_tint colorWithAlphaComponent:0.6]};
      CGSize size = [initial sizeWithAttributes:attrs];
      [initial drawAtPoint:CGPointMake(CGRectGetMidX(art) - size.width / 2,
                                      CGRectGetMidY(art) - size.height / 2) withAttributes:attrs];
    }
    // Last: drawing text changes the stroke colour.
    [[self->_ink colorWithAlphaComponent:0.16] setStroke];
    [border stroke];
    if (width <= 69) return;
    NSMutableParagraphStyle *paragraph = [NSMutableParagraphStyle new];
    paragraph.lineBreakMode = NSLineBreakByTruncatingTail;
    paragraph.alignment = self->_rtl ? NSTextAlignmentRight : NSTextAlignmentLeft;
    if (banner) {
      [self->_card.caption drawInRect:CGRectMake(15, CGRectGetMaxY(box) - 12 - self->_title.ascender,
                                                width-22, ceil(self->_title.lineHeight))
        withAttributes:@{NSFontAttributeName:self->_title, NSForegroundColorAttributeName:UIColor.whiteColor,
                         NSParagraphStyleAttributeName:paragraph}];
      return;
    }
    CGFloat x = box.origin.x + (self->_rtl ? 10 : 59);
    void (^draw)(NSString *, UIFont *, UIColor *, CGFloat) =
        ^(NSString *text, UIFont *font, UIColor *color, CGFloat baseline) {
      [text drawInRect:CGRectMake(x, box.origin.y + baseline * self->_scale - font.ascender,
                                  width - 69, ceil(font.lineHeight))
        withAttributes:@{NSFontAttributeName:font, NSForegroundColorAttributeName:color,
                         NSParagraphStyleAttributeName:paragraph}];
    };
    draw(self->_card.caption, self->_title, self->_ink, 24);
    draw(site, self->_detail, [self->_ink colorWithAlphaComponent:0.6], 40);
  }];
}
@end
