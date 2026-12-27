package io.github.qkdhdh11stack.m98smartai;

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

/** Private, Android Keystore-backed AES-GCM storage for the personal Gemini key.
 * Neither the encryption key nor the API key is checked into GitHub.
 * Uninstalling the app deletes the key. No automatic backup/restore.
 */
final class SecureKeyStore {
    private static final String ALIAS = "m98_gemini_key_v1";
    private static final String PREFS = "m98_local_settings";
    private static final String ENCRYPTED = "gemini_key_aes_gcm";
    private static final String LEGACY = "gemini_api_key";
    private final Context context;

    SecureKeyStore(Context context) { this.context = context.getApplicationContext(); }

    private SharedPreferences prefs() {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) return ((KeyStore.SecretKeyEntry)
                store.getEntry(ALIAS, null)).getSecretKey();
        KeyGenerator generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return generator.generateKey();
    }

    synchronized void save(String text) throws Exception {
        String value = text == null ? "" : text.trim();
        if (value.isEmpty()) { delete(); return; }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
        byte[] encrypted = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
        String iv = Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP);
        String data = Base64.encodeToString(encrypted, Base64.NO_WRAP);
        if (!prefs().edit().putString(ENCRYPTED, iv + ":" + data).remove(LEGACY).commit()) {
            throw new IllegalStateException("키 저장 실패");
        }
    }

    synchronized String read() throws Exception {
        String value = prefs().getString(ENCRYPTED, "");
        if (value.isEmpty()) {
            // Migrate the v0.5 plaintext setting if this is an in-place update.
            String legacy = prefs().getString(LEGACY, "");
            if (legacy == null || legacy.isEmpty()) return "";
            save(legacy);
            return legacy;
        }
        String[] parts = value.split(":", 2);
        if (parts.length != 2) throw new IllegalStateException("암호화된 키 형식 오류");
        byte[] iv = Base64.decode(parts[0], Base64.NO_WRAP);
        if (iv.length != 12) throw new IllegalStateException("암호화 키의 IV가 올바르지 않음");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(128, iv));
        return new String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)),
                StandardCharsets.UTF_8);
    }

    synchronized void delete() {
        prefs().edit().remove(ENCRYPTED).remove(LEGACY).commit();
    }
}

