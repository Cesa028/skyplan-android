package com.cesa028.skyplan;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Aggiornamento dell'app, come in Cassaforte: scarica l'APK dell'ultima release di GitHub, ne controlla
 * dimensione e impronta SHA-256 e apre l'installazione di Android. L'indirizzo lo ricostruisce questo codice
 * dal numero di versione; i reindirizzamenti sono seguiti solo verso server https di GitHub.
 * Android stesso rifiuta un APK firmato con una chiave diversa da quella dell'app installata.
 */
@CapacitorPlugin(name = "Updater")
public class UpdaterPlugin extends Plugin {
    private static final String REPO = "Cesa028/skyplan-android";
    private static final Set<String> HOSTS = new HashSet<>(Arrays.asList("api.github.com", "github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com"));
    private static final long MAX_SIZE = 150L * 1024 * 1024;
    private static final Pattern VERSION = Pattern.compile("^\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}$");
    private static final Pattern SHA = Pattern.compile("^[0-9a-f]{64}$");

    private static int[] parse(String v) {
        if (v == null || !VERSION.matcher(v).matches()) return null;
        String[] p = v.split("\\.");
        return new int[] { Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]) };
    }

    private static boolean newer(int[] a, int[] b) {
        for (int i = 0; i < 3; i++) if (a[i] != b[i]) return a[i] > b[i];
        return false;
    }

    static boolean hostOk(String url) {
        try {
            URI u = new URI(url);
            return "https".equals(u.getScheme()) && u.getHost() != null && HOSTS.contains(u.getHost().toLowerCase()) && (u.getPort() == -1 || u.getPort() == 443);
        } catch (Exception e) {
            return false;
        }
    }

    @PluginMethod
    public void install(PluginCall call) {
        String version = call.getString("version");
        String sha = call.getString("sha256");
        // getLong di Capacitor accetta solo Long: una dimensione sotto i 2 GB arriva come Integer. optLong li accetta tutti.
        long size = call.getData().optLong("size", -1);
        int[] nv = parse(version);
        String installed;
        try {
            installed = getContext().getPackageManager().getPackageInfo(getContext().getPackageName(), 0).versionName;
        } catch (Exception e) {
            installed = null;
        }
        int[] cv = parse(installed);
        if (nv == null || cv == null || sha == null || !SHA.matcher(sha).matches() || size <= 0 || size > MAX_SIZE) {
            call.reject("Dati dell'aggiornamento non validi.");
            return;
        }
        if (!newer(nv, cv)) {
            call.reject("Hai già questa versione.");
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !getContext().getPackageManager().canRequestPackageInstalls()) {
            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getContext().getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
            call.reject("Consenti a Skyplan di installare app (si è aperta la schermata), poi torna qui e tocca di nuovo \"Aggiorna\".");
            return;
        }
        String name = "Skyplan-" + version + ".apk";
        String url = "https://github.com/" + REPO + "/releases/download/v" + version + "/" + name;
        new Thread(() -> {
            try {
                File dir = new File(getContext().getCacheDir(), "updates");
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) f.delete();
                File apk = download(url, new File(dir, name), size, sha);
                Uri uri = FileProvider.getUriForFile(getContext(), getContext().getPackageName() + ".fileprovider", apk);
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(uri, "application/vnd.android.package-archive");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(i);
                call.resolve();
            } catch (UpdateError e) {
                call.reject(e.getMessage());
            } catch (Exception e) {
                call.reject("Aggiornamento non riuscito. Riprova.");
            }
        }).start();
    }

    private static class UpdateError extends Exception {
        UpdateError(String m) { super(m); }
    }

    private static HttpURLConnection open(String url) throws UpdateError {
        String cur = url;
        for (int n = 0; n < 7; n++) {
            if (!hostOk(cur)) throw new UpdateError("Indirizzo di download non attendibile.");
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(cur).openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(20000);
                c.setReadTimeout(30000);
                c.setRequestProperty("User-Agent", "Skyplan-Android-updater");
                int code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = c.getHeaderField("Location");
                    c.disconnect();
                    if (loc == null) throw new UpdateError("Indirizzo di download non attendibile.");
                    cur = new URI(cur).resolve(loc).toString();
                    continue;
                }
                if (code != 200) {
                    c.disconnect();
                    throw new UpdateError("GitHub ha risposto con un errore (" + code + "). Riprova più tardi.");
                }
                return c;
            } catch (UpdateError e) {
                throw e;
            } catch (Exception e) {
                if (c != null) c.disconnect();
                throw new UpdateError("Non riesco a contattare GitHub. Controlla la connessione a Internet.");
            }
        }
        throw new UpdateError("Troppi reindirizzamenti.");
    }

    private static File download(String url, File dest, long size, String sha) throws UpdateError {
        File dir = dest.getParentFile();
        if (dir != null) dir.mkdirs();
        File part = new File(dest.getPath() + ".part");
        HttpURLConnection c = open(url);
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            long got = 0;
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[256 * 1024];
                int n;
                while ((n = in.read(buf)) >= 0) {
                    got += n;
                    if (got > size) throw new UpdateError("Il file scaricato è più grande del previsto: non lo installo.");
                    out.write(buf, 0, n);
                    md.update(buf, 0, n);
                }
            }
            StringBuilder hex = new StringBuilder();
            for (byte b : md.digest()) hex.append(String.format("%02x", b));
            if (got != size || !MessageDigest.isEqual(hex.toString().getBytes(), sha.getBytes()))
                throw new UpdateError("Il file scaricato è incompleto o alterato: non lo installo.");
            dest.delete();
            if (!part.renameTo(dest)) throw new UpdateError("Non riesco a salvare l'aggiornamento.");
            return dest;
        } catch (UpdateError e) {
            throw e;
        } catch (IOException e) {
            throw new UpdateError("Download interrotto. Riprova.");
        } catch (Exception e) {
            throw new UpdateError("Aggiornamento non riuscito. Riprova.");
        } finally {
            part.delete();
            c.disconnect();
        }
    }
}
