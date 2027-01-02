#import "InputHtmlParser.h"
#import "EnrichedTextInputView.h"
#import "extensions/StringExtension.h"
#import "htmlParser/HtmlParser.h"
#import "interfaces/AlignmentEntry.h"
#import "interfaces/StyleHeaders.h"
#import "utils/StyleUtils.h"
#import "utils/TextInsertionUtils.h"
#import "utils/TextListsUtils.h"
#import <React/RCTLog.h>

@implementation InputHtmlParser {
  EnrichedTextInputView __weak *_input;
}

- (instancetype)initWithInput:(id)input {
  self = [super init];
  _input = (EnrichedTextInputView *)input;
  return self;
}

- (void)replaceWholeFromHtml:(NSString *_Nonnull)html {
  // Vendored (patch 0009): no events while the document is half-built.
  // Setting the plain text moves the selection, and the selection handler
  // emits onChangeHtml at once -- the whole note with no styles applied yet.
  // The app saved that plain copy of a note it was only displaying, which
  // flattened a note on live (2026-12-10). The same flag the styles reload
  // uses; the finished document is emitted once, below.
  BOOL wasBlocking = _input->blockEmitting;
  _input->blockEmitting = YES;

  // reset the text first and reset typing attributes
  _input->textView.text = @"";
  _input->textView.typingAttributes = _input->defaultTypingAttributes;

  @try {
    NSArray *processingResult =
        [HtmlParser getTextAndStylesFromHtml:html cardsFrom:0];
    NSString *plainText = (NSString *)processingResult[0];
    NSArray *stylesInfo = (NSArray *)processingResult[1];
    NSArray *alignments = (NSArray *)processingResult[2];

    // set new text
    _input->textView.text = plainText;

    // re-apply the styles
    [self applyProcessedStyles:stylesInfo
           offsetFromBeginning:0
               plainTextLength:plainText.length];
    [self applyProcessedAlignments:alignments offset:0];
    _input->blockEmitting = wasBlocking;
    [_input anyTextMayHaveBeenModified];
  } @catch (NSException *exception) {
    RCTLogWarn(@"[EnrichedTextInput]: Failed to parse HTML: (%@), falling back "
               @"to raw input.",
               exception.reason);

    // set new text
    _input->textView.text = html;
    _input->blockEmitting = wasBlocking;
  }
}

// Vendored (patch 0022): a paste over several lines works like the web
// editor (ProseMirror) and most others. The first pasted paragraph joins the
// line at the caret and keeps that line's style; every later line takes only
// the pasted paragraph's own style. Inserted text picks up the caret line's
// paragraph attributes, so without this a paste into a Title made every
// pasted paragraph a Title too. Lists are cleared with the rest, so their
// nesting comes from the paste alone.
- (void)clearParagraphStylesAfterFirstLineOf:(NSString *)plainText
                                          at:(NSInteger)location {
  NSRange firstBreak = [plainText rangeOfString:@"\n"];
  if (firstBreak.location == NSNotFound) {
    return;
  }
  NSString *all = _input->textView.textStorage.string;
  NSInteger start = location + firstBreak.location + 1;
  NSInteger end = location + plainText.length;
  if (start > (NSInteger)all.length) {
    return;
  }
  if (end > (NSInteger)all.length) {
    end = all.length;
  }
  NSRange lines =
      [all paragraphRangeForRange:NSMakeRange(start, MAX(end - start, 0))];
  for (NSNumber *type in _input->stylesDict) {
    StyleBase *style = _input->stylesDict[type];
    if ([style isParagraph] && [style any:lines]) {
      [style remove:lines withDirtyRange:YES];
    }
  }
}

// A pasted first paragraph joins the current line. Pasting into code must
// leave its links editable, even if the clipboard has no codeblock wrapper.
- (NSUInteger)cardsFrom:(NSString *)html at:(NSUInteger)location {
  CodeBlockStyle *code = _input.stylesDict[@(CodeBlock)];
  if (![code detect:NSMakeRange(location, 0)]) return 0;
  NSRange newline = [html rangeOfString:@"\n"];
  return newline.length ? NSMaxRange(newline) : html.length;
}

- (void)replaceFromHtml:(NSString *_Nonnull)html range:(NSRange)range {
  @try {
    NSArray *processingResult =
        [HtmlParser getTextAndStylesFromHtml:html cardsFrom:[self cardsFrom:html at:range.location]];
    NSString *plainText = (NSString *)processingResult[0];
    NSArray *stylesInfo = (NSArray *)processingResult[1];
    NSArray *alignments = (NSArray *)processingResult[2];

    // we can use ready replace util
    [TextInsertionUtils replaceText:plainText
                                 at:range
               additionalAttributes:nil
                               host:_input
                      withSelection:YES];
    [self clearParagraphStylesAfterFirstLineOf:plainText at:range.location];

    [self applyProcessedStyles:stylesInfo
           offsetFromBeginning:range.location
               plainTextLength:plainText.length];
    [self applyProcessedAlignments:alignments offset:range.location];
  } @catch (NSException *exception) {
    RCTLogWarn(@"[EnrichedTextInput]: Failed to parse HTML: (%@), falling back "
               @"to raw input.",
               exception.reason);
    [TextInsertionUtils replaceText:html
                                 at:range
               additionalAttributes:nil
                               host:_input
                      withSelection:YES];
  }
}

