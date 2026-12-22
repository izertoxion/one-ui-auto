package dev.izer.oneuiauto;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * One UI Auto, côté Android Auto : un câble invisible.
 * Android Auto (signé Google, seul accepté par la voiture) ne fait plus que transporter l'image et les appuis ;
 * tout ce qui est à l'écran est dessiné par l'appli One UI Auto (com.oneui.auto).
 */
public class Hook implements IXposedHookLoadPackage {
    static final String AA = "com.google.android.projection.gearhead";
    private static boolean fait = false;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        // Android Auto charge parfois d'autres morceaux de code en route : seul le premier chargement est l'appli elle-même
        if (!AA.equals(lp.packageName) || !lp.isFirstApplication || fait) return;
        fait = true;
        Barre.accrocher(lp);       // mise en page « short portrait » (zones simples, barre de Google en bas)
        Appuis.accrocher(lp);      // les appuis sur la carte de Google lui reviennent
        Navigation.accrocher(lp);  // prochaine manœuvre de Maps ou Waze
        JourNuit.accrocher(lp);    // cartes claires ou foncées
        Son.accrocher(lp);         // volume de la musique
        Interface.accrocher(lp);   // fenêtre plein écran à nous, zones de Google sorties de l'écran
    }
}
