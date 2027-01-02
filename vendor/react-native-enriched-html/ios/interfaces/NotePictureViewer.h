#pragma once
#import <UIKit/UIKit.h>

@interface NotePictureViewer : UIViewController
- (instancetype)initWithPicture:(UIImage *)image description:(NSString *)alt editable:(BOOL)editable
                           text:(NSDictionary *)text finish:(void (^)(NSString *))finish;
@end
