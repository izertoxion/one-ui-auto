package com.oneui.auto.voiture;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import android.util.Log;

import java.util.List;

/**
 * Musique en cours : l'appli a l'accès aux notifications (écouteur EcouteurNotifs),
 * donc le droit de voir les sessions média du téléphone.
 * Tout se passe sur le fil principal ; « auChangement » prévient l'écran.
 */
public final class Medias {
    // notre propre écouteur de notifications (à autoriser une fois dans les réglages du téléphone)
    static final ComponentName ECOUTEUR = new ComponentName("com.oneui.auto", "com.oneui.auto.voiture.EcouteurNotifs");

    final Handler fil = new Handler(Looper.getMainLooper());
    final Runnable auChangement;
    MediaSessionManager gestion;
    MediaController actuel;

    // état lu
    public String titre, artiste, paquet, album;
    // « À suivre » : le morceau après celui qui joue, dans la file de l'appli
    public String suivantTitre, suivantArtiste;
    public Bitmap suivantImage;
    /** Les morceaux à venir, dans la file de l'appli. */
    public final java.util.ArrayList<android.media.session.MediaSession.QueueItem> file = new java.util.ArrayList<>();
    /** Boutons que l'appli propose elle-même (Media3 et la plupart des lecteurs les annoncent ainsi). */
    PlaybackState.CustomAction aleatoire, repeter;
    public Bitmap pochette;
    public boolean joue;
    public long duree, position, majPosition;
    public float vitesse = 1f;
    // couleurs tirées de la pochette (comme MEDIA de la maquette : haut, bas, accent, clair, très clair)
    public int haut = 0xFF494335, bas = 0xFF26221A, accent = 0xFFDB4D30, clair = 0xFFF9B7A9, tresClair = 0xFFFFDDD6;
    private Bitmap pochetteAnalysee;
    /** Reconnaît une image sans la comparer entièrement ; 0 s'il n'y en a pas. */
    public int empreinte;
    private static int empreindre(Bitmap b) {
        if (b == null) return 0;
        try {
            Bitmap p = Bitmap.createScaledBitmap(b.getConfig() == Bitmap.Config.HARDWARE ? b.copy(Bitmap.Config.ARGB_8888, false) : b, 8, 8, true);
            int[] x = new int[64]; p.getPixels(x, 0, 8, 0, 0, 8, 8);
            int h = java.util.Arrays.hashCode(x); return h == 0 ? 1 : h;
        } catch (Throwable t) { return System.identityHashCode(b); }
    }
    /** Sens du prochain changement de titre, pour que l'animation aille du bon côté. */
    private int sens = 1; private long quandSens;
    private void noterSens(int s) { sens = s; quandSens = SystemClock.elapsedRealtime(); }
    int prendreSens() { int s = SystemClock.elapsedRealtime() - quandSens < 6000 ? sens : 1; sens = 1; return s; }

    public boolean glissable() {
        try { return duree > 0 && (actuel.getPlaybackState().getActions() & PlaybackState.ACTION_SEEK_TO) != 0; } catch (Throwable t) { return false; }
    }
    /** Avance ou recule dans le titre. */
    public void aller(long ms) {
        position = ms; majPosition = SystemClock.elapsedRealtime();        // tout de suite à l'écran, sans attendre la réponse du lecteur
        try { actuel.getTransportControls().seekTo(ms); } catch (Throwable ignore) {}
    }

