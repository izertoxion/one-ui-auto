package dev.izer.oneuiauto;

import android.content.ComponentName;
import android.os.Bundle;

import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Prochaine manœuvre : Maps et Waze l'envoient à Android Auto (pour l'afficher derrière le volant) ; on la transmet à l'appli,
 * qui la rappelle en haut de l'écran quand la carte n'est pas visible.
 * Les objets TurnEvent et NavigationSummary savent s'écrire dans un Bundle avec des noms clairs : pas besoin de connaître leurs champs.
 */
final class Navigation {
    private static final String ETAT = "com.google.android.apps.auto.sdk.nav.state.";
    private static final Bundle dernier = new Bundle();

    static void accrocher(XC_LoadPackage.LoadPackageParam lp) {
        if (!lp.processName.endsWith(":projection")) return;
        try {
            Class<?> virage = Class.forName(ETAT + "TurnEvent", false, lp.classLoader), resume = Class.forName(ETAT + "NavigationSummary", false, lp.classLoader);
            // le gestionnaire central (ncr en 18.2) : reconnu à sa méthode qui reçoit (ComponentName, TurnEvent)
            for (char b = 'a'; b <= 'z'; b++) for (char c = 'a'; c <= 'z'; c++) {
                Class<?> k;
                try { k = Class.forName("n" + b + c, false, lp.classLoader); if (k.isInterface()) continue; } catch (Throwable t) { continue; }
                boolean trouve = false;
                try {
                    for (Method m : k.getDeclaredMethods()) {
                        Class<?>[] p = m.getParameterTypes();
                        if (p.length != 2 || p[0] != ComponentName.class || (p[1] != virage && p[1] != resume)) continue;
                        trouve = true;
                        XposedBridge.hookMethod(m, new XC_MethodHook() {
                            @Override protected void beforeHookedMethod(MethodHookParam mp) { try { lire(mp.args[1]); } catch (Throwable ignore) {} }
                        });
                    }
                } catch (Throwable ignore) {}
                if (trouve) return;
            }
            XposedBridge.log("OneUIAuto: navigation : gestionnaire introuvable dans cette version d'Android Auto");
        } catch (Throwable t) {
            XposedBridge.log("OneUIAuto: navigation : " + t);
        }
    }

    /** Notre écran vient de se rebrancher : on lui redonne le guidage en cours. */
    static void redire() { synchronized (dernier) { if (!dernier.isEmpty()) Cable.guidage(new Bundle(dernier)); } }

    private static void lire(Object o) throws Throwable {
        if (o == null) return;
        Bundle b = new Bundle();
        // deux méthodes prennent un Bundle : lire et écrire ; celle qui écrit remplit un Bundle vide
        for (Method m : o.getClass().getDeclaredMethods()) {
            if (m.getParameterTypes().length != 1 || m.getParameterTypes()[0] != Bundle.class || m.getReturnType() != void.class || !m.getName().equals("e")) continue;
            m.setAccessible(true); m.invoke(o, b);
        }
        synchronized (dernier) {
            for (String c : new String[]{"turn_event_road", "formatted_eta"}) if (b.containsKey(c)) dernier.putString(c, String.valueOf(b.getCharSequence(c, "")));
            for (String c : new String[]{"turn_distance", "turn_distance_e3", "turn_unit", "sec_to_turn", "maneuver_type", "turn_event", "turn_event_side", "nav_status", "sec_to_dest"}) if (b.containsKey(c)) dernier.putInt(c, b.getInt(c));
            if (b.containsKey("turn_event_road")) dernier.putByteArray("turn_image", b.getByteArray("turn_image"));
            Cable.guidage(new Bundle(dernier));
        }
    }
}
