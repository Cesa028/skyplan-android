package com.cesa028.skyplan;

import android.content.Intent;
import android.os.Bundle;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import com.getcapacitor.BridgeActivity;
import com.getcapacitor.PluginHandle;
import ee.forgr.capacitor.social.login.GoogleProvider;
import ee.forgr.capacitor.social.login.ModifiedMainActivityForSocialLoginPlugin;
import ee.forgr.capacitor.social.login.SocialLoginPlugin;

/**
 * Inoltra al plugin di accesso Google il risultato della richiesta del permesso Drive
 * (scope drive.appdata): senza questo il plugin rifiuta gli scope aggiuntivi.
 */
public class MainActivity extends BridgeActivity implements ModifiedMainActivityForSocialLoginPlugin {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        registerPlugin(DflightPlugin.class);
        registerPlugin(DriveAuthPlugin.class);
        registerPlugin(UpdaterPlugin.class);
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        // Gesto / tasto indietro: prima chiede all'app (chiude la finestra aperta o torna a Pianifica),
        // se l'app non ha niente da chiudere si esce come al solito.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (getBridge() == null || getBridge().getWebView() == null) {
                    exitApp();
                    return;
                }
                getBridge().getWebView().evaluateJavascript(
                    "(function(){try{return !!(window.__skyplanBack && window.__skyplanBack())}catch(e){return false}})()",
                    result -> {
                        if (!"true".equals(result)) exitApp();
                    });
            }
        });
    }

    /** Come il "indietro" normale di Android: l'app va in secondo piano. */
    private void exitApp() {
        moveTaskToBack(true);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == DriveAuthPlugin.REQUEST_CODE) {
            PluginHandle drive = getBridge().getPlugin("DriveAuth");
            if (drive != null && drive.getInstance() instanceof DriveAuthPlugin) {
                ((DriveAuthPlugin) drive.getInstance()).handleResult(resultCode, data);
            }
        }
        if (requestCode >= GoogleProvider.REQUEST_AUTHORIZE_GOOGLE_MIN && requestCode < GoogleProvider.REQUEST_AUTHORIZE_GOOGLE_MAX) {
            PluginHandle handle = getBridge().getPlugin("SocialLogin");
            if (handle != null && handle.getInstance() instanceof SocialLoginPlugin) {
                ((SocialLoginPlugin) handle.getInstance()).handleGoogleLoginIntent(requestCode, data);
            }
        }
    }

    @Override
    public void IHaveModifiedTheMainActivityForTheUseWithSocialLoginPlugin() {}
}
