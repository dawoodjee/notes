#pragma once
#import <UIKit/UIKit.h>

/// A note's picture over the whole screen. `finish` gets a changed description, or nil to remove the picture.
@interface NotePictureViewer : UIViewController
- (instancetype)initWithPicture:(UIImage *)image bytes:(NSData *)bytes type:(NSString *)type
                    description:(NSString *)alt editable:(BOOL)editable
                           text:(NSDictionary *)text finish:(void (^)(NSString *))finish;
@end
