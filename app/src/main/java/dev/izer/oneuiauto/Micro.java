package dev.izer.oneuiauto;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.ParcelFileDescriptor;

import java.lang.reflect.Constructor;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Le micro de la voiture, ouvert comme le fait l'assistant de Google (« GH.CarMicRecorder ») : un tuyau de son brut, 16 kHz, mono, 16 bits.
 * Noms de la 18.2 : ljp.b().e() = connexion à la voiture, mcw.a().f(connexion) = micro, lzh = enregistreur. Autre version : null, l'appli prend le micro du téléphone.
 */
final class Micro {
    private static Object enregistreur;

    static ParcelFileDescriptor ouvrir(Context c) {
        final ParcelFileDescriptor[] r = new ParcelFileDescriptor[1];
        final CountDownLatch fini = new CountDownLatch(1);
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                fermer();
                ClassLoader cl = Interface.aa;
                Object connexion = XposedHelpers.callMethod(XposedHelpers.callStaticMethod(XposedHelpers.findClass("ljp", cl), "b"), "e");
                Object micro = XposedHelpers.callMethod(XposedHelpers.callStaticMethod(XposedHelpers.findClass("mcw", cl), "a"), "f", connexion);
                HandlerThread fil = new HandlerThread("OneUIAuto micro"); fil.start();
                Constructor<?> k = XposedHelpers.findClass("lzh", cl).getDeclaredConstructors()[0]; k.setAccessible(true);
                enregistreur = k.newInstance(c, micro, fil.getLooper());
                r[0] = (ParcelFileDescriptor) XposedHelpers.callMethod(enregistreur, "a");
            } catch (Throwable t) { XposedBridge.log("OneUIAuto: micro de la voiture : " + t + (t.getCause() != null ? " / " + t.getCause() : "")); }
            fini.countDown();
        });
        try { fini.await(1500, TimeUnit.MILLISECONDS); } catch (InterruptedException ignore) {}
        return r[0];
    }

    static void fermer() {
        Object e = enregistreur; enregistreur = null;
        if (e != null) try { XposedHelpers.callMethod(e, "c"); } catch (Throwable ignore) {}
    }
}