- (void)insertFromHtml:(NSString *_Nonnull)html location:(NSInteger)location {
  @try {
    NSArray *processingResult =
        [HtmlParser getTextAndStylesFromHtml:html cardsFrom:[self cardsFrom:html at:location]];
    NSString *plainText = (NSString *)processingResult[0];
    NSArray *stylesInfo = (NSArray *)processingResult[1];
    NSArray *alignments = (NSArray *)processingResult[2];

    // same here, insertion utils got our back
    [TextInsertionUtils insertText:plainText
                                at:location
              additionalAttributes:nil
                              host:_input
                     withSelection:YES];
    [self clearParagraphStylesAfterFirstLineOf:plainText at:location];

    [self applyProcessedStyles:stylesInfo
           offsetFromBeginning:location
               plainTextLength:plainText.length];
    [self applyProcessedAlignments:alignments offset:location];
  } @catch (NSException *exception) {
    RCTLogWarn(@"[EnrichedTextInput]: Failed to parse HTML: (%@), falling back "
               @"to raw input.",
               exception.reason);
    [TextInsertionUtils insertText:html
                                at:location
              additionalAttributes:nil
                              host:_input
                     withSelection:YES];
  }
}

- (void)applyProcessedStyles:(NSArray *)processedStyles
         offsetFromBeginning:(NSInteger)offset
             plainTextLength:(NSUInteger)plainTextLength {
  // Some paragraph styles (codeblock, blockquote, etc.) insert \u200B
  // into empty lines, mutating NSTextStorage length. We need to
  // shift subsequent ranges by this offset.
  NSInteger zeroWidthSpaceOffset = 0;
  NSMutableArray<StylePair *> *fallbackLinks = [NSMutableArray array];

  for (NSArray *arr in processedStyles) {
    // unwrap all info from processed style
    NSNumber *styleType = (NSNumber *)arr[0];
    StylePair *stylePair = (StylePair *)arr[1];
    StyleBase *baseStyle = _input->stylesDict[styleType];
    NSRange parsedRange = [stylePair.rangeValue rangeValue];
    NSUInteger textLengthBeforeStyleApplied =
        _input->textView.textStorage.string.length;
    // range must be taking zeroWidthSpaceOffset and offest into consideration
    // because processed styles ranges are relative to only the new text while
    // we need absolute ranges relative to the whole existing text
    NSRange styleRange =
        NSMakeRange(offset + zeroWidthSpaceOffset + parsedRange.location,
                    parsedRange.length);

    if (styleType.integerValue == Image && styleRange.length == 1) {
      stylePair.rangeValue = [NSValue valueWithRange:styleRange];
      [baseStyle reapplyFromStylePair:stylePair];
      [_input.attributesManager addDirtyRange:styleRange];
      continue;
    }
    if (styleType.integerValue == Card) {
      // A paste over an ordinary link may have inherited its metadata.
      NSTextStorage *storage = _input.textView.textStorage;
      LinkStyle *links = _input.stylesDict[@(Link)];
      [storage removeAttribute:links.getKey range:styleRange];
      [storage removeAttribute:@"EnrichedAutomaticLink" range:styleRange];
      [(LinkCardStyle *)baseStyle applyCard:stylePair.styleValue range:styleRange];
      [_input.attributesManager addDirtyRange:styleRange];
      continue;
    }
    if (styleType.integerValue == Link &&
        ((LinkData *)stylePair.styleValue).sourceCard) {
      // A code block normally removes Link. Restore only imported fallback
      // links after applying the paragraph, without replacing its characters.
      stylePair.rangeValue = [NSValue valueWithRange:styleRange];
      [fallbackLinks addObject:stylePair];
      continue;
    }

    // we save the textLists data to restore it, as removing a conflicting
    // style annihilates it. We need to persist it to correctly build the
    // nested list data
    NSArray *listChainSnapshot =
        [baseStyle isList]
            ? [TextListsUtils
                  snapshotTextListsInRange:styleRange
                               textStorage:_input->textView.textStorage]
            : nil;

    // of course any changes here need to take blocks and conflicts into
    // consideration
    if ([StyleUtils handleStyleBlocksAndConflicts:[[baseStyle class] getType]
                                            range:styleRange
                                          forHost:_input]) {
      BOOL shouldAddTypingAttr =
          styleRange.location + styleRange.length ==
          plainTextLength + offset + zeroWidthSpaceOffset;

      if ([styleType isEqualToNumber:@([LinkStyle getType])]) {
        LinkData *linkData = (LinkData *)stylePair.styleValue;
        [((LinkStyle *)baseStyle) addLink:linkData
                                    range:styleRange
                            withSelection:NO];
      } else if ([styleType isEqualToNumber:@([MentionStyle getType])]) {
        MentionParams *params = (MentionParams *)stylePair.styleValue;
        [((MentionStyle *)baseStyle) addMentionAtRange:styleRange
                                                params:params];
      } else if ([styleType isEqualToNumber:@([DividerStyle getType])]) {
        [((DividerStyle *)baseStyle) insertAt:styleRange.location];
      } else if ([styleType isEqualToNumber:@([ImageStyle getType])]) {
        ImageData *imgData = (ImageData *)stylePair.styleValue;
        [((ImageStyle *)baseStyle) addImageAtRange:styleRange
                                         imageData:imgData
                                     withSelection:NO
                                    withDirtyRange:YES];
      } else if ([styleType isEqualToNumber:@([CheckboxListStyle getType])]) {
        NSDictionary *checkboxStates = (NSDictionary *)stylePair.styleValue;
        CheckboxListStyle *cbLStyle = (CheckboxListStyle *)baseStyle;

        if (listChainSnapshot != nil) {
          [TextListsUtils
              restoreTextListsSnapshot:listChainSnapshot
                           textStorage:_input->textView.textStorage];
        }

        // First apply the checkbox list style to the entire range with
        // unchecked value
        [cbLStyle add:styleRange
                 withValue:[cbLStyle getValue]
               withNesting:YES
                withTyping:shouldAddTypingAttr
            withDirtyRange:YES];

        if (checkboxStates && checkboxStates.count > 0) {
          // Then toggle checked checkboxes
          for (NSNumber *key in checkboxStates) {
            NSUInteger checkboxPosition =
                offset + zeroWidthSpaceOffset + [key unsignedIntegerValue];
            BOOL isChecked = [checkboxStates[key] boolValue];
            if (isChecked) {
              [cbLStyle toggleCheckedAt:checkboxPosition withDirtyRange:YES];
            }
          }
        }
      } else if ([styleType isEqualToNumber:@([CustomStyle getType])]) {
        CustomStyle *customStyle = (CustomStyle *)baseStyle;
        [customStyle setCustomStyleData:stylePair.styleValue
                                  range:styleRange
                             withTyping:shouldAddTypingAttr
                         withDirtyRange:YES];
      } else if ([baseStyle isList]) {
        if (listChainSnapshot != nil) {
          [TextListsUtils
              restoreTextListsSnapshot:listChainSnapshot
                           textStorage:_input->textView.textStorage];
        }

        [(ListStyleBase *)baseStyle add:styleRange
                              withValue:[baseStyle getValue]
                            withNesting:YES
                             withTyping:NO
                         withDirtyRange:NO];
      } else {
        [baseStyle add:styleRange
                withTyping:shouldAddTypingAttr
            withDirtyRange:YES];
      }
    }

    NSInteger delta = (NSInteger)_input->textView.textStorage.string.length -
                      (NSInteger)textLengthBeforeStyleApplied;
    // Image shifts are already handled by _precedingImageCount during tag
    // finalization.
    if (delta != 0 && ![styleType isEqualToNumber:@([ImageStyle getType])] &&
        ![styleType isEqualToNumber:@([DividerStyle getType])]) {
      zeroWidthSpaceOffset += delta;
    }
  }
  LinkStyle *links = _input.stylesDict[@(Link)];
  for (StylePair *pair in fallbackLinks) {
    NSRange range = pair.rangeValue.rangeValue;
    [links applyLinkMetaWithData:pair.styleValue range:range];
    [_input.attributesManager addDirtyRange:range];
  }
}

- (void)applyProcessedAlignments:(NSArray<AlignmentEntry *> *)alignments
                          offset:(NSInteger)offset {
  AlignmentStyle *alignmentStyle =
      _input.stylesDict[@([AlignmentStyle getType])];

  if (alignmentStyle == nil) {
    return;
  }

  for (AlignmentEntry *entry in alignments) {
    // Offset the range (e.g. if inserting into the middle of text)
    NSRange finalRange =
        NSMakeRange(offset + entry.range.location, entry.range.length);

    [alignmentStyle addAlignment:entry.alignment
                           range:finalRange
                      withTyping:NO
                  withDirtyRange:NO];
  }
}

- (NSString *_Nullable)initiallyProcessHtml:(NSString *_Nonnull)html {
  return [HtmlParser initiallyProcessHtml:html
                        useHtmlNormalizer:_input->useHtmlNormalizer];
}

- (NSString *_Nullable)initiallyProcessPastedHtml:(NSString *_Nonnull)html {
  return [HtmlParser initiallyProcessHtml:html
                        useHtmlNormalizer:_input->useHtmlNormalizer
                                   pasted:YES];
}

@end
