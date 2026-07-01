package vn.rtvn.cordova.securestorage;

import android.annotation.TargetApi;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.security.KeyPairGeneratorSpec;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.apache.cordova.CallbackContext;
import org.apache.cordova.CordovaPlugin;
import org.apache.cordova.PluginResult;
import org.json.JSONArray;
import org.json.JSONException;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.util.Calendar;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import javax.security.auth.x500.X500Principal;

public class SecureStorageRTVN extends CordovaPlugin {
    private static final String PREFS_NAME = "rtvn_secure_storage";
    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final String AES_ALIAS = "rtvn_secure_storage_aes";
    private static final String RSA_ALIAS = "rtvn_secure_storage_rsa";
    private static final String WRAPPED_AES_KEY = "__wrapped_aes_key";
    private static final String ENTRY_PREFIX = "entry_";
    private static final String VERSION_AES_GCM = "v1";
    private static final int GCM_IV_SIZE_BYTES = 12;
    private static final int GCM_TAG_SIZE_BITS = 128;
    private static final Object KEY_LOCK = new Object();

    @Override
    public boolean execute(final String action, final JSONArray args, final CallbackContext callbackContext) {
        cordova.getThreadPool().execute(new Runnable() {
            @Override
            public void run() {
                try {
                    if ("set".equals(action)) {
                        set(args.getString(0), args.getString(1));
                        callbackContext.success();
                    } else if ("get".equals(action)) {
                        String value = get(args.getString(0));
                        if (value == null) {
                            callbackContext.error("NOT_FOUND");
                        } else {
                            callbackContext.success(value);
                        }
                    } else if ("remove".equals(action)) {
                        remove(args.getString(0));
                        callbackContext.success();
                    } else if ("clear".equals(action)) {
                        clear();
                        callbackContext.success();
                    } else if ("has".equals(action)) {
                        boolean exists = has(args.getString(0));
                        callbackContext.sendPluginResult(new PluginResult(PluginResult.Status.OK, exists));
                    } else if ("canRead".equals(action)) {
                        boolean readable = canRead(args.getString(0));
                        callbackContext.sendPluginResult(new PluginResult(PluginResult.Status.OK, readable));
                    } else {
                        callbackContext.error("INVALID_ACTION");
                    }
                } catch (JSONException e) {
                    callbackContext.error("INVALID_ARGUMENTS");
                } catch (Exception e) {
                    callbackContext.error(e.getClass().getSimpleName() + ": " + safeMessage(e));
                }
            }
        });
        return true;
    }

    private void set(String key, String value) throws Exception {
        SharedPreferences prefs = getPrefs();
        String encryptedValue = encrypt(value);
        prefs.edit().putString(storageKey(key), encryptedValue).apply();
    }

    private String get(String key) throws Exception {
        String encryptedValue = getPrefs().getString(storageKey(key), null);
        if (encryptedValue == null) {
            return null;
        }
        return decrypt(encryptedValue);
    }

    private void remove(String key) {
        getPrefs().edit().remove(storageKey(key)).apply();
    }

    private boolean has(String key) {
        return getPrefs().contains(storageKey(key));
    }

