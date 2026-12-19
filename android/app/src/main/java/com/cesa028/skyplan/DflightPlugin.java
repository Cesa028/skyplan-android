package com.cesa028.skyplan;

import android.content.Intent;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/** Ponte JS ↔ Android per l'accesso D-Flight: credenziali cifrate nel Keystore e finestra con la mappa. */
@CapacitorPlugin(name = "Dflight")
public class DflightPlugin extends Plugin {

    @PluginMethod
    public void savedUser(PluginCall call) {
        String[] cred = DflightStore.load(getContext());
        JSObject r = new JSObject();
        r.put("user", cred == null ? null : cred[0]);
        call.resolve(r);
    }

    @PluginMethod
    public void saveCredentials(PluginCall call) {
        String user = call.getString("user", "").trim();
        String password = call.getString("password", "");
        if (user.isEmpty() || password.isEmpty()) {
            call.reject("Inserisci nome utente e password.");
            return;
        }
        try {
            DflightStore.save(getContext(), user, password);
            DflightActivity.reset(getContext());
            call.resolve();
        } catch (Exception e) {
            call.reject("Non sono riuscito a salvare nell'archivio sicuro del telefono.");
        }
    }

    @PluginMethod
    public void clearCredentials(PluginCall call) {
        DflightStore.clear(getContext());
        DflightActivity.reset(getContext());
        call.resolve();
    }

    @PluginMethod
    public void open(PluginCall call) {
        Intent i = new Intent(getContext(), DflightActivity.class);
        getActivity().startActivity(i);
        call.resolve();
    }
}
