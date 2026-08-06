# cordova-plugin-secure-storage-rtvn

Secure key-value storage for Cordova apps.

This plugin stores small sensitive values by key using native platform protection:

- Android: Android Keystore + AES-GCM encrypted private SharedPreferences.
- iOS: Keychain `kSecClassGenericPassword`.

It is suitable for refresh tokens, session identifiers, device secrets, user preferences that must not be exposed, or other small string values. It is not a database and should not be used for large files.

## Install

From a local folder:

```bash
cordova plugin add ./cordova-plugin-secure-storage-rtvn
```

From GitHub:

```bash
cordova plugin add https://github.com/davatar91/cordova-plugin-secure-storage-rtvn.git
```

From npm, after publishing:

```bash
cordova plugin add cordova-plugin-secure-storage-rtvn
```

## Supported platforms

- `cordova-android >= 10.0.0`
- `cordova-ios >= 6.0.0`

## API

The plugin is available at:

```js
cordova.plugins.SecureStorageRTVN
```

All methods return a Promise and also accept optional success/error callbacks.

### set

```js
await cordova.plugins.SecureStorageRTVN.set('key', 'value');
```

Stores a string value under a string key.

### get

```js
const value = await cordova.plugins.SecureStorageRTVN.get('key');
```

Returns the stored string. If the key does not exist, the Promise is rejected with `NOT_FOUND`.

### has

```js
const exists = await cordova.plugins.SecureStorageRTVN.has('key');
```

Returns `true` if an encrypted value exists for the key. This method does not decrypt the value, so it is fast but does not prove that the value is still readable.

### canRead

```js
const readable = await cordova.plugins.SecureStorageRTVN.canRead('key');
```

Returns `true` only when a value exists and can be read/decrypted successfully. Use this when you need to detect stale or corrupted secure-storage data after device restore, OS update, vendor Keystore issues, or manual data migration.

### remove

```js
await cordova.plugins.SecureStorageRTVN.remove('key');
```

Deletes one stored value. Removing a missing key is treated as success.

### clear

```js
await cordova.plugins.SecureStorageRTVN.clear();
```

Deletes all values stored by this plugin.

## Example

```js
const secureStorage = cordova.plugins.SecureStorageRTVN;

async function saveSession(session) {
  await secureStorage.set('refresh_token', session.refreshToken);
  await secureStorage.set('device_secret', session.deviceSecret);
  await secureStorage.set('customer_code', session.customerCode);
}

async function loadSession() {
  const readable = await secureStorage.canRead('refresh_token');
  if (!readable) {
    await secureStorage.clear();
    throw new Error('Secure storage data is not readable');
  }

  return {
    refreshToken: await secureStorage.get('refresh_token'),
    deviceSecret: await secureStorage.get('device_secret'),
    customerCode: await secureStorage.get('customer_code')
  };
}

async function clearSession() {
  await secureStorage.remove('refresh_token');
  await secureStorage.remove('device_secret');
  await secureStorage.remove('customer_code');
}
```

Callback style:

```js
cordova.plugins.SecureStorageRTVN.get(
  'refresh_token',
  function(value) {
    console.log('Value loaded');
  },
  function(error) {
    console.log('Value not available: ' + error);
  }
);
```

## Recommended session flow

```js
var accessToken = null;
var secureStorage = cordova.plugins.SecureStorageRTVN;

async function login(username, password) {
  const response = await fetch(API_URL + '/api/login', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({ username, password })
  });

  const data = await response.json();
  accessToken = data.accessToken;

  await secureStorage.set('refresh_token', data.refreshToken);
}

async function restoreSession() {
  let refreshToken;
  try {
    refreshToken = await secureStorage.get('refresh_token');
  } catch (error) {
    if (error !== 'NOT_FOUND') {
      await secureStorage.clear();
    }
    throw error;
  }

  const response = await fetch(API_URL + '/api/token/refresh', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({ refreshToken })
  });

  const data = await response.json();
  accessToken = data.accessToken;

  if (data.refreshToken) {
    await secureStorage.set('refresh_token', data.refreshToken);
  }
}

async function apiFetch(path, options) {
  options = options || {};
  options.headers = options.headers || {};
  options.headers.Authorization = 'Bearer ' + accessToken;
  return fetch(API_URL + path, options);
}

async function logout() {
  try {
    await fetch(API_URL + '/api/logout', {
      method: 'POST',
      headers: {
        Authorization: 'Bearer ' + accessToken
      }
    });
  } finally {
    accessToken = null;
    await secureStorage.remove('refresh_token');
  }
}
```

## Security guidance

- Store only small sensitive values.
- Do not store user passwords.
- Keep access tokens in memory and give them short lifetimes.
- Store refresh tokens with this plugin, then rotate and revoke them server-side where possible.
- Never store secrets in `localStorage`, `sessionStorage`, plain SQLite, plain files, or normal `SharedPreferences`.
- Never send secrets in URL query strings such as `?token=...`.
- Send access tokens with `Authorization: Bearer <token>`.
- Do not log secrets, passwords, authorization headers, or full URLs containing sensitive parameters.
- Treat any read/decrypt error other than `NOT_FOUND` as a reason to clear local secure data and require login again.

## Android notes

The plugin stores encrypted values in private `SharedPreferences`.

Android key creation is synchronized internally to avoid race conditions when multiple plugin calls run at the same time during app startup.

`has(key)` checks whether encrypted data exists in `SharedPreferences`. `canRead(key)` attempts to decrypt the value, so it is the safer choice when recovering a session.

To prevent `<edit-config>` conflict errors when installing with other Cordova plugins, this plugin does not enforce `android:fullBackupContent` on the `<application>` tag. If you wish to disable Android Auto Backup in your main app's `config.xml`, make sure your root `<widget>` tag has `xmlns:android="http://schemas.android.com/apk/res/android"` and add inside `<platform name="android">`:

```xml
<platform name="android">
    <edit-config file="AndroidManifest.xml" mode="merge" target="/manifest/application">
        <application android:fullBackupContent="false" />
    </edit-config>
</platform>
```

Or merge this exclusion into your app's existing backup XML file:

```xml
<exclude domain="sharedpref" path="rtvn_secure_storage.xml" />
```

If your app targets Android 12+ and uses `android:dataExtractionRules`, add the same exclusion to your `cloud-backup` and `device-transfer` sections.

## iOS notes

The plugin stores values in Keychain with:

```text
kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
```

This keeps values on the same device and avoids iCloud Keychain synchronization.

## Publish to GitHub

```bash
git init
git add .
git commit -m "Initial secure storage plugin"
git branch -M main
git remote add origin https://github.com/davatar91/cordova-plugin-secure-storage-rtvn.git
git push -u origin main
```

Then install in a Cordova app:

```bash
cordova plugin add https://github.com/davatar91/cordova-plugin-secure-storage-rtvn.git
```

## License

MIT
