#import <Cordova/CDV.h>

@interface SecureStorageRTVN : CDVPlugin

- (void)set:(CDVInvokedUrlCommand *)command;
- (void)get:(CDVInvokedUrlCommand *)command;
- (void)remove:(CDVInvokedUrlCommand *)command;
- (void)clear:(CDVInvokedUrlCommand *)command;
- (void)has:(CDVInvokedUrlCommand *)command;
- (void)canRead:(CDVInvokedUrlCommand *)command;

@end
