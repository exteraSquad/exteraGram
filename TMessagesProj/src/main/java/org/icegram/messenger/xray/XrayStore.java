package org.icegram.messenger.xray;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class XrayStore {
    private static final String ALIAS = "icegram.xray.v1";
    private final AtomicFile file;
    private final byte[] aad;

    XrayStore(Context context) {
        file = new AtomicFile(new File(context.getNoBackupFilesDir(), "xray-v1.enc"));
        aad = (context.getPackageName() + ":xray-v1").getBytes(StandardCharsets.UTF_8);
    }

    JSONObject read() throws Exception {
        File backup = new File(file.getBaseFile().getPath() + ".bak");
        if (!file.getBaseFile().exists() && !backup.exists()) {
            return new JSONObject().put("subscriptions", new JSONArray()).put("nodes", new JSONArray())
                    .put("lastRefresh", 0).put("status", "empty");
        }
        if (Math.max(file.getBaseFile().length(), backup.length()) > 4 * 1024 * 1024) throw new IllegalStateException("Store too large");
        byte[] data = file.readFully();
        if (data.length < 29) throw new IllegalStateException("Invalid store");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Arrays.copyOfRange(data, 0, 12)));
        cipher.updateAAD(aad);
        return new JSONObject(new String(cipher.doFinal(data, 12, data.length - 12), StandardCharsets.UTF_8));
    }

    void write(JSONObject state) throws Exception {
        byte[] plaintext = state.toString().getBytes(StandardCharsets.UTF_8);
        if (plaintext.length > 3 * 1024 * 1024) throw new IllegalStateException("Store too large");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        cipher.updateAAD(aad);
        byte[] encrypted;
        try {
            encrypted = cipher.doFinal(plaintext);
        } finally {
            Arrays.fill(plaintext, (byte) 0);
        }
        FileOutputStream output = null;
        try {
            output = file.startWrite();
            output.write(cipher.getIV());
            output.write(encrypted);
            file.finishWrite(output);
        } catch (Exception failure) {
            file.failWrite(output);
            throw new IllegalStateException("Encrypted store unavailable");
        }
    }

    private static SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) return (SecretKey) store.getKey(ALIAS, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        return generator.generateKey();
    }
}
