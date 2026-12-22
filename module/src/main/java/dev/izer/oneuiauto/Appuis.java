package dev.izer.oneuiauto;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.graphics.Rect;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Processus « :car » d'Android Auto : c'est lui qui décide à quelle fenêtre va chaque appui.
 * Notre fenêtre est au-dessus de tout et laisse voir la carte de Google par un trou : un appui dans ce trou doit
 * aller à la carte, sauf là où quelque chose à nous passe devant (l'encoche ouverte).
 * L'appli nous envoie ces zones (code 11, en pixels) : le trou, ce qui est plein par-dessus, et ce que nos widgets cachent de la carte.
 */
final class Appuis extends Binder implements ServiceConnection {
    /** Ordre de notre fenêtre : au-dessus de toutes celles d'Android Auto ; sert aussi à la reconnaître ici. */
    static final int ORDRE = 100000;
    private static final int ABONNER = 4, NAVIGATION = 5, ZONES = 11, SON = 16, THEME = 17;

    private static volatile float[] trou = null;
    private static volatile float[] pleins = new float[0];
    private static Appuis seul;

    /** Parties de la carte cachées par nos widgets (gauche, haut, droite, bas, en pixels) : Maps et Waze gardent la voiture et leurs boutons dans ce qui se voit. */
    private static volatile Rect cache = new Rect();
    private static final List<WeakReference<Object>> cartes = new ArrayList<>();
    /** Fenêtres des applis ouvertes (zone « activity »), de la plus ancienne à la plus récente : visibles seulement quand notre écran le demande. */
    private static final List<WeakReference<Object>> applis = new ArrayList<>();
    private static volatile boolean appliVoulue = false;
    /** Les autres fenêtres de Google (appels, messages, assistant…) : toujours invisibles. */
    private static final List<WeakReference<Object>> autres = new ArrayList<>();
    private static final int CHARGEMENT = 6;   // zone de l'écran de démarrage d'Android Auto, à laisser
    private static volatile int dessous = 0;   // ce que l'encoche ouverte cache en bas
    private static int zoneCarte = -1;
    private static final int zoneAppli = 0;   // la zone « activity » porte toujours le numéro 0 (CarRegionId.a)
    private static IBinder appli;
    private static String navigation;

    static void accrocher(XC_LoadPackage.LoadPackageParam lp) {
        if (!lp.processName.endsWith(":car")) return;
        try {
            // ces deux noms changent d'une version à l'autre (kfp/jle en …614, kfo/jld en …624) : on les reconnaît à leur constructeur
            Class<?> kfp = trouver(lp.classLoader, "CarRegionId", "UUID", "ComponentName");       // une fenêtre de la voiture
            Class<?> jle = trouver(lp.classLoader, "CarDisplayId", "Context");                    // celui qui gère les fenêtres et les appuis
            if (kfp == null || jle == null) { XposedBridge.log("OneUIAuto: appuis : classes introuvables dans cette version d'Android Auto (" + kfp + ", " + jle + ")"); return; }
            // kfp.aB(x, y) : « ce point est-il dans cette fenêtre ? »
            XposedHelpers.findAndHookMethod(kfp, "aB", int.class, int.class, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam mp) {
                    try {
                        if (!estNous(mp.thisObject)) {
                            // une fenêtre de Google : seules la carte et l'appli qu'on a demandée reçoivent des appuis
                            if (!estDans(mp.thisObject, zoneCarte) && !(appliVoulue && estDans(mp.thisObject, zoneAppli))) mp.setResult(false);
                            return;
                        }
                        float[] t = trou;
                        if (t == null) return;
                        int x = (int) mp.args[0], y = (int) mp.args[1];
                        if (!dans(t, 0, x, y)) return;
                        float[] p = pleins;
                        for (int i = 0; i + 3 < p.length; i += 4) if (dans(p, i, x, y)) return;
                        mp.setResult(false);
                    } catch (Throwable ignore) {}
                }
            });
            // kfp.u() : marges d'une fenêtre, envoyées à l'appli qui dessine dedans (c'est aussi ce que fait Google pour ses propres widgets)
            XposedHelpers.findAndHookMethod(kfp, "u", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam mp) {
                    try {
                        boolean carte = estDans(mp.thisObject, zoneCarte);
                        if (!carte && !estDans(mp.thisObject, zoneAppli)) return;
                        Rect r = (Rect) mp.getResult(), c = carte ? cache : new Rect(0, 0, 0, dessous);
                        mp.setResult(new Rect(Math.max(r.left, c.left), Math.max(r.top, c.top), Math.max(r.right, c.right), Math.max(r.bottom, c.bottom)));
                    } catch (Throwable ignore) {}
                }
            });
            XposedBridge.hookAllConstructors(kfp, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam mp) {
                    try {
                        if (estDans(mp.thisObject, zoneAppli)) {
                            XposedHelpers.setFloatField(mp.thisObject, "x", appliVoulue ? 1f : 0f);
                            synchronized (cartes) { applis.removeIf(x -> x.get() == null); applis.add(new WeakReference<>(mp.thisObject)); }
                            surveiller();
                            return;
                        }
                        if (!estDans(mp.thisObject, zoneCarte)) {
                            // bandeaux d'appel et de message, voile de l'assistant, bulles d'aide… : notre écran s'en charge
                            Object region = XposedHelpers.getObjectField(mp.thisObject, "B");
                            if (region == null || XposedHelpers.getIntField(region, "g") != CHARGEMENT) {
                                if (region != null) XposedHelpers.setFloatField(mp.thisObject, "x", 0f);
                                synchronized (cartes) { autres.removeIf(x -> x.get() == null); autres.add(new WeakReference<>(mp.thisObject)); }
                                new Handler(Looper.getMainLooper()).postDelayed(Appuis::cacherAutres, 30);
                            }
                            return;
                        }
                        synchronized (cartes) { cartes.removeIf(x -> x.get() == null); cartes.add(new WeakReference<>(mp.thisObject)); }
                        ComponentName qui = (ComponentName) XposedHelpers.getObjectField(mp.thisObject, "t");
                        if (qui != null) navigation = qui.getPackageName();
                        surveiller();
                    } catch (Throwable ignore) {}
                }
            });
            // la recherche de fenêtre appelle aB directement une fois compilée : on la remet en lecture pas à pas
            Method deopt = null;
            for (Method m : XposedBridge.class.getDeclaredMethods()) if (m.getName().equals("deoptimizeMethod")) deopt = m;
            if (deopt != null) for (Method m : jle.getDeclaredMethods())
                if (m.getName().equals("n") || m.getName().equals("aV")) try { deopt.invoke(null, m); } catch (Throwable ignore) {}
            if (deopt != null) for (Method m : kfp.getDeclaredMethods())
                if (m.getName().equals("p") || m.getName().equals("aw") || m.getName().equals("ay")) try { deopt.invoke(null, m); } catch (Throwable ignore) {}
            XposedBridge.hookAllConstructors(jle, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam mp) {
                    synchronized (cartes) { cartes.clear(); applis.clear(); }   // nouvelle connexion : plus rien à l'écran
                    navigation = null; vue = false; appliOuverte = 0;
                    dire();
                    for (Object a : mp.args) if (a instanceof Context) { brancher((Context) a); return; }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log("OneUIAuto: appuis non accrochés : " + t);
        }
    }

    /** Cherche parmi les classes « j.. » et « k.. » celle dont un constructeur prend ces types, et qui a un « ce point est-il dedans ? » ou « quelle fenêtre ici ? ». */
    private static Class<?> trouver(ClassLoader cl, String... types) {
        for (char a = 'j'; a <= 'k'; a++) for (char b = 'a'; b <= 'z'; b++) for (char c = 'a'; c <= 'z'; c++) {
            try {
                Class<?> k = Class.forName("" + a + b + c, false, cl);
                if (k.isInterface()) continue;
                boolean point = false;
                for (Method m : k.getDeclaredMethods()) {
                    Class<?>[] p = m.getParameterTypes();
                    if (p.length >= 2 && p.length <= 3 && p[0] == int.class && p[1] == int.class && (m.getName().equals("aB") || m.getName().equals("n"))) { point = true; break; }
                }
                if (!point) continue;
                for (java.lang.reflect.Constructor<?> x : k.getDeclaredConstructors()) {
                    StringBuilder s = new StringBuilder(" ");
                    for (Class<?> p : x.getParameterTypes()) s.append(p.getSimpleName()).append(' ');
                    boolean tous = true;
                    for (String t : types) if (s.indexOf(" " + t + " ") < 0) { tous = false; break; }
                    if (tous) return k;
                }
            } catch (Throwable ignore) {}
        }
        return null;
    }

    /** Notre propre fenêtre, reconnue à son ordre. */
    private static boolean estNous(Object fenetre) {
        Object place = XposedHelpers.getObjectField(fenetre, "f");
        return place != null && XposedHelpers.getIntField(place, "g") == ORDRE;
    }

    private static void cacherAutres() {
        synchronized (cartes) {
            for (WeakReference<Object> x : autres) {
                Object f = x.get();
                if (f == null) continue;
                try { if (XposedHelpers.getObjectField(f, "f") != null) XposedHelpers.setFloatField(f, "x", estNous(f) ? 1f : 0f); } catch (Throwable ignore) {}
            }
        }
    }

    /** Cette fenêtre est-elle dans cette zone d'Android Auto ? (« map » : Google Maps, Waze… ; « activity » : les autres applis) */
    private static boolean estDans(Object fenetre, int zone) {
        Object region = XposedHelpers.getObjectField(fenetre, "B");
        return region != null && XposedHelpers.getIntField(region, "g") == zone;
    }

    /** Prévient les cartes ouvertes que la partie visible a changé ; elles s'y ajustent en douceur, sans être recréées. */
    private static void prevenir() {
        new Handler(Looper.getMainLooper()).post(() -> {
            synchronized (cartes) {
                List<WeakReference<Object>> toutes = new ArrayList<>(cartes); toutes.addAll(applis);
                for (WeakReference<Object> x : toutes) {
                    Object f = x.get();
                    if (f != null) try { XposedHelpers.callMethod(f, "aw", XposedHelpers.callMethod(f, "w")); } catch (Throwable t) { XposedBridge.log("OneUIAuto: marges de la carte : " + t); }
                }
            }
        });
    }

    private static boolean vue, veille, assistant;
    private static int appliOuverte = 0;       // numéro de la fenêtre d'appli la plus récente déjà dessinée, 0 s'il n'y en a pas

    /** Opacité des fenêtres d'applis : 1 quand notre écran en veut une, 0 sinon (Android Auto les laisse ouvertes). */
    private static void montrerApplis() {
        synchronized (cartes) {
            for (WeakReference<Object> x : applis) { Object f = x.get(); if (f != null) try { XposedHelpers.setFloatField(f, "x", appliVoulue ? 1f : 0f); } catch (Throwable ignore) {} }
        }
    }

    /** Regarde si une carte est vraiment affichée (Maps peut rester bloquée, ou planter) et prévient l'appli quand ça change. */
    private static void surveiller() {
        Handler h = new Handler(Looper.getMainLooper());
        h.post(() -> {
            if (veille) return;
            veille = true;
            h.post(new Runnable() {
                String avant = null;
                @Override public void run() {
                    boolean v = false, parle = false; int combien = 0, n = 0;
                    montrerApplis(); cacherAutres();
                    synchronized (cartes) {
                        for (WeakReference<Object> x : autres) {
                            Object f = x.get();
                            if (f == null) continue;
                            try { parle |= String.valueOf(f).contains("Assistant") && (boolean) XposedHelpers.callMethod(f, "aH") && !(boolean) XposedHelpers.callMethod(f, "aJ"); } catch (Throwable ignore) {}
                        }
                        for (WeakReference<Object> x : applis) {
                            Object f = x.get();
                            if (f == null) continue;
                            combien++;
                            try { if ((boolean) XposedHelpers.callMethod(f, "aH") && !(boolean) XposedHelpers.callMethod(f, "aJ")) n = System.identityHashCode(f); } catch (Throwable ignore) {}
                        }
                        for (WeakReference<Object> x : cartes) {
                            Object f = x.get();
                            if (f == null) continue;
                            combien++;
                            // aH : déjà dessinée ; aJ : en train de se fermer ou fermée
                            try { v |= (boolean) XposedHelpers.callMethod(f, "aH") && !(boolean) XposedHelpers.callMethod(f, "aJ"); } catch (Throwable ignore) {}
                        }
                    }
                    if (v != vue || n != appliOuverte || parle != assistant || !String.valueOf(navigation).equals(avant)) { vue = v; appliOuverte = n; assistant = parle; avant = String.valueOf(navigation); dire(); }
                    if (combien > 0 || v) h.postDelayed(this, 400); else veille = false;
                }
            });
        });
    }

    /** Dit à l'appli quelle navigation est ouverte, et si on la voit. */
    private static void dire() {
        IBinder a = appli; String n = navigation;
        if (a == null) return;
        Parcel p = Parcel.obtain();
        try { p.writeInterfaceToken(Cable.DESCRIPTEUR); p.writeString(n); p.writeInt(vue ? 1 : 0); p.writeInt(appliOuverte); p.writeInt(assistant ? 1 : 0); a.transact(NAVIGATION, p, null, IBinder.FLAG_ONEWAY); } catch (Throwable ignore) {} finally { p.recycle(); }
    }

    private static boolean dans(float[] r, int i, int x, int y) { return x >= r[i] && y >= r[i + 1] && x < r[i + 2] && y < r[i + 3]; }

    private static synchronized void brancher(Context c) {
        if (seul != null) return;
        seul = new Appuis();
        try {
            Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
            JourNuit.charger(app);
            zoneCarte = app.getResources().getIdentifier("map", "id", Hook.AA);
            boolean ok = app.bindService(new Intent("com.oneui.auto.ECRAN_VOITURE").setPackage(Cable.APPLI), seul, Context.BIND_AUTO_CREATE);
            if (!ok) XposedBridge.log("OneUIAuto: appuis : appli One UI Auto introuvable");
        } catch (Throwable t) {
            XposedBridge.log("OneUIAuto: appuis : " + t);
        }
    }

    @Override public void onServiceConnected(ComponentName nom, IBinder service) {
        appli = service;
        Parcel p = Parcel.obtain();
        try {
            p.writeInterfaceToken(Cable.DESCRIPTEUR);
            p.writeStrongBinder(this);
            service.transact(ABONNER, p, null, IBinder.FLAG_ONEWAY);
            dire();
        } catch (Throwable t) {
            XposedBridge.log("OneUIAuto: appuis, abonnement : " + t);
        } finally { p.recycle(); }
    }

    @Override public void onServiceDisconnected(ComponentName nom) { trou = null; appli = null; appliVoulue = false; montrerApplis(); }

    @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws android.os.RemoteException {
        if (code == THEME) { data.enforceInterface(Cable.DESCRIPTEUR); JourNuit.choisir(data.readInt()); return true; }
        if (code == SON) { data.enforceInterface(Cable.DESCRIPTEUR); Son.voulu = Math.max(0f, Math.min(1f, data.readFloat())); return true; }
        if (code != ZONES) return super.onTransact(code, data, reply, flags);
        data.enforceInterface(Cable.DESCRIPTEUR);
        float[] t = data.createFloatArray(), p = data.createFloatArray();
        pleins = p != null ? p : new float[0];
        trou = t != null && t.length == 4 ? t : null;
        float[] c = data.createFloatArray();
        boolean a = data.readInt() == 1;
        if (a != appliVoulue) { appliVoulue = a; montrerApplis(); }
        int b = c != null && c.length == 5 ? Math.round(c[4]) : 0, avantB = dessous;
        dessous = b;
        Rect r = c != null && c.length == 5 ? new Rect(Math.round(c[0]), Math.round(c[1]), Math.round(c[2]), Math.round(c[3])) : new Rect();
        if (!r.equals(cache) || b != avantB) { cache = r; prevenir(); }
        return true;
    }
}
