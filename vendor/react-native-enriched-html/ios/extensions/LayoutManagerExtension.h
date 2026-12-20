#pragma once
#import <UIKit/UIKit.h>

@interface NSLayoutManager (LayoutManagerExtension)
@property(nonatomic, weak) id input;
/// Vendored: grows the fill of the checkbox on the line starting at `location`
/// in or out, after it was toggled. Does nothing with Reduce Motion on.
- (void)animateTickAtLocation:(NSUInteger)location;
@end
