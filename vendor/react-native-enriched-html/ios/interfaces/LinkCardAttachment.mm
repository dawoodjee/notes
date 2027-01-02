#import "LinkCardAttachment.h"

@implementation LinkCardAttachment {
  LinkCard *_card;
  UIColor *_ink, *_tint, *_fill;
  UIFont *_title, *_detail;
  CGFloat _scale, _width;
  BOOL _rtl;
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

- (CGRect)attachmentBoundsForTextContainer:(NSTextContainer *)container
                      proposedLineFragment:(CGRect)line
                             glyphPosition:(CGPoint)position
                            characterIndex:(NSUInteger)index {
  CGFloat available = MAX(1, line.size.width - 2 * container.lineFragmentPadding);
  return CGRectMake(0, 0, MIN(_width, available), ceil(59 * _scale));
}

- (UIImage *)imageForBounds:(CGRect)bounds
              textContainer:(NSTextContainer *)container
             characterIndex:(NSUInteger)index {
  if (CGRectIsEmpty(bounds)) return nil;
  UIGraphicsImageRenderer *renderer = [[UIGraphicsImageRenderer alloc] initWithSize:bounds.size];
  return [renderer imageWithActions:^(UIGraphicsImageRendererContext *context) {
    CGFloat width = MAX(1, bounds.size.width - 8);
    CGRect box = CGRectMake(4, 5 * self->_scale, width, 54 * self->_scale);
    UIBezierPath *border = [UIBezierPath bezierPathWithRoundedRect:CGRectInset(box, 1, 1)
                                                     cornerRadius:16];
    [[self->_ink colorWithAlphaComponent:0.16] setStroke];
    border.lineWidth = 2;
    [border stroke];

    CGFloat side = MIN(44, MAX(0, width - 10));
    CGRect art = CGRectMake(self->_rtl ? CGRectGetMaxX(box) - 5 - side : 9,
                            CGRectGetMidY(box) - side / 2, side, side);
    [self->_fill setFill];
    [[UIBezierPath bezierPathWithRoundedRect:art cornerRadius:12] fill];
    NSString *site = self->_card.site;
    if (site.length && side > 0) {
      NSString *initial = [site substringWithRange:[site rangeOfComposedCharacterSequenceAtIndex:0]]
                              .localizedUppercaseString;
      NSDictionary *attrs = @{NSFontAttributeName:[UIFont boldSystemFontOfSize:18],
                              NSForegroundColorAttributeName:[self->_tint colorWithAlphaComponent:0.6]};
      CGSize size = [initial sizeWithAttributes:attrs];
      [initial drawAtPoint:CGPointMake(CGRectGetMidX(art) - size.width / 2,
                                      CGRectGetMidY(art) - size.height / 2) withAttributes:attrs];
    }
    if (width <= 69) return;
    NSMutableParagraphStyle *paragraph = [NSMutableParagraphStyle new];
    paragraph.lineBreakMode = NSLineBreakByTruncatingTail;
    paragraph.alignment = self->_rtl ? NSTextAlignmentRight : NSTextAlignmentLeft;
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
