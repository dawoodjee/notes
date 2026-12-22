#pragma once
#import <UIKit/UIKit.h>

@interface NSLayoutManager (LayoutManagerExtension)
@property(nonatomic, weak) id input;
/// Vendored: grows the fill of the checkbox on the line starting at `location`
/// in or out, after it was toggled. Does nothing with Reduce Motion on.
- (void)animateTickAtLocation:(NSUInteger)location;
/// Vendored (patch 0025): the characters of the painted Find match, drawn as
/// dark words on solid yellow; length 0 for none. Setting it redraws both the
/// old and the new range.
@property(nonatomic) NSRange findMatchRange;
@end
