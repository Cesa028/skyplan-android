package com.cesa028.skyplan;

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
import org.json.JSONObject;

/**
 * Accesso D-Flight salvato sul telefono: cifrato con una chiave AES-GCM dell'Android Keystore (non estraibile),
 * salvato in un file privato dell'app (senza backup). Mai sincronizzato né inviato a terzi.
 */
final class DflightStore {

    private static final String ALIAS = "skyplan_dflight";
    private static final String PREFS = "skyplan_dflight";
    private static final String BLOB = "blob";

    private DflightStore() {}

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (!ks.containsAlias(ALIAS)) {
            KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            g.init(
                new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            );
            g.generateKey();
        }
        return (SecretKey) ks.getKey(ALIAS, null);
    }

    static void save(Context ctx, String user, String password) throws Exception {
        String json = new JSONObject().put("u", user).put("p", password).toString();
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key());
        byte[] ct = c.doFinal(json.getBytes(StandardCharsets.UTF_8));
        String blob = Base64.encodeToString(c.getIV(), Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP);
        prefs(ctx).edit().putString(BLOB, blob).apply();
    }

    /** {utente, password} oppure null se non c'è nulla (o non è leggibile). */
    static String[] load(Context ctx) {
        try {
            String blob = prefs(ctx).getString(BLOB, null);
            if (blob == null) return null;
            String[] parts = blob.split(":");
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
            JSONObject o = new JSONObject(new String(c.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), StandardCharsets.UTF_8));
            return new String[] { o.getString("u"), o.getString("p") };
        } catch (Exception e) {
            return null;
        }
    }

    static void clear(Context ctx) {
        prefs(ctx).edit().remove(BLOB).apply();
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
