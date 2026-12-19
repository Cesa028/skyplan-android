package com.cesa028.skyplan;

import android.app.PendingIntent;
import android.content.Intent;
import android.content.IntentSender;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.ClearTokenRequest;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.Scope;
import java.util.Collections;

/**
 * Permesso per la cartella nascosta dell'app su Google Drive (drive.appdata), chiesto direttamente all'API di
 * autorizzazione di Google: restituisce un token di accesso vero, e se serve mostra la schermata dei permessi.
 */
@CapacitorPlugin(name = "DriveAuth")
public class DriveAuthPlugin extends Plugin {

    static final int REQUEST_CODE = 583893500;
    private static final String SCOPE = "https://www.googleapis.com/auth/drive.appdata";
    private PluginCall pending;

    /** interactive=true: se serve, mostra la schermata dei permessi. false: solo in silenzio (sincronizzazione in background). */
    @PluginMethod
    public void authorize(PluginCall call) {
        doAuthorize(call, Boolean.TRUE.equals(call.getBoolean("interactive", false)), false);
    }

    private void doAuthorize(PluginCall call, boolean interactive, boolean retried) {
        AuthorizationRequest request = AuthorizationRequest.builder()
            .setRequestedScopes(Collections.singletonList(new Scope(SCOPE)))
            .build();
        Identity.getAuthorizationClient(getActivity())
            .authorize(request)
            .addOnSuccessListener(result -> {
                if (result.hasResolution()) {
                    if (!interactive) {
                        call.reject("CONSENT_REQUIRED");
                        return;
                    }
                    PendingIntent pi = result.getPendingIntent();
                    try {
                        pending = call;
                        getActivity().startIntentSenderForResult(pi.getIntentSender(), REQUEST_CODE, null, 0, 0, 0, null);
                    } catch (IntentSender.SendIntentException e) {
                        pending = null;
                        call.reject("Non riesco ad aprire la schermata dei permessi di Google.");
                    }
                } else {
                    resolveWith(call, result, interactive, retried);
                }
            })
            .addOnFailureListener(e -> call.reject("Autorizzazione Google non riuscita: " + e.getMessage()));
    }

    /** Chiamato da MainActivity con il risultato della schermata dei permessi. */
    void handleResult(int resultCode, Intent data) {
        PluginCall call = pending;
        pending = null;
        if (call == null) return;
        if (resultCode != android.app.Activity.RESULT_OK || data == null) {
            call.reject("Permesso non concesso: per sincronizzare devi spuntare la casella di Google Drive e premere Continua.");
            return;
        }
        try {
            AuthorizationResult result = Identity.getAuthorizationClient(getActivity()).getAuthorizationResultFromIntent(data);
            resolveWith(call, result, true, false);
        } catch (Exception e) {
            call.reject("Autorizzazione Google non riuscita: " + e.getMessage());
        }
    }

    private void resolveWith(PluginCall call, AuthorizationResult result, boolean interactive, boolean retried) {
        String token = result.getAccessToken();
        if (token == null || token.isEmpty()) {
            call.reject("Google non ha concesso il permesso per Drive.");
            return;
        }
        boolean granted = false;
        for (String s : result.getGrantedScopes()) if (SCOPE.equals(s)) granted = true;
        if (!granted) {
            call.reject("Manca il permesso per Google Drive: nella schermata di Google spunta la casella di Drive e premi Continua.");
            return;
        }
        // Google a volte restituisce un token vecchio tenuto in cache sul telefono, già scaduto o revocato:
        // lo si controlla e, se non vale, lo si scarta e se ne chiede uno nuovo.
        new Thread(() -> {
            String verdict = checkToken(token);
            if (verdict == null) {
                JSObject r = new JSObject();
                r.put("accessToken", token);
                call.resolve(r);
                return;
            }
            if (retried) {
                call.reject("Google rifiuta anche il token appena rinnovato (" + verdict + ").");
                return;
            }
            Identity.getAuthorizationClient(getActivity())
                .clearToken(ClearTokenRequest.builder().setToken(token).build())
                .addOnCompleteListener(t -> doAuthorize(call, interactive, true));
        }).start();
    }

    /** null se il token è valido, altrimenti il motivo dato da Google. */
    private static String checkToken(String token) {
        try {
            java.net.URL url = new java.net.URL("https://oauth2.googleapis.com/tokeninfo?access_token=" + java.net.URLEncoder.encode(token, "UTF-8"));
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) url.openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            int code = c.getResponseCode();
            if (code == 200) return null;
            java.io.InputStream es = c.getErrorStream();
            String body = "";
            if (es != null) {
                java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[1024];
                for (int n; (n = es.read(b)) > 0; ) o.write(b, 0, n);
                body = o.toString("UTF-8");
            }
            return "tokeninfo " + code + " " + body.replace("\n", " ");
        } catch (Exception e) {
            return null; // senza rete per il controllo si tenta comunque
        }
    }
}
