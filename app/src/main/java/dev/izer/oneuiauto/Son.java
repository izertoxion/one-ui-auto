package dev.izer.oneuiauto;

import android.media.AudioFormat;
import android.media.AudioRecord;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Le volume de la musique dans la voiture. Android Auto capte le son du téléphone avant son réglage de volume, puis l'envoie à la voiture :
 * le volume du téléphone n'y change rien. On baisse donc le son nous-mêmes, juste après la capture. Le guidage et la voix ne sont pas touchés.
 */
final class Son {
    /** Force voulue, de 0 (muet) à 1 (tel quel). La voiture garde son propre bouton de volume par-dessus. */
    static volatile float voulu = 1f;
    /** Les captures de musique, avec la force appliquée à l'instant (elle rejoint la voulue en douceur, sinon ça craque). */
    private static final Map<AudioRecord, float[]> musiques = Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<Boolean> dedans = new ThreadLocal<>();

    static void accrocher(XC_LoadPackage.LoadPackageParam lp) {
        if (!lp.processName.endsWith(":car")) return;
        try {
            Class<?> regle = Class.forName("android.media.audiopolicy.AudioPolicy"), melange = Class.forName("android.media.audiopolicy.AudioMix");
            Method touche = melange.getMethod("isAffectingUsage", int.class);
            XposedBridge.hookMethod(regle.getMethod("createAudioRecordSink", melange), new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam mp) {
                    try {
                        AudioRecord r = (AudioRecord) mp.getResult();
                        boolean musique = (boolean) touche.invoke(mp.args[0], 1 /* USAGE_MEDIA */);
                        if (r != null && musique && r.getAudioFormat() == AudioFormat.ENCODING_PCM_16BIT) musiques.put(r, new float[]{voulu});
                        XposedBridge.log("OneUIAuto: son capté, musique " + musique + (r == null ? "" : ", " + r.getSampleRate() + " Hz, format " + r.getAudioFormat()));
                    } catch (Throwable t) { XposedBridge.log("OneUIAuto: son : " + t); }
                }
            });
            // toutes les lectures « octets » ; l'une appelle l'autre, on n'agit que sur celle de l'extérieur
            for (Method m : AudioRecord.class.getDeclaredMethods()) {
                if (!m.getName().equals("read") || m.getParameterTypes()[0] != byte[].class) continue;
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam mp) {
                        if (dedans.get() == null) { dedans.set(true); mp.setObjectExtra("moi", true); }
                    }
                    @Override protected void afterHookedMethod(MethodHookParam mp) {
                        if (mp.getObjectExtra("moi") == null) return;
                        dedans.remove();
                        float[] force = musiques.get((AudioRecord) mp.thisObject);
                        if (force == null || !(mp.getResult() instanceof Integer)) return;
                        regler((byte[]) mp.args[0], (int) mp.args[1], (int) mp.getResult(), force);
                    }
                });
            }
        } catch (Throwable t) { XposedBridge.log("OneUIAuto: son non accroché : " + t); }
    }

    private static void regler(byte[] o, int debut, int combien, float[] force) {
        float f = force[0], but = voulu;
        if (combien < 2 || (f == 1f && but == 1f)) return;
        int n = combien / 2; float pas = (but - f) / n;
        for (int i = 0, k = debut; i < n; i++, k += 2) {
            f += pas;
            int s = Math.round(((o[k] & 0xFF) | (o[k + 1] << 8)) * f);
            o[k] = (byte) s; o[k + 1] = (byte) (s >> 8);
        }
        force[0] = but;
    }
}
