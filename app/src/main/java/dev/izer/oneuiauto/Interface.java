package dev.izer.oneuiauto;

import android.content.Context;
import android.view.View;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

import java.lang.reflect.Method;

/**
 * Le câble dans Android Auto 18.2 (processus « :projection »).
 * - Fenêtre « backdrop » d'Android Auto (plein écran) forcée (nux.a / nux.b), rendue tactile (bit 128 retiré dans rwv.a),
 *   passée au-dessus de toutes les autres et transparente (rwv.g et rwv.b), et remplie par la vue Cable qui affiche l'appli One UI Auto.
 * - Zones de Google (owi.Z) : barre, tableau de bord et écrans d'applis sortent de l'écran.
 *   La carte (Google Maps ou Waze, zone « map ») occupe tout le panneau du milieu, sous notre écran.
 */
final class Interface {
    /** Pixels par unité de dessin : la même règle que Gabarit.unite dans l'appli (les deux doivent rester d'accord). */
    static float unite(int largeur, int hauteur, float densite) {
        float petit = Math.min(largeur, hauteur), dp = petit / densite;
        return petit / (dp <= 720f ? 560f + Math.max(0f, dp - 480f) * (160f / 240f) : Math.min(720f + (dp - 720f) * .5f, 900f));
    }

    static ClassLoader aa;
    private static void ouvrir(android.content.Intent i) { XposedHelpers.callMethod(XposedHelpers.callStaticMethod(XposedHelpers.findClass("nsk", aa), "a"), "i", i); }

    /** L'appli de navigation choisie dans Android Auto (Maps, Waze…), ou null. */
    static String navigationChoisie() {
        try {
            @SuppressWarnings({"unchecked", "rawtypes"}) Object genre = Enum.valueOf((Class) XposedHelpers.findClass("ntf", aa), "NAVIGATION");
            android.content.ComponentName c = (android.content.ComponentName) XposedHelpers.callMethod(XposedHelpers.callStaticMethod(XposedHelpers.findClass("mdk", aa), "d"), "a", genre);
            return c == null ? null : c.getPackageName();
        } catch (Throwable t) { XposedBridge.log("OneUIAuto: navigation choisie : " + t); return null; }
    }

