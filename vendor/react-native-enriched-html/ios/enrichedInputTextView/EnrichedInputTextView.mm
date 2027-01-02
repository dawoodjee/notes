#import "EnrichedInputTextView.h"
#import "EnrichedTextInputView.h"
#import "extensions/StringExtension.h"
#import "htmlParser/HtmlParser.h"
#import "interfaces/StyleHeaders.h"
#import "interfaces/LinkCard.h"
#import "utils/AlignmentUtils.h"
#import "utils/TextInsertionUtils.h"
#import "utils/TextListsUtils.h"
#import <UniformTypeIdentifiers/UniformTypeIdentifiers.h>

@implementation EnrichedInputTextView {
  CGSize _lastLayoutSize;
}

// Vendored (patch 0023): Shift+Tab never reaches the text as typing, so it
// is a key command. Tab itself arrives as "\t" and is handled with the text.
- (NSArray<UIKeyCommand *> *)keyCommands {
  UIKeyCommand *outdent =
      [UIKeyCommand keyCommandWithInput:@"\t"
                          modifierFlags:UIKeyModifierShift
                                 action:@selector(enrichedOutdentLines:)];
  outdent.wantsPriorityOverSystemBehavior = YES;
  NSArray<UIKeyCommand *> *base = [super keyCommands] ?: @[];
  NSMutableArray *commands = [base mutableCopy];
  [commands addObject:outdent];
  for (NSNumber *mask in @[@(UIKeyModifierCommand), @(UIKeyModifierControl)]) {
    UIKeyCommand *link = [UIKeyCommand keyCommandWithInput:@"k" modifierFlags:mask.unsignedIntegerValue
                                                    action:@selector(editSelectedLink:)];
    link.wantsPriorityOverSystemBehavior = YES;
    [commands addObject:link];
  }
  [commands addObject:[UIKeyCommand keyCommandWithInput:UIKeyInputEscape modifierFlags:0
                                                 action:@selector(dismissLink:)]];
  return commands;
}

- (void)editSelectedLink:(UIKeyCommand *)sender {
  [(EnrichedTextInputView *)_input editSelectedLink];
}

- (void)dismissLink:(UIKeyCommand *)sender {
  [(EnrichedTextInputView *)_input dismissLink];
}

- (void)enrichedOutdentLines:(UIKeyCommand *)sender {
  EnrichedTextInputView *input = (EnrichedTextInputView *)_input;
  [input shiftSelectedListLines:NO];
}

- (void)layoutSubviews {
  [super layoutSubviews];
  // UITextView resets contentSize during its own layout pass (triggered when
  // the frame is set on first mount). Re-schedule a relayout so our explicit
  // contentSize is applied after UITextView finishes its internal layout.
  // layoutSubviews also runs on every scroll (only bounds.origin changes), so
  // relayout only when the size changed to avoid a relayout <-> scroll loop.
  if (CGSizeEqualToSize(self.bounds.size, _lastLayoutSize)) {
    return;
  }
  _lastLayoutSize = self.bounds.size;

  EnrichedTextInputView *input = (EnrichedTextInputView *)_input;
  if (input != nil) {
    [input scheduleRelayoutIfNeeded];
  }
}

