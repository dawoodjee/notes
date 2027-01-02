// Run on macOS from the repo root. No UIKit, pods, simulator or app required.
// mkdir -p .pill-build
// lib=vendor/react-native-enriched-html
// clang -std=c99 -I$lib/cpp/GumboParser -c $lib/cpp/parser/GumboNormalizer.c -o .pill-build/gumbo.o
// clang++ -std=c++17 -fobjc-arc -framework Foundation -framework ImageIO -framework CoreGraphics -I$lib/ios -I$lib/cpp/parser -I$lib/cpp/GumboParser tests/iosLinkCard.mm $lib/ios/interfaces/{LinkData,LinkCard,LinkPreview}.mm $lib/ios/extensions/StringExtension.mm $lib/cpp/parser/GumboParser.cpp .pill-build/gumbo.o -o .pill-build/test && .pill-build/test
#import "interfaces/LinkCard.h"
#import "interfaces/LinkPreview.h"
#include "GumboParser.hpp"
#include <cassert>

int main() {
  @autoreleasepool {
    NSData *hosts = [NSData dataWithContentsOfFile:@"tests/fixtures/privateHosts.json"];
    for (NSString *host in [NSJSONSerialization JSONObjectWithData:hosts options:0 error:nil])
      assert((![LinkPreview publicURL:[NSString stringWithFormat:@"https://%@/a.png", host]]));
    hosts = [NSData dataWithContentsOfFile:@"tests/fixtures/publicHosts.json"];
    for (NSString *host in [NSJSONSerialization JSONObjectWithData:hosts options:0 error:nil])
      assert(([LinkPreview publicURL:[NSString stringWithFormat:@"https://%@/a.png", host]]));
    for (NSString *raw in @[@"http://example.org", @"https://example.org:8080", @"https://user:pass@example.org",
                             @"https://example.org@evil.org", @"file:///tmp", @"https://@example.org"])
      assert(![LinkPreview publicURL:raw]);
    NSURL *base = [LinkPreview publicURL:@"https://example.org/pages/one"];
    assert(base);
    NSString *page = @"<title>Fallback</title><meta content='  Snow &amp;   ice ' property='og:title'>"
                      "<meta name='twitter:image' content='../art.png?x=1&amp;y=2'>";
    NSDictionary *fields = [LinkPreview metadata:[page dataUsingEncoding:NSUTF8StringEncoding] base:base];
    assert([fields[@"data-notes-title"] isEqual:@"Snow & ice"]);
    assert([fields[@"data-notes-image"] isEqual:@"https://example.org/art.png?x=1&y=2"]);
    page = @"<title>É 👩🏿‍💻</title><meta property='og:image' content='//localhost/a'>";
    fields = [LinkPreview metadata:[page dataUsingEncoding:NSUTF8StringEncoding] base:base];
    assert([fields[@"data-notes-title"] isEqual:@"É 👩🏿‍💻"]);
    assert(!fields[@"data-notes-image"]);
    NSString *html = @"<a href=\"https://www.example.test/?x=1&amp;y=2\" data-notes-layout=\"pill\" "
                      "data-notes-next=\"&quot;hi&quot;\" data-notes-title=\"Title\">"
                      "عربي <b>👩🏿‍💻 &amp; <i>é</i></b></a>";
    auto normalized = GumboParser::normalizePastedHtml(html.UTF8String);
    assert(normalized.find(html.UTF8String) != std::string::npos);
    LinkCard *card = [LinkCard cardInHTML:html atIndex:0];
    assert([card.html isEqual:html]);
    assert([card.link.url isEqual:@"https://www.example.test/?x=1&y=2"]);
    assert([card.link.notes[@"data-notes-next"] isEqual:@"\"hi\""]);
    assert([card.link.text isEqual:@"عربي 👩🏿‍💻 & é"]);
    assert([[LinkData typedAddress:@"example.org"] isEqual:@"https://example.org"]);
    assert([[LinkData typedAddress:@"http://localhost:8080"] isEqual:@"http://localhost:8080"]);
    assert(![LinkData typedAddress:@"javascript:alert(1)"]);
    assert(![LinkData typedAddress:@"https://sam@example.org"]);
    NSDictionary *next = [card.link fieldsForAddress:@"https://other.org" style:nil preview:nil];
    assert(!next[@"data-notes-title"] && [next[@"data-notes-layout"] isEqual:@"pill"]);
    assert([next[@"data-notes-next"] isEqual:card.link.notes[@"data-notes-next"]]);
    NSString *outer = [NSString stringWithFormat:@"<b>Before %@ after</b>", html];
    assert([[LinkCard cardInHTML:outer atIndex:10].html isEqual:html]);
    LinkData *fallback = [card.fallbackLink copy];
    assert([[fallback originalHTMLForLabel:card.link.text] isEqual:html]);
    assert(![fallback originalHTMLForLabel:@"Edited"]);
    assert([fallback isEqual:card.fallbackLink]);
    assert(![fallback isEqual:[LinkCard cardInHTML:html atIndex:0].fallbackLink]);
    assert([card.caption isEqual:card.link.text]);
    assert([card.site isEqual:@"example.test"]);
    NSString *urlLabel = @"<a href=\"https://a.test\" data-notes-title=\"A\" data-notes-layout=\"pill\">a.test</a>";
    assert([[LinkCard cardInHTML:urlLabel atIndex:0].caption isEqual:@"A"]);
    for (NSString *bad in @[@"<b>unclosed", @"<hr>", @"<img src=\"x\"/>", @"<i onclick=\"x\">hi</i>", @"x\ny", @""]) {
      NSString *source = [urlLabel stringByReplacingOccurrencesOfString:@">a.test<" withString:
          [NSString stringWithFormat:@">%@<", bad]];
      assert(![LinkCard cardInHTML:source atIndex:0]);
    }
    for (NSString *style in @[@"square", @"title", @"url"]) {
      NSString *source = [html stringByReplacingOccurrencesOfString:@"pill" withString:style];
      LinkCard *other = [LinkCard cardInHTML:source atIndex:0];
      assert([other.html isEqual:source]);
      assert([other.link.text isEqual:card.link.text]);
      assert(other.attachment == [style isEqual:@"square"]);
      LinkData *edited = other.fallbackLink;
      edited.projection = other.display;
      assert([[edited originalHTMLForLabel:other.display] isEqual:source]);
      assert([other.display isEqual:[style isEqual:@"url"] ? edited.url : edited.text]);
      LinkCard *rebuilt = [LinkCard cardWithLink:edited innerHTML:other.innerHTML];
      assert([rebuilt.innerHTML isEqual:other.innerHTML]);
      assert(![LinkCard cardWithLink:edited innerHTML:@"wrong"]);
    }
    for (NSString *style in @[@"pill\" onclick=\"evil"]) {
      assert(![LinkCard cardInHTML:[html stringByReplacingOccurrencesOfString:@"pill" withString:style] atIndex:0]);
    }
    assert(![LinkCard cardInHTML:[html stringByReplacingOccurrencesOfString:@"https:" withString:@"javascript:"] atIndex:0]);

    // A hidden empty line, emoji, two identical cards, an image and normal text.
    NSMutableAttributedString *doc = [[NSMutableAttributedString alloc] initWithString:@"\u200b\n🚲\ufffc\ufffc\ufffc!"];
    [doc addAttribute:LinkCardKey value:card range:NSMakeRange(4, 2)];
    NSString *label = card.link.text;
    NSUInteger n = label.length;
    assert(([doc.notesText isEqual:[NSString stringWithFormat:@"\n🚲%@%@\ufffc!", label, label]]));
    assert([[doc notesTextInRange:NSMakeRange(4, 1)] isEqual:label]);
    assert(NSEqualRanges([doc notesRange:NSMakeRange(5, 2)], NSMakeRange(3+n, n+1)));
    assert(NSEqualRanges([doc storageRangeFrom:3+n to:3+n], NSMakeRange(5, 0)));
    assert(NSEqualRanges([doc storageRangeFrom:4 to:5], NSMakeRange(4, 1)));
    assert(NSEqualRanges([doc storageRangeFrom:4 to:4+n], NSMakeRange(4, 2)));
    assert(NSEqualRanges([doc storageRangeFrom:4+n*2 to:999], NSMakeRange(7, 1)));
    for (NSUInteger i = 2; i <= doc.length; i++) {
      NSRange selection = NSMakeRange(i, 0);
      NSUInteger visible = [doc notesRange:selection].location;
      assert(NSEqualRanges([doc storageRangeFrom:visible to:visible], selection));
    }
    NSData *json = [NSData dataWithContentsOfFile:@"tests/fixtures/editorNotes.json"];
    NSArray *notes = [NSJSONSerialization JSONObjectWithData:json options:0 error:nil];
    NSUInteger count = 0;
    for (NSDictionary *note in notes) {
      NSString *source = note[@"html"];
      NSUInteger start = 0;
      while (start < source.length) {
        NSRange anchor = [source rangeOfString:@"<a " options:0 range:NSMakeRange(start, source.length-start)];
        if (!anchor.length) break;
        NSRange end = [source rangeOfString:@"</a>" options:0 range:NSMakeRange(anchor.location, source.length-anchor.location)];
        assert(end.length);
        start = NSMaxRange(end);
        NSString *fragment = [source substringWithRange:NSMakeRange(anchor.location, start-anchor.location)];
        LinkCard *sample = [LinkCard cardInHTML:source atIndex:anchor.location];
        if ([fragment rangeOfString:@"data-notes-layout=\"(pill|title|url|square)\"" options:NSRegularExpressionSearch].length) {
          assert([sample.html isEqual:fragment]);
          count++;
        } else {
          assert(!sample);
        }
      }
    }
    assert(count > 20);
    printf("%lu styled anchors across %lu shared notes checked\n", (unsigned long)count, (unsigned long)notes.count);
    puts("Link HTML, Gumbo paste, captions and UTF-16 offsets passed");
  }
}