    private boolean canRead(String key) {
        String encryptedValue = getPrefs().getString(storageKey(key), null);
        if (encryptedValue == null) {
            return false;
        }

        try {
            decrypt(encryptedValue);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void clear() {
        SharedPreferences prefs = getPrefs();
        SharedPreferences.Editor editor = prefs.edit();
        Map<String, ?> values = prefs.getAll();
        for (String key : values.keySet()) {
            if (key.startsWith(ENTRY_PREFIX)) {
                editor.remove(key);
            }
        }
        editor.apply();
    }

    private String encrypt(String plainText) throws Exception {
        SecretKey key = getOrCreateSecretKey();
        byte[] iv = new byte[GCM_IV_SIZE_BYTES];
        new SecureRandom().nextBytes(iv);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_SIZE_BITS, iv));
        byte[] cipherText = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));

        return VERSION_AES_GCM + ":" + encode(iv) + ":" + encode(cipherText);
    }

    private String decrypt(String encryptedValue) throws Exception {
        String[] parts = encryptedValue.split(":", 3);
        if (parts.length != 3 || !VERSION_AES_GCM.equals(parts[0])) {
            throw new IllegalArgumentException("Unsupported encrypted value format");
        }

        SecretKey key = getOrCreateSecretKey();
        byte[] iv = decode(parts[1]);
        byte[] cipherText = decode(parts[2]);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_SIZE_BITS, iv));
        byte[] plainText = cipher.doFinal(cipherText);
        return new String(plainText, StandardCharsets.UTF_8);
    }

    private SecretKey getOrCreateSecretKey() throws Exception {
        synchronized (KEY_LOCK) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                return getOrCreateKeystoreAesKey();
            }
            return getOrCreateWrappedAesKey();
        }
    }

    @TargetApi(Build.VERSION_CODES.M)
    private SecretKey getOrCreateKeystoreAesKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance(ANDROID_KEYSTORE);
        keyStore.load(null);

        Key existingKey = keyStore.getKey(AES_ALIAS, null);
        if (existingKey instanceof SecretKey) {
            return (SecretKey) existingKey;
        }

        KeyGenerator keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                AES_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT
        )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setUserAuthenticationRequired(false)
                .build();
        keyGenerator.init(spec);
        return keyGenerator.generateKey();
    }

    private SecretKey getOrCreateWrappedAesKey() throws Exception {
        SharedPreferences prefs = getPrefs();
        String wrappedKey = prefs.getString(WRAPPED_AES_KEY, null);
        if (wrappedKey != null) {
            byte[] rawKey = unwrapAesKey(decode(wrappedKey));
            return new SecretKeySpec(rawKey, "AES");
        }

        byte[] rawKey = new byte[32];
        new SecureRandom().nextBytes(rawKey);
        byte[] encryptedKey = wrapAesKey(rawKey);
        prefs.edit().putString(WRAPPED_AES_KEY, encode(encryptedKey)).apply();
        return new SecretKeySpec(rawKey, "AES");
    }

    private byte[] wrapAesKey(byte[] rawKey) throws Exception {
        Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateRsaCertificate().getPublicKey());
        return cipher.doFinal(rawKey);
    }

    private byte[] unwrapAesKey(byte[] wrappedKey) throws Exception {
        KeyStore keyStore = KeyStore.getInstance(ANDROID_KEYSTORE);
        keyStore.load(null);
        Key privateKey = keyStore.getKey(RSA_ALIAS, null);
        if (privateKey == null) {
            throw new IllegalStateException("RSA key is missing");
        }

        Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        cipher.init(Cipher.DECRYPT_MODE, privateKey);
        return cipher.doFinal(wrappedKey);
    }

    @SuppressWarnings("deprecation")
    private Certificate getOrCreateRsaCertificate() throws Exception {
        KeyStore keyStore = KeyStore.getInstance(ANDROID_KEYSTORE);
        keyStore.load(null);

        Certificate certificate = keyStore.getCertificate(RSA_ALIAS);
        if (certificate != null) {
            return certificate;
        }

        Calendar start = Calendar.getInstance();
        Calendar end = Calendar.getInstance();
        end.add(Calendar.YEAR, 30);

        KeyPairGeneratorSpec spec = new KeyPairGeneratorSpec.Builder(getContext())
                .setAlias(RSA_ALIAS)
                .setSubject(new X500Principal("CN=RTVN Secure Storage"))
                .setSerialNumber(BigInteger.ONE)
                .setStartDate(start.getTime())
                .setEndDate(end.getTime())
                .build();

        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA", ANDROID_KEYSTORE);
        generator.initialize(spec);
        generator.generateKeyPair();

        return keyStore.getCertificate(RSA_ALIAS);
    }

    private SharedPreferences getPrefs() {
        return getContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private Context getContext() {
        return cordova.getActivity().getApplicationContext();
    }

    private String storageKey(String key) {
        return ENTRY_PREFIX + key;
    }

    private static String encode(byte[] value) {
        return Base64.encodeToString(value, Base64.NO_WRAP);
    }

    private static byte[] decode(String value) {
        return Base64.decode(value, Base64.NO_WRAP);
    }

    private static String safeMessage(Exception e) {
        String message = e.getMessage();
        return message == null ? "" : message;
    }
}