// UITextView places the cursor at the leading edge when a paragraph contains
// zero (or invisible) glyphs because the layout engine has nothing to align.
// We fix this by reading the active alignment and repositioning the caret rect
- (CGRect)caretRectForPosition:(UITextPosition *)position {
  CGRect rect = [super caretRectForPosition:position];
  NSUInteger idx = [self offsetFromPosition:self.beginningOfDocument
                                 toPosition:position];
  NSString *text = self.textStorage.string;
  NSRange paraRange = NSMakeRange(0, 0);
  if (idx <= text.length) {
    paraRange = [text paragraphRangeForRange:NSMakeRange(idx, 0)];
  }

  // Non-empty paragraph gets its caret drawn the usual way.
  // Vendored (patch 0028): minus any space drawn under the line, which would
  // make the caret taller there than on every other line.
  if (paraRange.length != 0) {
    return [(EnrichedTextInputView *)_input caretRect:rect
                                  withoutSpaceBelowAt:idx];
  }

  NSParagraphStyle *pStyle =
      self.typingAttributes[NSParagraphStyleAttributeName];

  if (pStyle == nil) {
    return rect;
  }

  NSString *marker =
      [TextListsUtils firstTextListWithPrefix:@"EnrichedAlignment"
                                      inArray:pStyle.textLists]
          .markerFormat;
  NSTextAlignment alignment = [AlignmentUtils markerToAlignment:marker];
  CGFloat containerWidth = self.textContainer.size.width;

  if (alignment == NSTextAlignmentCenter) {
    rect.origin.x = (containerWidth - rect.size.width) / 2.0;
  } else if (alignment == NSTextAlignmentRight) {
    rect.origin.x = containerWidth - rect.size.width;
  } else {
    // when we change selection to the last empty line in the editor,
    // where we literally have no character there, UIKit seems to need to know
    // the line's expected geometry (indent) and it derives typing attributes
    // from the previous character (previous line). Happens even though we
    // explicitly didn't want that in
    // manageTypingAttributesWithOnlySelection:YES, so we can't trust typing
    // attributes' pStyle here, manually setting the caret's position
    rect.origin.x = 0;
  }

  return rect;
}

- (void)copy:(id)sender {
  EnrichedTextInputView *typedInput = (EnrichedTextInputView *)_input;
  if (typedInput == nullptr) {
    return;
  }

  NSString *fixedPlainText = [self.textStorage notesTextInRange:self.selectedRange];

  NSString *parsedHtml =
      [HtmlParser parseToHtmlFromRange:typedInput->textView.selectedRange
                                  host:typedInput];

  NSMutableAttributedString *attrStr = [[typedInput->textView.textStorage
      attributedSubstringFromRange:typedInput->textView.selectedRange]
      mutableCopy];
  // RTF consumers should also get text and a destination, never a
  // serialized application-specific attachment. HTML carries all the marks.
  [attrStr enumerateAttribute:LinkCardKey inRange:NSMakeRange(0, attrStr.length)
      options:NSAttributedStringEnumerationReverse
      usingBlock:^(LinkCard *card, NSRange range, BOOL *stop) {
    if (!card) return;
    NSAttributedString *words = [[NSAttributedString alloc] initWithString:card.link.text
        attributes:@{NSLinkAttributeName:card.link.url}];
    [attrStr replaceCharactersInRange:range withAttributedString:words];
  }];
  NSRange fullAttrStrRange = NSMakeRange(0, attrStr.length);
  [attrStr.mutableString replaceOccurrencesOfString:@"\u200B"
                                         withString:@""
                                            options:0
                                              range:fullAttrStrRange];

  NSData *rtfData =
      [attrStr dataFromRange:NSMakeRange(0, attrStr.length)
          documentAttributes:@{
            NSDocumentTypeDocumentAttribute : NSRTFTextDocumentType
          }
                       error:nullptr];

  UIPasteboard *pasteboard = [UIPasteboard generalPasteboard];
  NSMutableDictionary *item = [@{
    UTTypeUTF8PlainText.identifier : fixedPlainText,
    UTTypeHTML.identifier : parsedHtml
  } mutableCopy];
  if (rtfData) item[UTTypeRTF.identifier] = rtfData;
  [pasteboard setItems:@[ item ]];
}