    /** Cherche une destination dans la navigation de la voiture (Maps ou Waze, celle qui est choisie). */
    static void aller(String ou) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            try { ouvrir(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=" + android.net.Uri.encode(ou)))); }
            catch (Throwable t) { XposedBridge.log("OneUIAuto: destination : " + t); }
        });
    }

    /** Lance la version Android Auto d'une appli (son service « voiture »), comme le ferait le menu de Google. */
    static void lancer(String composant) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            try {
                android.content.ComponentName c = android.content.ComponentName.unflattenFromString(composant);
                Object cle = XposedHelpers.findConstructorExact("nth", aa, android.content.ComponentName.class).newInstance(c);
                android.content.Intent i = (android.content.Intent) XposedHelpers.callMethod(cle, "a");
                i.putExtra("ANDROID_AUTO_APP_LAUNCHER_INTENT", true);
                ouvrir(i);
            } catch (Throwable t) { XposedBridge.log("OneUIAuto: lancement de " + composant + " : " + t); }
        });
    }

    static void accrocher(XC_LoadPackage.LoadPackageParam lp) {
        if (!lp.processName.endsWith(":projection")) return;
        aa = lp.classLoader;
        Method deopt = null;
        for (Method mm : XposedBridge.class.getDeclaredMethods())
            if (mm.getName().equals("deoptimizeMethod")) deopt = mm;

        // 1. fenêtre de fond forcée, tactile, avec notre vue dedans
        try {
            Class<?> nux = XposedHelpers.findClass("nux", lp.classLoader);
            for (Method m : nux.getDeclaredMethods()) {
                if ((m.getName().equals("a") && m.getParameterTypes().length == 0) || (m.getName().equals("b") && m.getParameterTypes().length == 2))
                    XposedBridge.hookMethod(m, XC_MethodReplacement.returnConstant(true));
            }
            for (String nom : new String[]{"yhr", "yhs"}) try {   // selon la version
                for (Method m : XposedHelpers.findClass(nom, lp.classLoader).getDeclaredMethods()) if (deopt != null && m.getName().equals("n")) deopt.invoke(null, m);
            } catch (Throwable ignore) {}

            Class<?> rwv = XposedHelpers.findClass("rwv", lp.classLoader);
            XposedHelpers.findAndHookMethod(rwv, "a", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam mp) {
                    try {
                        if (XposedHelpers.getIntField(mp.thisObject, "g") != Integer.MIN_VALUE) return;
                        int l = XposedHelpers.getIntField(mp.thisObject, "l");
                        if ((l & 128) != 0) XposedHelpers.setIntField(mp.thisObject, "l", l & ~128);
                        // au-dessus de tout et transparente : la carte de Google se voit par le trou que l'appli laisse
                        XposedHelpers.setIntField(mp.thisObject, "g", Appuis.ORDRE);
                        XposedHelpers.callMethod(mp.thisObject, "b");
                    } catch (Throwable ignore) {}
                }
            });

            Class<?> nuw = XposedHelpers.findClass("nuw", lp.classLoader);
            XposedHelpers.findAndHookMethod(nuw, "a", Context.class, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam mp) {
                    try {
                        // l'appli One UI Auto dessine tout l'écran. Même fenêtre (passage jour/nuit) : on rend la même vue sans y toucher,
                        // la décrocher laisserait l'écran vide ; nouvelle fenêtre (nouveau contexte) : nouvelle vue.
                        Object vue = XposedHelpers.getAdditionalInstanceField(mp.thisObject, "oneui");
                        if (vue == null || XposedHelpers.getAdditionalInstanceField(mp.thisObject, "oneuiCtx") != mp.args[0]) {
                            vue = Cable.creer((Context) mp.args[0]);
                            XposedHelpers.setAdditionalInstanceField(mp.thisObject, "oneui", vue);
                            XposedHelpers.setAdditionalInstanceField(mp.thisObject, "oneuiCtx", mp.args[0]);
                        }
                        mp.setResult(vue);
                        final Object v = vue;
                        ((View) vue).post(() -> ((Cable) v).direNuit());   // Android Auto repasse ici à chaque passage jour/nuit
                    } catch (Throwable t) {
                        XposedBridge.log("OneUIAuto: écran non posé, fond de Google gardé : " + t);
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log("OneUIAuto: fenêtre de fond non forcée : " + t);
        }

        // 2. zones de l'écran
        try {
            Class<?> owi = XposedHelpers.findClass("owi", lp.classLoader);
            // le code compilé de owi appelle Z directement : on remet ses méthodes en lecture pas à pas pour que le crochet s'applique
            if (deopt != null) for (Method mm : owi.getDeclaredMethods()) { try { deopt.invoke(null, mm); } catch (Throwable ignore) {} }
            for (Method m : owi.getDeclaredMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (!m.getName().equals("Z") || p.length != 4 || p[0] != View.class) continue;
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam mp) {
                        try {
                            View v = (View) mp.args[0];
                            if (v.getId() == View.NO_ID) return;
                            String nom = v.getResources().getResourceEntryName(v.getId());
                            float d = v.getResources().getDisplayMetrics().density;
                            View parent = (View) v.getParent();
                            int H = parent != null ? parent.getHeight() : Math.round(720 * d);
                            int W = parent != null ? parent.getWidth() : Math.round(1280 * d);
                            switch (nom) {
                                case "map": case "map_compat": case "activity": {
                                    // tout le panneau entre la barre du haut et l'encoche ; nos widgets passent par-dessus.
                                    // Android Auto ajoute 10 dp de marge à gauche, en haut et à droite de la zone
                                    float u = unite(W, H, d), m = 10 * d;
                                    v.layout(Math.round(16 * u - m), Math.round(44 * u - m), Math.round(W - 16 * u + m), Math.round(H - 84 * u));
                                    break;
                                }
                                case "rail": case "dashboard": case "cielo_dashboard":
                                    // barre et tableau de bord de Google : hors de l'écran (jamais visibles ni touchables).
                                    // Les écrans d'applis (zone « activity ») ont la même place que la carte : Appuis les cache tant qu'on n'en veut pas.
                                    horsEcran(v, W, H, d);
                                    break;
                                default:
                            }
                        } catch (Throwable ignore) {}
                    }
                });
            }
        } catch (Throwable t) {
            XposedBridge.log("OneUIAuto: zones non posées : " + t);
        }
    }

    static void horsEcran(View v, int W, int H, float d) {
        // loin en dessous : certaines voitures ont une marge noire sous l'image, la barre de Google y resterait visible
        int y = H * 3 + Math.round(40 * d);
        v.layout(0, y, W, y + Math.max(1, v.getHeight()));
    }
}
