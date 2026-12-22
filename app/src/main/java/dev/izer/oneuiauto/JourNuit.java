package dev.izer.oneuiauto;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Jour ou nuit, pour tout Android Auto : Maps, Waze et les autres applis suivent les couleurs choisies dans One UI Auto.
 * Android Auto demande à un seul endroit « voiture, jour ou nuit ? » (son réglage interne) : on y répond à sa place, sans changer ce réglage.
 */
final class JourNuit {
    /** 0 : suivre la voiture ; 1 : nuit ; 2 : jour (l'ordre de Reglages.Theme dans l'appli). */
    private static volatile int choix = 0;
    private static volatile WeakReference<Object> gestion = new WeakReference<>(null);
    private static Method mettreAJour;
    private static Field fil;
    private static Context contexte;

    static void accrocher(XC_LoadPackage.LoadPackageParam lp) {
        if (!lp.processName.endsWith(":car")) return;
        try {
            // jjj en 18.2 : reconnu à son constructeur (…, …, HandlerThread), à sa méthode qui rend « car / day / night » et à celle qui prend la raison du changement
            for (char b = 'a'; b <= 'z'; b++) for (char c = 'a'; c <= 'z'; c++) {
                Class<?> k;
                try { k = Class.forName("j" + b + c, false, lp.classLoader); if (k.isInterface()) continue; } catch (Throwable t) { continue; }
                Constructor<?> cons = null; Method lire = null, maj = null; Field f = null;
                try {
                    for (Constructor<?> x : k.getDeclaredConstructors()) { Class<?>[] p = x.getParameterTypes(); if (p.length == 3 && p[2] == HandlerThread.class) cons = x; }
                    if (cons == null) continue;
                    for (Method m : k.getDeclaredMethods()) {
                        Class<?>[] p = m.getParameterTypes();
                        if (p.length == 0 && m.getReturnType() == String.class && !m.getName().equals("toString")) lire = m;
                        if (p.length == 1 && p[0] == String.class && m.getReturnType() == void.class) maj = m;
                    }
                    for (Field x : k.getDeclaredFields()) if (x.getType() == Handler.class) f = x;
                } catch (Throwable t) { continue; }
                if (lire == null || maj == null || f == null) continue;
                maj.setAccessible(true); f.setAccessible(true); mettreAJour = maj; fil = f;
                XposedBridge.hookMethod(cons, new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam mp) { gestion = new WeakReference<>(mp.thisObject); }
                });
                XposedBridge.hookMethod(lire, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam mp) { if (choix != 0) mp.setResult(choix == 1 ? "night" : "day"); }
                });
                return;
            }
            XposedBridge.log("OneUIAuto: jour et nuit : introuvable dans cette version d'Android Auto");
        } catch (Throwable t) { XposedBridge.log("OneUIAuto: jour et nuit : " + t); }
    }

    /** Le dernier choix connu, pour que la carte soit déjà de la bonne couleur quand la voiture s'allume. */
    static void charger(Context c) {
        contexte = c;
        try { int n = c.getSharedPreferences("oneuiauto", Context.MODE_PRIVATE).getInt("theme", 0); if (n != choix) { choix = n; appliquer(); } } catch (Throwable ignore) {}
    }

    static void choisir(int n) {
        if (n == choix) return;
        choix = n;
        try { if (contexte != null) contexte.getSharedPreferences("oneuiauto", Context.MODE_PRIVATE).edit().putInt("theme", n).apply(); } catch (Throwable ignore) {}
        appliquer();
    }

    private static void appliquer() {
        Object g = gestion.get();
        if (g == null) return;
        try { ((Handler) fil.get(g)).post(() -> { try { mettreAJour.invoke(g, "ONE_UI_AUTO"); } catch (Throwable t) { XposedBridge.log("OneUIAuto: jour et nuit : " + t); } }); }
        catch (Throwable t) { XposedBridge.log("OneUIAuto: jour et nuit : " + t); }
    }
}