- (void)paste:(id)sender {
  EnrichedTextInputView *typedInput = (EnrichedTextInputView *)_input;
  if (typedInput == nullptr) {
    return;
  }

  UIPasteboard *pasteboard = [UIPasteboard generalPasteboard];
  NSArray<NSString *> *pasteboardTypes = pasteboard.pasteboardTypes;
  NSRange currentRange = typedInput->textView.selectedRange;

  // Check the pasteboard for supported image formats. If found, save them to
  // temporary storage then emit the 'onPasteImages' event and stop processing
  // further (ignoring any HTML/Text).
  NSMutableArray<NSDictionary *> *foundImages = [NSMutableArray new];

  for (NSDictionary<NSString *, id> *item in pasteboard.items) {
    NSData *imageData = nil;
    BOOL added = NO;
    NSString *ext = nil;
    NSString *mimeType = nil;

    for (int j = 0; j < item.allKeys.count; j++) {
      if (added) {
        break;
      }

      NSString *type = item.allKeys[j];
      if ([type isEqual:UTTypeJPEG.identifier] ||
          [type isEqual:UTTypePNG.identifier] ||
          [type isEqual:UTTypeHEIC.identifier] ||
          [type isEqual:UTTypeTIFF.identifier]) {
        id value = item[type];
        if ([value isKindOfClass:[NSData class]]) {
          // raw bytes available — no re-encoding needed
          imageData = (NSData *)value;
        } else if ([value isKindOfClass:[UIImage class]]) {
          imageData = [self getDataForImageItem:(UIImage *)value type:type];
        }
      } else if ([type isEqual:UTTypeWebP.identifier] ||
                 [type isEqual:UTTypeGIF.identifier]) {
        // webp and gifs: read raw bytes directly — no re-encoding needed
        imageData = [pasteboard dataForPasteboardType:type];
      }
      if (!imageData) {
        continue;
      }

      NSDictionary *info = [self detectImageFormat:type];
      if (!info) {
        continue;
      }
      ext = info[@"ext"];
      mimeType = info[@"mime"];

      UIImage *imageInfo = [UIImage imageWithData:imageData];

      if (imageInfo) {
        NSString *path = [self saveToTempFile:imageData extension:ext];

        if (path) {
          added = YES;
          [foundImages addObject:@{
            @"uri" : path,
            @"type" : mimeType,
            @"width" : @(imageInfo.size.width),
            @"height" : @(imageInfo.size.height)
          }];
        }
      }
    }
  }

  if (foundImages.count > 0) {
    [typedInput emitOnPasteImagesEvent:foundImages];
    return;
  }

  if ([pasteboardTypes containsObject:UTTypeHTML.identifier]) {
    // we try processing the html contents

    NSString *htmlString;
    id htmlValue = [pasteboard valueForPasteboardType:UTTypeHTML.identifier];

    if ([htmlValue isKindOfClass:[NSData class]]) {
      htmlString = [[NSString alloc] initWithData:htmlValue
                                         encoding:NSUTF8StringEncoding];
    } else if ([htmlValue isKindOfClass:[NSString class]]) {
      htmlString = htmlValue;
    }

    // validate the html. Vendored (patch 0022): as a paste, so other apps'
    // fonts, sizes and colours are dropped.
    NSString *initiallyProcessedHtml =
        htmlString == nil
            ? nil
            : [typedInput->parser initiallyProcessPastedHtml:htmlString];

    if (initiallyProcessedHtml != nullptr) {
      // Rich paste bypasses shouldChangeTextInRange.
      NSUInteger oldLength = self.textStorage.length;
      BOOL beforeRule = NO;
      if (!currentRange.length) {
        NSInteger at = currentRange.location;
        if ([DividerStyle onlyDivider:self at:at]) {
          beforeRule = YES;
          initiallyProcessedHtml =
              [initiallyProcessedHtml stringByAppendingString:@"\n"];
        } else if ([DividerStyle onlyDivider:self at:at - 1]) {
          initiallyProcessedHtml = [@"\n" stringByAppendingString:initiallyProcessedHtml];
        }
      }
      // Inserting plain characters moves the caret before styles have
      // landed. Never publish that intermediate U+FFFC or its offsets.
      BOOL wasBlocking = typedInput->blockEmitting;
      typedInput->blockEmitting = YES;
      @try {
        if (currentRange.length) {
          [typedInput->parser replaceFromHtml:initiallyProcessedHtml range:currentRange];
        } else {
          [typedInput->parser insertFromHtml:initiallyProcessedHtml location:currentRange.location];
        }
      } @finally {
        typedInput->blockEmitting = wasBlocking;
      }
      [typedInput anyTextMayHaveBeenModified];
      [self.delegate textViewDidChangeSelection:self];
      if (beforeRule && self.textStorage.length > oldLength) {
        NSUInteger inserted = self.textStorage.length - oldLength;
        self.selectedRange = NSMakeRange(currentRange.location + inserted - 1, 0);
      }
    } else {
      // fall back to plain text, otherwise do nothing
      [self tryHandlingPlainTextItemsIn:pasteboard
                                  range:currentRange
                                  input:typedInput];
    }
  } else {
    [self tryHandlingPlainTextItemsIn:pasteboard
                                range:currentRange
                                input:typedInput];
  }

  [typedInput anyTextMayHaveBeenModified];
}

