#import "SecureStorageRTVN.h"
#import <Security/Security.h>

@implementation SecureStorageRTVN

- (void)set:(CDVInvokedUrlCommand *)command {
    NSString *key = [self stringArgumentAtIndex:0 command:command];
    NSString *value = [self stringArgumentAtIndex:1 command:command];
    if (key == nil || value == nil) {
        [self sendError:@"INVALID_ARGUMENTS" callbackId:command.callbackId];
        return;
    }

    NSData *data = [value dataUsingEncoding:NSUTF8StringEncoding];
    NSMutableDictionary *query = [self baseQueryForKey:key];

    SecItemDelete((__bridge CFDictionaryRef)query);

    query[(__bridge id)kSecValueData] = data;
    query[(__bridge id)kSecAttrAccessible] = (__bridge id)kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly;

    OSStatus status = SecItemAdd((__bridge CFDictionaryRef)query, NULL);
    if (status == errSecSuccess) {
        [self sendOkWithCallbackId:command.callbackId];
    } else {
        [self sendError:[self messageForStatus:status] callbackId:command.callbackId];
    }
}

- (void)get:(CDVInvokedUrlCommand *)command {
    NSString *key = [self stringArgumentAtIndex:0 command:command];
    if (key == nil) {
        [self sendError:@"INVALID_ARGUMENTS" callbackId:command.callbackId];
        return;
    }

    NSMutableDictionary *query = [self baseQueryForKey:key];
    query[(__bridge id)kSecReturnData] = @YES;
    query[(__bridge id)kSecMatchLimit] = (__bridge id)kSecMatchLimitOne;

    CFTypeRef result = NULL;
    OSStatus status = SecItemCopyMatching((__bridge CFDictionaryRef)query, &result);
    if (status == errSecItemNotFound) {
        [self sendError:@"NOT_FOUND" callbackId:command.callbackId];
        return;
    }
    if (status != errSecSuccess) {
        [self sendError:[self messageForStatus:status] callbackId:command.callbackId];
        return;
    }

    NSData *data = (__bridge_transfer NSData *)result;
    NSString *value = [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding];
    if (value == nil) {
        [self sendError:@"DECODE_FAILED" callbackId:command.callbackId];
        return;
    }

    CDVPluginResult *pluginResult = [CDVPluginResult resultWithStatus:CDVCommandStatus_OK messageAsString:value];
    [self.commandDelegate sendPluginResult:pluginResult callbackId:command.callbackId];
}

- (void)remove:(CDVInvokedUrlCommand *)command {
    NSString *key = [self stringArgumentAtIndex:0 command:command];
    if (key == nil) {
        [self sendError:@"INVALID_ARGUMENTS" callbackId:command.callbackId];
        return;
    }

    SecItemDelete((__bridge CFDictionaryRef)[self baseQueryForKey:key]);
    [self sendOkWithCallbackId:command.callbackId];
}

- (void)clear:(CDVInvokedUrlCommand *)command {
    NSMutableDictionary *query = [self serviceQuery];
    OSStatus status = SecItemDelete((__bridge CFDictionaryRef)query);
    if (status == errSecSuccess || status == errSecItemNotFound) {
        [self sendOkWithCallbackId:command.callbackId];
    } else {
        [self sendError:[self messageForStatus:status] callbackId:command.callbackId];
    }
}

- (void)has:(CDVInvokedUrlCommand *)command {
    NSString *key = [self stringArgumentAtIndex:0 command:command];
    if (key == nil) {
        [self sendError:@"INVALID_ARGUMENTS" callbackId:command.callbackId];
        return;
    }

    NSMutableDictionary *query = [self baseQueryForKey:key];
    query[(__bridge id)kSecMatchLimit] = (__bridge id)kSecMatchLimitOne;

    OSStatus status = SecItemCopyMatching((__bridge CFDictionaryRef)query, NULL);
    BOOL exists = status == errSecSuccess;
    if (status != errSecSuccess && status != errSecItemNotFound) {
        [self sendError:[self messageForStatus:status] callbackId:command.callbackId];
        return;
    }

    CDVPluginResult *pluginResult = [CDVPluginResult resultWithStatus:CDVCommandStatus_OK messageAsBool:exists];
    [self.commandDelegate sendPluginResult:pluginResult callbackId:command.callbackId];
}

- (void)canRead:(CDVInvokedUrlCommand *)command {
    NSString *key = [self stringArgumentAtIndex:0 command:command];
    if (key == nil) {
        [self sendError:@"INVALID_ARGUMENTS" callbackId:command.callbackId];
        return;
    }

    NSMutableDictionary *query = [self baseQueryForKey:key];
    query[(__bridge id)kSecReturnData] = @YES;
    query[(__bridge id)kSecMatchLimit] = (__bridge id)kSecMatchLimitOne;

    CFTypeRef result = NULL;
    OSStatus status = SecItemCopyMatching((__bridge CFDictionaryRef)query, &result);
    BOOL readable = NO;
    if (status == errSecSuccess && result != NULL) {
        NSData *data = (__bridge_transfer NSData *)result;
        NSString *value = [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding];
        readable = value != nil;
    } else if (result != NULL) {
        CFRelease(result);
    }

    CDVPluginResult *pluginResult = [CDVPluginResult resultWithStatus:CDVCommandStatus_OK messageAsBool:readable];
    [self.commandDelegate sendPluginResult:pluginResult callbackId:command.callbackId];
}

- (NSString *)stringArgumentAtIndex:(NSUInteger)index command:(CDVInvokedUrlCommand *)command {
    if (command.arguments.count <= index) {
        return nil;
    }

    id value = command.arguments[index];
    if (![value isKindOfClass:[NSString class]] || [value length] == 0) {
        return nil;
    }
    return value;
}

- (NSMutableDictionary *)baseQueryForKey:(NSString *)key {
    NSMutableDictionary *query = [self serviceQuery];
    query[(__bridge id)kSecAttrAccount] = key;
    return query;
}

- (NSMutableDictionary *)serviceQuery {
    return [@{
        (__bridge id)kSecClass: (__bridge id)kSecClassGenericPassword,
        (__bridge id)kSecAttrService: [self serviceName]
    } mutableCopy];
}

- (NSString *)serviceName {
    NSString *bundleId = [[NSBundle mainBundle] bundleIdentifier];
    if (bundleId.length == 0) {
        bundleId = @"cordova";
    }
    return [bundleId stringByAppendingString:@".rtvn_secure_storage"];
}

- (void)sendOkWithCallbackId:(NSString *)callbackId {
    CDVPluginResult *pluginResult = [CDVPluginResult resultWithStatus:CDVCommandStatus_OK];
    [self.commandDelegate sendPluginResult:pluginResult callbackId:callbackId];
}

- (void)sendError:(NSString *)message callbackId:(NSString *)callbackId {
    CDVPluginResult *pluginResult = [CDVPluginResult resultWithStatus:CDVCommandStatus_ERROR messageAsString:message];
    [self.commandDelegate sendPluginResult:pluginResult callbackId:callbackId];
}

- (NSString *)messageForStatus:(OSStatus)status {
    return [NSString stringWithFormat:@"KEYCHAIN_ERROR_%d", (int)status];
}

@end