    final MediaController.Callback suivi = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata m) { lire(); }
        @Override public void onPlaybackStateChanged(PlaybackState s) { lire(); }
        @Override public void onSessionDestroyed() { choisir(); }
    };
    final MediaSessionManager.OnActiveSessionsChangedListener sessions = l -> choisir();

    private final Context ctx;
    public Medias(Context c, Runnable auChangement) {
        this.auChangement = auChangement;
        ctx = c;
        try {
            gestion = c.getSystemService(MediaSessionManager.class);
            gestion.addOnActiveSessionsChangedListener(sessions, ECOUTEUR, fil);
            choisir();
        } catch (Throwable t) {
            Log.w("OneUIAuto", "musique illisible : " + t);
        }
    }

    public void arreter() {
        try { if (gestion != null) gestion.removeOnActiveSessionsChangedListener(sessions); } catch (Throwable ignore) {}
        try { if (actuel != null) actuel.unregisterCallback(suivi); } catch (Throwable ignore) {}
        actuel = null;
        try { if (lien != null) lien.disconnect(); } catch (Throwable ignore) {}
        lien = null;
        lacher();
    }

    private String prefere;                 // lecteur choisi en touchant son icône
    private android.media.browse.MediaBrowser lien;

    /** Passe à ce lecteur : sa session si elle existe, sinon on le réveille (sans lancer la musique). */
    public void passerA(String paquetVoulu) {
        if (paquetVoulu.equals(paquet)) return;
        prefere = paquetVoulu;
        if (joue) return;                   // quelque chose joue : on ne coupe pas, l'écran reste sur ce qu'on entend
        choisir();
        if (paquetVoulu.equals(paquet)) return;
        try {
            java.util.List<android.content.pm.ResolveInfo> l = ctx.getPackageManager().queryIntentServices(new android.content.Intent("android.media.browse.MediaBrowserService").setPackage(paquetVoulu), 0);
            if (l.isEmpty()) return;
            if (lien != null) lien.disconnect();
            final android.media.browse.MediaBrowser[] b = new android.media.browse.MediaBrowser[1];
            b[0] = new android.media.browse.MediaBrowser(ctx, new ComponentName(paquetVoulu, l.get(0).serviceInfo.name), new android.media.browse.MediaBrowser.ConnectionCallback() {
                @Override public void onConnected() {
                    if (!paquetVoulu.equals(prefere) || joue) return;
                    suivre(new MediaController(ctx, b[0].getSessionToken()));
                }
            }, null);
            lien = b[0];
            lien.connect();
        } catch (Throwable t) { Log.w("OneUIAuto", "passer à " + paquetVoulu + " : " + t); }
    }

    private android.media.browse.MediaBrowser soutien;
    private final Runnable lacher = this::lacher;
    private void lacher() {
        fil.removeCallbacks(lacher);
        try { if (soutien != null) soutien.disconnect(); } catch (Throwable ignore) {}
        soutien = null;
    }
    /**
     * Android refuse le son à un lecteur resté longtemps en arrière-plan : il reçoit « lecture » et retombe aussitôt en pause.
     * On se relie donc à lui le temps qu'il démarre (il passe alors au premier plan avec nous), puis on donne l'ordre.
     */
    private void avecSoutien(Runnable ordre) {
        final boolean[] fait = {false};
        final Runnable unefois = () -> { if (!fait[0] && actuel != null) { fait[0] = true; try { ordre.run(); } catch (Throwable ignore) {} } };
        if (joue || paquet == null) { unefois.run(); return; }
        if (soutien != null && soutien.isConnected() && soutien.getServiceComponent().getPackageName().equals(paquet)) {   // déjà reliés : plusieurs appuis de suite
            fil.removeCallbacks(lacher); fil.postDelayed(lacher, 12000);
            unefois.run(); return;
        }
        try {
            java.util.List<android.content.pm.ResolveInfo> l = ctx.getPackageManager().queryIntentServices(new android.content.Intent("android.media.browse.MediaBrowserService").setPackage(paquet), 0);
            if (l.isEmpty()) { unefois.run(); return; }
            lacher();
            soutien = new android.media.browse.MediaBrowser(ctx, new ComponentName(paquet, l.get(0).serviceInfo.name), new android.media.browse.MediaBrowser.ConnectionCallback() {
                @Override public void onConnected() { unefois.run(); }
                @Override public void onConnectionFailed() { unefois.run(); }
            }, null);
            soutien.connect();
            fil.postDelayed(unefois, 1500);      // lecteur qui ne répond pas : l'ordre part quand même
            fil.postDelayed(lacher, 12000);
        } catch (Throwable t) { unefois.run(); }
    }

    /** Lance un élément choisi dans la liste d'un lecteur, et passe à ce lecteur. */
    public void lancer(String paquetVoulu, MediaController m, String id) {
        prefere = paquetVoulu;
        try { if (joue && actuel != null && !paquetVoulu.equals(paquet)) actuel.getTransportControls().pause(); } catch (Throwable ignore) {}
        if (actuel == null || !m.getSessionToken().equals(actuel.getSessionToken())) suivre(m);
        m.getTransportControls().playFromMediaId(id, new android.os.Bundle());
    }
    /** Le lecteur s'est arrêté ou a planté (ni lecture, ni pause, ni chargement). */
    public boolean arrete() {
        try { int s = actuel.getPlaybackState().getState(); return s == PlaybackState.STATE_STOPPED || s == PlaybackState.STATE_ERROR || s == PlaybackState.STATE_NONE; } catch (Throwable t) { return true; }
    }
    public String voulu() { return prefere != null ? prefere : paquet; }

    private void suivre(MediaController m) {
        if (actuel != null) actuel.unregisterCallback(suivi);
        actuel = m;
        if (actuel != null) actuel.registerCallback(suivi, fil);
        lire();
    }

    /** La session qui joue, sinon le lecteur choisi, sinon la première. */
    void choisir() {
        try {
            List<MediaController> l = new java.util.ArrayList<>(gestion.getActiveSessions(ECOUTEUR));
            // pendant un appel, le téléphone ouvre une fausse session sans titre (pour les boutons du casque) : pas de la musique
            l.removeIf(m -> "com.android.server.telecom".equals(m.getPackageName()) || (m.getMetadata() == null && l.size() > 1));
            MediaController choix = null;
            for (MediaController m : l) {
                PlaybackState s = m.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) { choix = m; break; }
            }
            if (choix == null && prefere != null) {
                for (MediaController m : l) if (prefere.equals(m.getPackageName())) { choix = m; break; }
                if (choix == null && actuel != null && prefere.equals(actuel.getPackageName())) choix = actuel;   // réveillé par nous, pas encore annoncé
            }
            if (choix == null && !l.isEmpty()) choix = l.get(0);
            if (actuel != null && choix != null && actuel.getSessionToken().equals(choix.getSessionToken())) { lire(); return; }
            suivre(choix);
        } catch (Throwable t) {
            Log.w("OneUIAuto", "sessions média : " + t);
        }
    }

    void lire() {
        try {
            if (actuel == null) {
                titre = artiste = paquet = null; pochette = null; joue = false;
            } else {
                paquet = actuel.getPackageName();
                MediaMetadata m = actuel.getMetadata();
                if (m == null) { titre = artiste = album = null; pochette = null; empreinte = 0; duree = 0; file.clear(); }
                if (m != null) {
                    titre = m.getString(MediaMetadata.METADATA_KEY_TITLE);
                    artiste = m.getString(MediaMetadata.METADATA_KEY_ARTIST);
                    if (artiste == null) artiste = m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
                    duree = m.getLong(MediaMetadata.METADATA_KEY_DURATION);
                    Bitmap b = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                    if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
                    if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
                    // chaque message du lecteur apporte une nouvelle copie de la même image : on garde la première
                    int e = empreindre(b);
                    if (b == null || e != empreinte || pochette == null) pochette = b;
                    empreinte = e;
                }
                PlaybackState s = actuel.getPlaybackState();
                if (s != null) {
                    // entre deux titres le lecteur « charge » : s'il jouait, il joue toujours (sinon le bouton clignote)
                    int e = s.getState();
                    joue = e == PlaybackState.STATE_PLAYING || (joue && (e == PlaybackState.STATE_BUFFERING || e == PlaybackState.STATE_CONNECTING || e == PlaybackState.STATE_SKIPPING_TO_NEXT || e == PlaybackState.STATE_SKIPPING_TO_PREVIOUS || e == PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM));
                    position = s.getPosition();
                    majPosition = s.getLastPositionUpdateTime();
                    vitesse = s.getPlaybackSpeed();
                }
                if (m != null) album = m.getString(MediaMetadata.METADATA_KEY_ALBUM);
                aleatoire = repeter = null;
                if (s != null) for (PlaybackState.CustomAction a : s.getCustomActions()) {
                    String n = (a.getName() + " " + a.getAction()).toLowerCase(java.util.Locale.ROOT);
                    if (aleatoire == null && n.matches("(?s).*(shuffle|al[ée]atoire|m[ée]lang).*")) aleatoire = a;
                    else if (repeter == null && n.matches("(?s).*(repeat|r[ée]p[ée]t|loop|boucle).*")) repeter = a;
                }
                suivantTitre = suivantArtiste = null; suivantImage = null; file.clear();
                try {
                    java.util.List<android.media.session.MediaSession.QueueItem> liste = actuel.getQueue();
                    long actif = s == null ? -1 : s.getActiveQueueItemId();
                    if (liste != null) {
                        for (int i = 0; i < liste.size() - 1; i++) {
                            if (liste.get(i).getQueueId() == actif) {
                                android.media.MediaDescription dsc = liste.get(i + 1).getDescription();
                                suivantTitre = dsc.getTitle() == null ? null : dsc.getTitle().toString();
                                suivantArtiste = dsc.getSubtitle() == null ? null : dsc.getSubtitle().toString();
                                suivantImage = dsc.getIconBitmap();
                                file.addAll(liste.subList(i + 1, Math.min(liste.size(), i + 13)));
                                break;
                            }
                        }
                    }
                } catch (Throwable ignore) {}
            }
            if (pochette != null && pochette != pochetteAnalysee) { couleurs(pochette); pochetteAnalysee = pochette; }
        } catch (Throwable t) {
            Log.w("OneUIAuto", "lecture média : " + t);
        }
        try { auChangement.run(); } catch (Throwable ignore) {}
    }

    public boolean present() { return actuel != null && titre != null; }

    public long positionMaintenant() {
        if (!joue || majPosition <= 0) return position;
        long p = position + (long) ((SystemClock.elapsedRealtime() - majPosition) * vitesse);
        return duree > 0 ? Math.min(p, duree) : p;
    }

    public void precedent() { noterSens(-1); try { avecSoutien(actuel.getTransportControls()::skipToPrevious); } catch (Throwable ignore) {} }
    public void suivant() { noterSens(1); try { avecSoutien(actuel.getTransportControls()::skipToNext); } catch (Throwable ignore) {} }
    /** « Mets du Werenoi » : le lecteur cherche lui-même. Vrai s'il sait faire. */
    public boolean chercher(String quoi) {
        try {
            PlaybackState s = actuel.getPlaybackState();
            if (s == null || (s.getActions() & PlaybackState.ACTION_PLAY_FROM_SEARCH) == 0) return false;
            MediaController.TransportControls t = actuel.getTransportControls();
            avecSoutien(() -> t.playFromSearch(quoi, new android.os.Bundle()));
            return true;
        } catch (Throwable t) { return false; }
    }
    public void jouer(long id) { noterSens(1); try { MediaController.TransportControls t = actuel.getTransportControls(); avecSoutien(() -> t.skipToQueueItem(id)); } catch (Throwable ignore) {} }
    public void basculerAleatoire() { try { actuel.getTransportControls().sendCustomAction(aleatoire, null); } catch (Throwable ignore) {} }
    public void basculerRepeter() { try { actuel.getTransportControls().sendCustomAction(repeter, null); } catch (Throwable ignore) {} }
    /** null : l'appli ne propose pas ce bouton ; sinon, allumé ou non d'après son nom (« Lecture aléatoire activée »). */
    static Boolean allume(PlaybackState.CustomAction a) {
        if (a == null) return null;
        String n = String.valueOf(a.getName()).toLowerCase(java.util.Locale.ROOT);
        return n.matches("(?s).*\\b(activ[ée]e?|on|enabled)\\b.*") && !n.matches("(?s).*\\b(d[ée]sactiv[ée]e?|off|disabled)\\b.*");
    }
    public Boolean aleatoireActif() { return allume(aleatoire); }
    public Boolean repeterActif() { return allume(repeter); }
    public void lectureOuPause() {
        try {
            MediaController.TransportControls t = actuel.getTransportControls();
            if (joue) t.pause(); else avecSoutien(t::play);
        } catch (Throwable ignore) {}
    }

    /**
     * Couleurs du lecteur tirées de la pochette, à la manière du Now bar Samsung :
     * fond = tons sombres et désaturés du haut et du bas de l'image ; accent = la teinte la plus vive ; clairs = l'accent très éclairci.
     */
    void couleurs(Bitmap b) {
        try {
            Bitmap p = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), 24, 24, true);
            float[] hsv = new float[3];
            float meilleur = -1; int vive = accent;
            long rh = 0, gh = 0, bh = 0, rb = 0, gb = 0, bb = 0; int nh = 0, nb = 0;
            for (int y = 0; y < 24; y++) for (int x = 0; x < 24; x++) {
                int c = p.getPixel(x, y);
                Color.colorToHSV(c, hsv);
                float score = hsv[1] * (1f - Math.abs(hsv[2] - 0.75f));
                if (score > meilleur) { meilleur = score; vive = c; }
                if (y < 12) { rh += Color.red(c); gh += Color.green(c); bh += Color.blue(c); nh++; }
                else { rb += Color.red(c); gb += Color.green(c); bb += Color.blue(c); nb++; }
            }
            haut = sombre(Color.rgb((int) (rh / nh), (int) (gh / nh), (int) (bh / nh)), 0.29f);
            bas = sombre(Color.rgb((int) (rb / nb), (int) (gb / nb), (int) (bb / nb)), 0.15f);
            Color.colorToHSV(vive, hsv);
            hsv[1] = Math.max(hsv[1], 0.55f); hsv[2] = Math.max(Math.min(hsv[2], 0.86f), 0.7f);
            accent = Color.HSVToColor(hsv);
            float[] c2 = hsv.clone(); c2[1] = 0.32f; c2[2] = 0.98f; clair = Color.HSVToColor(c2);
            float[] c3 = hsv.clone(); c3[1] = 0.14f; c3[2] = 1f; tresClair = Color.HSVToColor(c3);
        } catch (Throwable ignore) {}
    }

    /** Teinte gardée, saturation réduite, luminosité fixée (comme les pilules sombres du Now bar). */
    static int sombre(int c, float lum) {
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        hsv[1] = Math.min(hsv[1], 0.35f);
        hsv[2] = lum;
        return Color.HSVToColor(hsv);
    }
}