- (NSDictionary *)detectImageFormat:(NSString *)type {
  if ([type isEqual:UTTypeJPEG.identifier]) {
    return @{@"ext" : @"jpg", @"mime" : @"image/jpeg"};
  } else if ([type isEqual:UTTypePNG.identifier]) {
    return @{@"ext" : @"png", @"mime" : @"image/png"};
  } else if ([type isEqual:UTTypeGIF.identifier]) {
    return @{@"ext" : @"gif", @"mime" : @"image/gif"};
  } else if ([type isEqual:UTTypeHEIC.identifier]) {
    return @{@"ext" : @"heic", @"mime" : @"image/heic"};
  } else if ([type isEqual:UTTypeWebP.identifier]) {
    return @{@"ext" : @"webp", @"mime" : @"image/webp"};
  } else if ([type isEqual:UTTypeTIFF.identifier]) {
    return @{@"ext" : @"tiff", @"mime" : @"image/tiff"};
  } else {
    return nil;
  }
}

- (NSData *)getDataForImageItem:(UIImage *)image type:(NSString *)type {
  if ([type isEqual:UTTypePNG.identifier]) {
    return UIImagePNGRepresentation(image);
  } else if ([type isEqual:UTTypeHEIC.identifier]) {
    return UIImageHEICRepresentation(image);
  } else {
    return UIImageJPEGRepresentation(image, 1.0);
  }
}

- (NSString *)saveToTempFile:(NSData *)data extension:(NSString *)ext {
  if (!data)
    return nil;
  NSString *fileName =
      [NSString stringWithFormat:@"%@.%@", [NSUUID UUID].UUIDString, ext];

  NSString *filePath =
      [NSTemporaryDirectory() stringByAppendingPathComponent:fileName];

  if ([data writeToFile:filePath atomically:YES]) {
    return [NSURL fileURLWithPath:filePath].absoluteString;
  }

  return nil;
}

- (void)tryHandlingPlainTextItemsIn:(UIPasteboard *)pasteboard
                              range:(NSRange)range
                              input:(EnrichedTextInputView *)input {
  NSArray *existingTypes = pasteboard.pasteboardTypes;
  NSArray *handledTypes = @[
    UTTypeUTF8PlainText.identifier, UTTypePlainText.identifier,
    UTTypeURL.identifier
  ];
  NSString *plainText;

  for (NSString *type in handledTypes) {
    if (![existingTypes containsObject:type]) {
      continue;
    }

    id value = [pasteboard valueForPasteboardType:type];

    if ([value isKindOfClass:[NSData class]]) {
      plainText = [[NSString alloc] initWithData:value
                                        encoding:NSUTF8StringEncoding];
    } else if ([value isKindOfClass:[NSString class]]) {
      plainText = (NSString *)value;
    } else if ([value isKindOfClass:[NSURL class]]) {
      plainText = [(NSURL *)value absoluteString];
    }
  }

  if (!plainText) {
    return;
  }

  if ([DividerStyle editInView:self range:range text:plainText]) return;
  range.length > 0 ? [TextInsertionUtils replaceText:plainText
                                                  at:range
                                additionalAttributes:nullptr
                                                host:input
                                       withSelection:YES]
                   : [TextInsertionUtils insertText:plainText
                                                 at:range.location
                               additionalAttributes:nullptr
                                               host:input
                                      withSelection:YES];
}

- (void)cut:(id)sender {
  EnrichedTextInputView *typedInput = (EnrichedTextInputView *)_input;
  if (typedInput == nullptr) {
    return;
  }

  [self copy:sender];
  [TextInsertionUtils replaceText:@""
                               at:typedInput->textView.selectedRange
             additionalAttributes:nullptr
                             host:typedInput
                    withSelection:YES];

  [typedInput anyTextMayHaveBeenModified];
}

- (BOOL)canPerformAction:(SEL)action withSender:(id)sender {
  if (action == @selector(paste:)) {
    UIPasteboard *pasteboard = [UIPasteboard generalPasteboard];
    // Enable Paste if clipboard has Text OR Images
    if (pasteboard.hasStrings || pasteboard.hasImages) {
      return YES;
    }
  }
  return [super canPerformAction:action withSender:sender];
}

@end
