package dev.izer.oneuiauto;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;

/**
 * Barre en bas, comme la première maquette (Now bar + dock), au lieu de la barre verticale de gauche.
 *
 * Android Auto 18.2 choisit sa mise en page dans owi.z() (noms brouillés propres à cette version) :
 * - owi.ac(Context, boolean) dit si l'écran est « large » (largeur >= 880 dp et format >= 1,67) ;
 * - le réglage caché « SystemUi__widescreen_breakpoint_dp » (1240 dp) fait passer en mode écran large ;
 * - en mode écran large, la barre verticale est imposée.
 * On répond « pas large » partout : Android Auto prend alors sa mise en page « short portrait », barre en bas.
 */
final class Barre {
    // réglages cachés forcés à la source (xgs.ez charge chaque réglage, son nom est dans le champ xgs.b)
    static final HashMap<String, Long> FORCES = new HashMap<>();
    static {
        FORCES.put("SystemUi__widescreen_breakpoint_dp", 100000L);          // jamais « écran large »
        FORCES.put("SystemUi__horizontal_rail_canonical_breakpoint_dp", 0L); // jamais « trop bas pour une barre en bas »
    }

    static void accrocher(XC_LoadPackage.LoadPackageParam lp) {
        // 1. owi.z() est compilé à l'avance : ART y a recopié de petites méthodes (owi.ac, adxx.E…), qu'un crochet ne voit plus.
        //    On le remet en mode « lu pas à pas » pour que nos crochets sur ces petites méthodes s'appliquent.
        try {
            Class<?> mise = XposedHelpers.findClass("owi", lp.classLoader);
            Method deopt = null;
            for (Method mm : XposedBridge.class.getDeclaredMethods())
                if (mm.getName().equals("deoptimizeMethod")) deopt = mm;
            if (deopt != null) {
                for (Method mm : mise.getDeclaredMethods())
                    if (mm.getName().equals("z")) deopt.invoke(null, mm);
            } else {
                XposedBridge.log("OneUIAuto: pas de deoptimizeMethod dans ce Xposed");
            }
            // 2. « l'écran est-il large ? » -> non
            XposedHelpers.findAndHookMethod(mise, "ac", android.content.Context.class, boolean.class, XC_MethodReplacement.returnConstant(false));
        } catch (Throwable t) {
            XposedBridge.log("OneUIAuto: mise en page non forcée : " + t);
        }
        // 3. réglages cachés changés à la source, avec leur copie en mémoire (xhe.g)
        try {
            Class<?> xgs = XposedHelpers.findClass("xgs", lp.classLoader);
            final Field nomF = xgs.getDeclaredField("b");
            nomF.setAccessible(true);
            for (Method mm : xgs.getDeclaredMethods()) {
                if (!mm.getName().equals("ez")) continue;
                XposedBridge.hookMethod(mm, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam m) {
                        try {
                            Long v = FORCES.get(nomF.get(m.thisObject));
                            if (v == null) return;
                            m.setResult(v);
                            try { XposedHelpers.callMethod(m.thisObject, "g", v); } catch (Throwable ignore) {}
                        } catch (Throwable ignore) {}
                    }
                });
            }
        } catch (Throwable t) {
            XposedBridge.log("OneUIAuto: réglages cachés non forcés : " + t);
        }
    }
}
