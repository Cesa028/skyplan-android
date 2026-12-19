package com.cesa028.skyplan;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.MutableContextWrapper;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/**
 * Mappa D-Flight dentro Skyplan. Se c'è un accesso salvato, compila il login (stesso script di Windows).
 * La WebView resta in memoria finché l'app è viva: D-Flight tiene il login solo in memoria, quindi chiudere
 * la schermata non lo perde. Pagine consentite: solo https.
 */
public class DflightActivity extends Activity {

    static final String URL = "https://www.d-flight.it/web-app/";
    private static WebView web;

    /** Scarta la WebView (si usa quando cambiano le credenziali): alla prossima apertura riparte da zero. */
    static void reset(Context app) {
        android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        h.post(() -> {
            if (web != null) {
                ViewGroup p = (ViewGroup) web.getParent();
                if (p != null) p.removeView(web);
                web.destroy();
                web = null;
            }
        });
    }

    @SuppressLint("SetJavaScriptEnabled")
    private static WebView obtain(Context app) {
        if (web != null) return web;
        WebView w = new WebView(new MutableContextWrapper(app));
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true);
        w.setBackgroundColor(Color.parseColor("#121214"));
        w.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !"https".equals(request.getUrl().getScheme());
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                String script = autologinScript(app);
                // Le credenziali vanno solo alle pagine https di d-flight.it (controllo sul dominio esatto)
                if (script != null && isDflight(url)) view.evaluateJavascript(script, null);
            }
        });
        w.loadUrl(URL);
        web = w;
        return w;
    }

    static boolean isDflight(String url) {
        if (url == null) return false;
        android.net.Uri u = android.net.Uri.parse(url);
        String host = u.getHost();
        return "https".equals(u.getScheme()) && host != null && (host.equals("d-flight.it") || host.endsWith(".d-flight.it"));
    }

    private static String autologinScript(Context ctx) {
        String[] cred = DflightStore.load(ctx);
        if (cred == null) return null;
        try (InputStream in = ctx.getAssets().open("dflight-autologin.js")) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            String js = new String(out.toByteArray(), StandardCharsets.UTF_8);
            return js.replace("__USER__", JSONObject.quote(cred[0])).replace("__PASS__", JSONObject.quote(cred[1]));
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Context app = getApplicationContext();
        WebView w = obtain(app);
        ((MutableContextWrapper) w.getContext()).setBaseContext(this);
        ViewGroup old = (ViewGroup) w.getParent();
        if (old != null) old.removeView(w);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#121214"));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int pad = (int) (12 * getResources().getDisplayMetrics().density);
        bar.setPadding(pad, 0, pad, 0);
        TextView title = new TextView(this);
        title.setText("D-Flight — mappa zone UAS");
        title.setTextColor(Color.WHITE);
        title.setTextSize(16);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = new TextView(this);
        close.setText("Chiudi");
        close.setTextColor(Color.parseColor("#4DA3FF"));
        close.setTextSize(16);
        close.setPadding(pad, pad, 0, pad);
        close.setOnClickListener(v -> finish());
        bar.addView(close);
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (52 * getResources().getDisplayMetrics().density)));
        root.addView(w, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        // Android 13+ (indietro "predittivo"): onBackPressed non viene più chiamato, serve il callback
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBackOrFinish);
        }

        // A schermo intero il sistema disegna sotto le barre: si lascia lo spazio
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    private void goBackOrFinish() {
        if (web != null && web.canGoBack()) web.goBack();
        else finish();
    }

    @Override
    public void onBackPressed() {
        goBackOrFinish();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            ViewGroup p = (ViewGroup) web.getParent();
            if (p != null) p.removeView(web);
            ((MutableContextWrapper) web.getContext()).setBaseContext(getApplicationContext());
        }
        super.onDestroy();
    }
}
