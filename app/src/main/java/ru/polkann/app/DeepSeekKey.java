package ru.polkann.app;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class DeepSeekKey {
    private static final String ALIAS = "polka.deepseek.v1";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int MAX_KEY_BYTES = 1024;

    private DeepSeekKey() {}

    static synchronized void save(Context context, String value) {
        byte[] plaintext = value.trim().getBytes(StandardCharsets.UTF_8);
        if (plaintext.length == 0 || plaintext.length > MAX_KEY_BYTES) {
            throw new IllegalArgumentException("Проверь ключ DeepSeek.");
        }
        try {
            KeyStore store = openKeyStore();
            SecretKey secretKey = (SecretKey) store.getKey(ALIAS, null);
            if (secretKey == null) {
                KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
                generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build());
                secretKey = generator.generateKey();
            }
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey);
            byte[] iv = cipher.getIV();
            if (iv.length != IV_BYTES) throw new GeneralSecurityException();
            byte[] ciphertext = cipher.doFinal(plaintext);

            AtomicFile file = file(context);
            FileOutputStream output = file.startWrite();
            try {
                output.write(iv);
                output.write(ciphertext);
                file.finishWrite(output);
            } catch (IOException | RuntimeException error) {
                file.failWrite(output);
                throw error;
            }
        } catch (GeneralSecurityException | IOException | RuntimeException error) {
            throw new IllegalStateException("Не удалось сохранить ключ DeepSeek.");
        } finally {
            java.util.Arrays.fill(plaintext, (byte) 0);
        }
    }

    static synchronized boolean hasStored(Context context) {
        return file(context).getBaseFile().isFile();
    }

    static synchronized String load(Context context) {
        try {
            AtomicFile file = file(context);
            if (file.getBaseFile().length() > IV_BYTES + TAG_BITS / 8 + MAX_KEY_BYTES) return "";
            byte[] stored = file.readFully();
            if (stored.length <= IV_BYTES + TAG_BITS / 8 ||
                stored.length > IV_BYTES + TAG_BITS / 8 + MAX_KEY_BYTES) return "";

            SecretKey secretKey = (SecretKey) openKeyStore().getKey(ALIAS, null);
            if (secretKey == null) return "";
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(TAG_BITS, stored, 0, IV_BYTES));
            byte[] plaintext = cipher.doFinal(stored, IV_BYTES, stored.length - IV_BYTES);
            try {
                return new String(plaintext, StandardCharsets.UTF_8);
            } finally {
                java.util.Arrays.fill(plaintext, (byte) 0);
            }
        } catch (GeneralSecurityException | IOException | RuntimeException error) {
            return "";
        }
    }

    static synchronized void clear(Context context) {
        try {
            openKeyStore().deleteEntry(ALIAS);
            file(context).delete();
        } catch (GeneralSecurityException | IOException | RuntimeException error) {
            throw new IllegalStateException("Не удалось удалить ключ DeepSeek.");
        }
    }

    private static KeyStore openKeyStore() throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        return store;
    }

    private static AtomicFile file(Context context) {
        return new AtomicFile(new File(context.getNoBackupFilesDir(), "deepseek-key"));
    }
}
