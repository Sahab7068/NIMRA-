package com.nimra.ai.security;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Hardware-backed Android Keystore (AES-256-GCM) storage for user-entered API keys & tokens.
 * Keys never leave this device, are never logged, and allowBackup is disabled in AndroidManifest.
 */
public final class SecureStore {

    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String ALIAS = "nimra_credentials_master_key";
    private static final String PREF_FILE = "nimra_secure_creds";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int TAG_BITS = 128;

    private SecureStore() {
    }

    private static SecretKey getOrCreateKey() throws Exception {
        KeyStore ks = KeyStore.getInstance(KEYSTORE);
        ks.load(null);
        if (ks.containsAlias(ALIAS)) {
            KeyStore.Entry entry = ks.getEntry(ALIAS, null);
            if (entry instanceof KeyStore.SecretKeyEntry) {
                return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
            }
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
        kg.init(new KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return kg.generateKey();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
    }

    public static void putSecret(Context c, String key, String value) {
        SharedPreferences sp = prefs(c);
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) {
            sp.edit().remove(key).remove(key + "_iv").apply();
            return;
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
            byte[] iv = cipher.getIV();
            byte[] ct = cipher.doFinal(trimmed.getBytes(StandardCharsets.UTF_8));
            sp.edit()
                    .putString(key, Base64.encodeToString(ct, Base64.NO_WRAP))
                    .putString(key + "_iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                    .apply();
        } catch (Exception ignored) {
            // Do not fall back to plaintext storage for API credentials.
        }
    }

    public static String getSecret(Context c, String key) {
        SharedPreferences sp = prefs(c);
        String ctB64 = sp.getString(key, null);
        String ivB64 = sp.getString(key + "_iv", null);
        if (ctB64 == null || ivB64 == null) {
            return "";
        }
        try {
            byte[] ct = Base64.decode(ctB64, Base64.NO_WRAP);
            byte[] iv = Base64.decode(ivB64, Base64.NO_WRAP);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    public static boolean hasSecret(Context c, String key) {
        return prefs(c).contains(key) && prefs(c).contains(key + "_iv");
    }

    public static void removeSecret(Context c, String key) {
        prefs(c).edit().remove(key).remove(key + "_iv").apply();
    }

    public static void clearAll(Context c) {
        prefs(c).edit().clear().apply();
    }

    /** Returns masked preview suitable for UI display, never revealing the full key. */
    public static String mask(String secret) {
        if (secret == null || secret.isEmpty()) {
            return "Not set";
        }
        if (secret.length() <= 8) {
            return "••••••••";
        }
        return secret.substring(0, 4) + "••••" + secret.substring(secret.length() - 4);
    }
}
