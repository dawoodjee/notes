#import "NotesLinks.h"
#import "EnrichedTextInputView.h"
#import "LinkCard.h"
#import "LinkPreview.h"
#import "StyleHeaders.h"
#import "extensions/StringExtension.h"
#import "htmlParser/HtmlParser.h"

// Native ranges never leave this controller. JS receives the expanded
// offsets for the UI and an opaque ticket for this precise occurrence.
@interface NotesLinks () <UIGestureRecognizerDelegate, UIToolTipInteractionDelegate>
@end

@implementation NotesLinks {
  __weak EnrichedTextInputView *_input;
  __weak UITextView *_view;
  NSString *_style, *_ticket;
  NSRange _range, _swipeRange;
  NSAttributedString *_snapshot;
  UITapGestureRecognizer *_tap, *_doubleTap, *_secondary;
  UIPanGestureRecognizer *_swipe;
  NSTimeInterval _downAt;
  CGPoint _downPoint;
}

- (instancetype)initWithInput:(EnrichedTextInputView *)input {
  if ((self = [super init])) {
    _input = input;
    _view = input.textView;
    _tap = [[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(tapped:)];
    _doubleTap = [[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(tapped:)];
    _doubleTap.numberOfTapsRequired = 2;
    [_tap requireGestureRecognizerToFail:_doubleTap];
    _secondary = [[UITapGestureRecognizer alloc] initWithTarget:self action:@selector(tapped:)];
    _secondary.buttonMaskRequired = UIEventButtonMaskSecondary;
    _secondary.allowedTouchTypes = @[@(UITouchTypeIndirectPointer)];
    _swipe = [[UIPanGestureRecognizer alloc] initWithTarget:self action:@selector(swiped:)];
    _swipe.maximumNumberOfTouches = 1;
    _swipe.allowedTouchTypes = @[@(UITouchTypeDirect)];
    for (UIGestureRecognizer *gr in @[_tap, _doubleTap, _secondary, _swipe]) {
      gr.delegate = self;
      gr.cancelsTouchesInView = NO;
      [_view addGestureRecognizer:gr];
    }
    UIToolTipInteraction *hover = [UIToolTipInteraction new];
    hover.delegate = self;
    [_view addInteraction:hover];
  }
  return self;
}

- (BOOL)enabled { return _style.length > 0; }

- (LinkData *)linkAt:(NSUInteger)i range:(NSRange *)range {
  NSTextStorage *s = _view.textStorage;
  if (i >= s.length) return nil;
  LinkCard *card = [s attribute:LinkCardKey atIndex:i effectiveRange:nil];
  if (card) {
    *range = NSMakeRange(i,1);
    return card.link;
  }
  LinkStyle *links = _input.stylesDict[@(Link)];
  LinkData *data = [links getLinkDataAt:i];
  if (data) *range = [links getFullLinkRangeAt:i];
  return data;
}

- (CGRect)rect:(NSRange)range {
  NSLayoutManager *layout = _view.layoutManager;
  if (!range.length)
    return [_view caretRectForPosition:[_view positionFromPosition:_view.beginningOfDocument offset:range.location]];
  NSRange glyphs = [layout glyphRangeForCharacterRange:range actualCharacterRange:nil];
  CGRect box = [layout boundingRectForGlyphRange:glyphs inTextContainer:_view.textContainer];
  return CGRectOffset(box, _view.textContainerInset.left, _view.textContainerInset.top);
}

- (LinkData *)hit:(CGPoint)p range:(NSRange *)range {
  if (!self.enabled || !_view.textStorage.length) return nil;
  UIEdgeInsets inset = _view.textContainerInset;
  CGPoint point = CGPointMake(p.x-inset.left, p.y-inset.top);
  NSLayoutManager *layout = _view.layoutManager;
  NSUInteger glyph = [layout glyphIndexForPoint:point inTextContainer:_view.textContainer];
  if (glyph >= layout.numberOfGlyphs) return nil;
  NSUInteger i = [layout characterIndexForGlyphAtIndex:glyph];
  LinkData *link = [self linkAt:i range:range];
  if (!link) return nil;
  CGRect bounds = [layout boundingRectForGlyphRange:NSMakeRange(glyph,1) inTextContainer:_view.textContainer];
  if ([_view.textStorage attribute:LinkCardKey atIndex:i effectiveRange:nil])
    bounds = CGRectInset(bounds,4,2);
  return CGRectContainsPoint(bounds, point) ? link : nil;
}

- (UIToolTipConfiguration *)toolTipInteraction:(UIToolTipInteraction *)interaction configurationAtPoint:(CGPoint)point {
  NSRange range;
  LinkData *link = [self hit:point range:&range];
  return link ? [UIToolTipConfiguration configurationWithToolTip:link.url inRect:[self rect:range]] : nil;
}

- (BOOL)gestureRecognizer:(UIGestureRecognizer *)gr shouldReceiveTouch:(UITouch *)touch {
  if (_view.selectedRange.length || _view.markedTextRange) return NO;
  NSRange range;
  if (![self hit:[touch locationInView:_view] range:&range]) return NO;
  if (gr == _swipe) {
    CGFloat x = [touch locationInView:nil].x;
    if (!_view.editable || x < 24 || x > _view.window.bounds.size.width - 24 ||
        [_input isListLineAtPoint:[touch locationInView:_input]]) return NO;
    _swipeRange = range;
    _downAt = NSProcessInfo.processInfo.systemUptime;
    _downPoint = [touch locationInView:_view.window];
  }
  return YES;
}

// A swipe that belongs to the page around the editor, such as iPadOS's swipe back.
- (BOOL)isPageSwipe:(UIGestureRecognizer *)other {
  return [other isKindOfClass:UIPanGestureRecognizer.class] && other.view && ![other.view isDescendantOfView:_view];
}

- (BOOL)gestureRecognizer:(UIGestureRecognizer *)gr
    shouldRecognizeSimultaneouslyWithGestureRecognizer:(UIGestureRecognizer *)other {
  if (gr == _swipe && [self isPageSwipe:other]) return NO;
  return gr != _doubleTap && gr != _secondary && other != _doubleTap;
}

- (BOOL)gestureRecognizer:(UIGestureRecognizer *)gr shouldBeRequiredToFailByGestureRecognizer:(UIGestureRecognizer *)other {
  // Otherwise one swipe changes the card's style and leaves the note.
  if (gr == _swipe) return [self isPageSwipe:other];
  if (other == _tap || other == _secondary || other == _doubleTap) return NO;
  // The text view selects what is double-tapped with a recognizer that isn't always a UITapGestureRecognizer.
  // If it ran too, the card would be left selected and the next key would replace it.
  if (gr == _doubleTap && [NSStringFromClass(other.class) containsString:@"Tap"]) return YES;
  return gr == _secondary && [other isKindOfClass:UITapGestureRecognizer.class] &&
      ((UITapGestureRecognizer *)other).numberOfTapsRequired >= 2;
}

- (void)tapped:(UITapGestureRecognizer *)tap {
  CGPoint p = [tap locationInView:_view];
  NSRange range;
  if (![self hit:p range:&range]) return;
  BOOL open = tap == _doubleTap || (tap.modifierFlags & (UIKeyModifierCommand | UIKeyModifierControl));
  if (_view.editable && tap == _tap && !open) {
    UITextPosition *pos = [_view closestPositionToPoint:p];
    NSUInteger i = [_view offsetFromPosition:_view.beginningOfDocument toPosition:pos];
    if ([_view.textStorage attribute:LinkCardKey atIndex:range.location effectiveRange:nil]) i = NSMaxRange(range);
    _view.selectedRange = NSMakeRange(MAX(range.location, MIN(NSMaxRange(range), i)), 0);
  }
  [self show:tap == _secondary ? @"menu" : open ? @"open" : @"popup" range:range];
}

- (BOOL)gestureRecognizerShouldBegin:(UIGestureRecognizer *)gr {
  if (gr != _swipe) return YES;
  CGPoint delta = [_swipe translationInView:_view.window];
  return fabs(delta.x) > 2 * fabs(delta.y);
}

- (void)swiped:(UIPanGestureRecognizer *)swipe {
  if (swipe.state != UIGestureRecognizerStateEnded || _view.selectedRange.length || _view.markedTextRange ||
      NSProcessInfo.processInfo.systemUptime - _downAt > 0.5) return;
  // From where the finger landed: translationInView starts again at zero once the swipe is recognized,
  // so a fast swipe that arrives in one piece would count as no movement.
  CGPoint now = [swipe locationInView:_view.window];
  CGPoint delta = CGPointMake(now.x-_downPoint.x, now.y-_downPoint.y);
  if (fabs(delta.x) < 48 || fabs(delta.x) < 2 * fabs(delta.y)) return;
  NSRange range;
  if ([self linkAt:_swipeRange.location range:&range] && NSEqualRanges(range, _swipeRange)) {
    [[UISelectionFeedbackGenerator new] selectionChanged];
    [self show:delta.x < 0 ? @"next" : @"previous" range:range];
  }
}

- (void)editSelection {
  NSRange range = _view.selectedRange, found;
  if ([self linkAt:range.location range:&found] ||
      (!range.length && range.location && [self linkAt:range.location-1 range:&found]))
    range = found;
  else if (!_view.editable) return;
  [self show:_view.editable ? @"edit" : @"popup" range:range];
}

- (void)dismiss {
  if (!_ticket) return;
  _ticket = nil;
  _snapshot = nil;
  [_input emitNotesLink:@{@"action":@"dismiss"}];
}

- (void)show:(NSString *)action range:(NSRange)range {
  NSTextStorage *s = _view.textStorage;
  if (!self.enabled || NSMaxRange(range) > s.length || _view.markedTextRange) return;
  NSRange found;
  LinkData *link = [self linkAt:range.location range:&found];
  NSString *words = [s notesTextInRange:range];
  if ([words rangeOfCharacterFromSet:NSCharacterSet.newlineCharacterSet].length ||
      [words containsString:@"\uFFFC"]) return;
  if ([link originalHTMLForLabel:words]) words = link.sourceCard.link.text;
  CGRect box = [_view convertRect:[self rect:range] toView:nil];
  NSRange visible = [s notesRange:range];
  _range = range;
  _ticket = NSUUID.UUID.UUIDString;
  _snapshot = [s attributedSubstringFromRange:range];
  [_input emitNotesLink:@{@"id":_ticket, @"action":action, @"url":link.url ?: @"",
      @"words":words, @"fields":link.notes ?: @{}, @"editable":@(_view.editable),
      @"style":link.notes[@"data-notes-layout"] ?: ([words isEqual:link.url] ? @"url" : _style),
      @"from":@(visible.location), @"to":@(NSMaxRange(visible)),
      @"rect":@{@"left":@(CGRectGetMinX(box)), @"top":@(CGRectGetMinY(box)),
                @"right":@(CGRectGetMaxX(box)), @"bottom":@(CGRectGetMaxY(box))}}];
}

- (void)command:(NSString *)payload {
  NSDictionary *args = [NSJSONSerialization JSONObjectWithData:[payload dataUsingEncoding:NSUTF8StringEncoding]
                                                       options:0 error:nil];
  if (args[@"defaultStyle"]) { _style = args[@"defaultStyle"]; return; }
  if (![_ticket isEqual:args[@"id"]] || NSMaxRange(_range) > _view.textStorage.length ||
      ![_snapshot isEqualToAttributedString:[_view.textStorage attributedSubstringFromRange:_range]]) return;
  _ticket = nil;
  _snapshot = nil;
  [self changeRange:_range to:args[@"change"] == NSNull.null ? nil : args[@"change"]];
}

- (BOOL)typedSpaceAt:(NSRange)caret {
  if (!self.enabled || caret.length || !caret.location || _view.markedTextRange) return NO;
  NSTextStorage *s = _view.textStorage;
  NSRange token = [s.string rangeOfString:@"[^\\s\\u200B\\uFFFC]+$" options:NSRegularExpressionSearch
                                   range:NSMakeRange(0,caret.location)];
  if (!token.length || NSMaxRange(token) != caret.location ||
      [_input.stylesDict[@(Link)] any:token] || [_input.stylesDict[@(InlineCode)] any:token] ||
      [_input.stylesDict[@(CodeBlock)] any:token]) return NO;
  NSString *word = [s.string substringWithRange:token];
  NSString *raw = [word stringByReplacingOccurrencesOfString:@"[.,;:!?'\"\\u2019]+$" withString:@""
      options:NSRegularExpressionSearch range:NSMakeRange(0, word.length)];
  NSString *url = [LinkData typedAddress:raw];
  if (!url) return NO;
  token.length = raw.length;
  return [self replace:token change:@{@"url":url, @"style":_style} preview:nil
               spaceAt:caret.location];
}

- (void)changeRange:(NSRange)range to:(NSDictionary *)change {
  NSRange whole;
  if ([self linkAt:range.location range:&whole] && NSMaxRange(range) <= NSMaxRange(whole)) {
    range = whole;
  } else if (!range.length && range.location &&
             [_view.textStorage attribute:LinkCardKey atIndex:range.location-1 effectiveRange:nil]) {
    range = NSMakeRange(range.location-1, 1);
  }
  [self replace:range change:change preview:nil spaceAt:NSNotFound];
}

// Reuse the editor's own inline writer, including custom colours. The result
// is parsed and checked against the literal label before changing any storage.
- (NSString *)innerAt:(NSRange)range {
  NSString *html = [HtmlParser parseToHtmlFromRange:range host:_input];
  return [html stringByReplacingOccurrencesOfString:
      @"\\n|</?(?:html|a|blockquote|codeblock|p|h[1-6]|ol|ul|li)(?: [^>]*)?>"
      withString:@"" options:NSRegularExpressionSearch range:NSMakeRange(0,html.length)];
}

- (BOOL)replace:(NSRange)r change:(NSDictionary *)change preview:(NSDictionary *)preview spaceAt:(NSUInteger)space {
  NSTextStorage *s = _view.textStorage;
  if (!_view.editable || _input.blockEmitting || _view.markedTextRange || NSMaxRange(r) > s.length) return NO;
  NSRange whole;
  LinkData *old = [self linkAt:r.location range:&whole];
  if (old && !NSEqualRanges(r,whole)) return NO;
  NSString *visible = [s notesTextInRange:r];
  if ((!old && (!change || [_input.stylesDict[@(Link)] any:r])) ||
      [visible containsString:@"\uFFFC"] || [visible rangeOfCharacterFromSet:NSCharacterSet.newlineCharacterSet].length ||
      [_input.stylesDict[@(Mention)] any:r]) return NO;
  LinkCard *attachment = r.length ? [s attribute:LinkCardKey atIndex:r.location effectiveRange:nil] : nil;
  LinkCard *source = attachment ?: ([old originalHTMLForLabel:visible] ? old.sourceCard : nil);
  NSString *words = source.link.text ?: visible;
  NSString *url = change[@"url"] ?: old.url;
  NSString *label = change[@"words"] ?: (words.length ? words : url);
  BOOL same = [label compare:words options:NSLiteralSearch] == NSOrderedSame;
  if (!label.length || ![LinkData allowsURL:url]) return NO;
  NSString *inner = same && r.length ? source.innerHTML ?: [self innerAt:r] : [NSString stringByEscapingHtml:label];
  BOOL different = ![url isEqual:old.url];
  LinkData *data = [LinkData new];
  data.isManual = YES;
  data.url = url;
  data.text = label;
  data.notes = [old fieldsForAddress:url style:change[@"style"] preview:preview] ?:
      @{@"data-notes-layout":change[@"style"] ?: _style ?: @"title"};
  LinkCard *card = [LinkCard cardWithLink:data innerHTML:inner];
  if (!card && change) return NO;
  BOOL code = [_input.stylesDict[@(CodeBlock)] any:r] || (!r.length && [_input.stylesDict[@(CodeBlock)] detect:r]);
  BOOL box = change && card.attachment && !code;
  NSString *output = box ? @"\uFFFC" : change && !code ? card.display : label;
  BOOL project = !box && change && [output compare:label options:NSLiteralSearch] != NSOrderedSame;
  NSArray *parsed = nil;
  if (!box && !project && (!code || !change) && same && source) {
    parsed = [HtmlParser getTextAndStylesFromHtml:inner cardsFrom:NSNotFound];
    if ([output compare:parsed[0] options:NSLiteralSearch] != NSOrderedSame) return NO;
  }
  BOOL keepRuns = same && !source && !box && !project;
  NSRange selection = _view.selectedRange;
  NSUInteger top = 0;
  CGFloat gap = 0;
  if (preview) [_input findTopLine:&top gap:&gap];
  _changeKind = preview ? @"preview" : @"link";
  _input.blockEmitting = YES;
  [s beginEditing];
  NSMutableDictionary *attrs = [(r.length ? [s attributesAtIndex:r.location effectiveRange:nil] :
      _view.typingAttributes) mutableCopy];
  for (NSString *key in @[LinkCardKey, NSAttachmentAttributeName, @"EnrichedManualLink", @"EnrichedAutomaticLink"])
    [attrs removeObjectForKey:key];
  if (space != NSNotFound)
    [s insertAttributedString:[[NSAttributedString alloc] initWithString:@" " attributes:attrs] atIndex:space];
  if (keepRuns) {
    [s removeAttribute:@"EnrichedManualLink" range:r];
    [s removeAttribute:@"EnrichedAutomaticLink" range:r];
  } else {
    // When folding editable runs their inline marks now live inside the
    // anchor. Marks surrounding an existing attachment stay outside it.
    if (!source && same && (box || project)) {
      for (NSNumber *key in @[@(Bold),@(Italic),@(Underline),@(Strikethrough),@(Custom),@(InlineCode)]) {
        StyleBase *style = _input.stylesDict[key];
        if (style.getKey) [attrs removeObjectForKey:style.getKey];
      }
    }
    [s replaceCharactersInRange:r withAttributedString:[[NSAttributedString alloc] initWithString:output attributes:attrs]];
  }
  NSRange next = NSMakeRange(r.location, output.length);
  for (NSArray *entry in parsed[1]) {
    StylePair *pair = entry[1];
    NSRange part = pair.rangeValue.rangeValue;
    part.location += r.location;
    pair.rangeValue = [NSValue valueWithRange:part];
    [_input.stylesDict[entry[0]] reapplyFromStylePair:pair];
  }
  if (change) {
    data = box ? card.link : project || code ? card.fallbackLink : data;
    if (project) data.projection = output;
    data.occurrence = [NSObject new];
    if (box) [(LinkCardStyle *)_input.stylesDict[@(Card)] applyCard:card range:next];
    else [(LinkStyle *)_input.stylesDict[@(Link)] applyLinkMetaWithData:data range:next];
  }
  [s endEditing];
  [_input.attributesManager addDirtyRange:next];
  if (preview) {
    auto map = [&](NSUInteger i) {
      if (i <= r.location) return i;
      if (i >= NSMaxRange(r)) return NSMaxRange(next) + (i - NSMaxRange(r));
      NSUInteger offset = MIN(i-r.location, next.length);
      if (offset < next.length) offset = [output rangeOfComposedCharacterSequenceAtIndex:offset].location;
      return next.location + offset;
    };
    NSUInteger start = map(selection.location);
    _view.selectedRange = NSMakeRange(start, map(NSMaxRange(selection))-start);
  } else {
    NSUInteger after = NSMaxRange(next) + (space == NSNotFound ? 0 : space-NSMaxRange(r)+1);
    _view.selectedRange = NSMakeRange(after,0);
    _view.typingAttributes = attrs;
  }
  _input.blockEmitting = NO;
  [_input emitCurrentSelection];
  [_input anyTextMayHaveBeenModified];
  _changeKind = nil;
  if (preview) {
    if (!_view.dragging && !_view.decelerating) {
      [_input scrollLine:top toGap:gap];
      [_input holdScroll];
    }
  } else if (change && (different || change[@"style"])) {
    [self lookup:data displayed:output];
  }
  return YES;
}

- (void)lookup:(LinkData *)data displayed:(NSString *)output {
  __weak NotesLinks *weak = self;
  [LinkPreview lookup:data.url completion:^(NSDictionary *fields) {
    NotesLinks *owner = weak;
    if (!fields.count || !owner || !owner->_view.window || owner->_view.markedTextRange) return;
    NSTextStorage *s = owner->_view.textStorage;
    // Finish walking storage before replacing anything. A style change
    // can turn a run into one attachment (or back) during the replacement.
    __block NSRange current = NSMakeRange(NSNotFound, 0);
    for (NSString *key in @[LinkCardKey, @"EnrichedManualLink"]) {
      [s enumerateAttribute:key inRange:NSMakeRange(0,s.length) options:0
          usingBlock:^(id value, NSRange range, BOOL *stop) {
        LinkData *found = [value isKindOfClass:LinkCard.class] ? [(LinkCard *)value link] : value;
        if (found.occurrence != data.occurrence) return;
        *stop = YES;
        if (![found isEqual:data] || [[s.string substringWithRange:range] compare:output options:NSLiteralSearch] != NSOrderedSame)
          return;
        current = range;
      }];
      if (current.location != NSNotFound) {
        [owner replace:current change:@{} preview:fields spaceAt:NSNotFound];
        break;
      }
    }
  }];
}
@end
