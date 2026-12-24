package com.spin.player;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Bandeau d'erreur du lecteur : une icône, un titre, un détail en français, et une seule action
 * (Réessayer, Sources ou Suivant). Remplace le toast « Lecture impossible : … » et son message technique.
 */
final class ErrorBanner extends LinearLayout {
    /** Actions proposées. */
    static final int RETRY = 0, SOURCES = 1, NEXT = 2;
    /** Cas « chargement trop long » (pas une erreur de décodage : il vient du lecteur). */
    static final int SLOW = 100;

    interface OnAction { void run(int action); }

    private final float d;
    private final TextView title, detail, action;
    private int act = -1, inkShown;
    private OnAction onAction;
    /** Cas affiché (Tape.FAIL_… ou SLOW), -1 si caché. */
    private int shownCase = -1;

    ErrorBanner(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(dp(56));
        setPadding(dp(12), dp(12), dp(4), dp(12));
        setBackground(Style.round(Style.alpha(Style.SURFACE2, 0xEB), dp(14)));
        setClickable(true);   // un toucher sur le bandeau ne passe pas au lecteur dessous
        setVisibility(GONE);

        ImageView ic = new ImageView(c);
        Drawable w = c.getDrawable(R.drawable.ic_warning).mutate();
        w.setTint(Style.TEXT2);
        ic.setImageDrawable(w);
        LayoutParams il = new LayoutParams(dp(20), dp(20));
        il.rightMargin = dp(12);
        addView(ic, il);

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(VERTICAL);
        title = new TextView(c);
        title.setTextSize(14);
        title.setTypeface(Style.medium());
        title.setTextColor(Style.TEXT);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(title);
        detail = new TextView(c);
        detail.setTextSize(12);
        detail.setTypeface(Style.regular());
        detail.setTextColor(Style.TEXT2);
        detail.setMaxLines(2);
        detail.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(detail);
        addView(col, new LayoutParams(0, -2, 1));

        action = new TextView(c);
        action.setTextSize(14);
        action.setTypeface(Style.medium());
        action.setGravity(Gravity.CENTER);
        action.setSingleLine(true);
        action.setMinHeight(dp(48));
        action.setMinWidth(dp(64));
        action.setPadding(dp(12), 0, dp(12), 0);
        action.setBackground(Style.ripple(null, dp(12)));
        action.setOnClickListener(v -> { if (onAction != null && act >= 0) onAction.run(act); });
        LayoutParams al = new LayoutParams(-2, -2);
        al.leftMargin = dp(8);
        addView(action, al);
    }

    private int dp(float v) { return Math.round(v * d); }

    void setOnAction(OnAction a) { onAction = a; }

    /** Deux écrans : place réservée de 60 dp ; détail sur une ligne, simple fondu de 150 ms. */
    private boolean low;

    void setLow(boolean on) {
        low = on;
        detail.setMaxLines(on ? 1 : 2);
        // un fondu en cours est mené à son terme : la vue change de fenêtre
        boolean out = getTag() != null;
        animate().cancel();
        setTag(null);
        setAlpha(1f);
        setTranslationY(0);
        if (out) setVisibility(GONE);
    }

    /** Hauteur du bandeau avec un détail d'une ligne (grande police comprise). */
    int lowHeight() { return getPaddingTop() + getPaddingBottom() + line(title) + line(detail); }

    /** Hauteur d'une ligne seule, marges de la police comprises. */
    private static int line(TextView t) {
        android.graphics.Paint.FontMetricsInt m = t.getPaint().getFontMetricsInt();
        return Math.max(t.getLineHeight(), m.bottom - m.top);
    }

    int shownCase() { return shownCase; }

    /** Affiche le cas (Tape.FAIL_… ou SLOW) pour un morceau de cette source ; sans effet s'il est déjà là. */
    void show(int kase, Track t) {
        refreshInk();
        if (kase == shownCase && getVisibility() == VISIBLE && getTag() == null) return;
        shownCase = kase;
        String src = t != null && t.kind == Track.JELLYFIN ? "Jellyfin" : "Plex";
        String ti, de;
        switch (kase) {
            case Tape.FAIL_OFFLINE: ti = "Pas de connexion"; de = "Ce morceau n'est pas téléchargé"; act = NEXT; break;
            case Tape.FAIL_UNREACHABLE: ti = "Serveur " + src + " injoignable"; de = "Vérifiez le réseau ou que le serveur est allumé"; act = RETRY; break;
            case Tape.FAIL_EXPIRED: ti = "Session " + src + " expirée"; de = "Reconnectez-vous dans Sources de musique"; act = SOURCES; break;
            case Tape.FAIL_MISSING: ti = "Fichier introuvable"; de = "Il a été déplacé ou supprimé"; act = NEXT; break;
            case Tape.FAIL_FORMAT: ti = "Format non pris en charge"; de = "Android ne sait pas lire ce fichier"; act = NEXT; break;
            case SLOW: ti = "Chargement trop long"; de = "Le réseau est lent ou le serveur ne répond pas"; act = RETRY; break;
            default: ti = "Lecture impossible"; de = "Réessayez, ou passez au morceau suivant"; act = RETRY; break;
        }
        title.setText(ti);
        detail.setText(de);
        action.setText(act == NEXT ? "Suivant" : act == SOURCES ? "Sources" : "Réessayer");
        setContentDescription(ti + ". " + de);
        // entrée : fondu et glissement de 8 dp vers le bas, 200 ms
        animate().cancel();
        setTag(null);
        setVisibility(VISIBLE);
        setAlpha(0f);
        setTranslationY(low ? 0 : -dp(8));
        animate().alpha(1f).translationY(0).setDuration(low ? 150 : 200).start();
    }

    /** Sortie : fondu de 150 ms. */
    void hide() {
        shownCase = -1;
        if (getVisibility() != VISIBLE || getTag() != null) return;
        setTag("sortie");
        animate().cancel();
        animate().alpha(0f).setDuration(150).withEndAction(() -> {
            setVisibility(GONE);
            setTag(null);
            setAlpha(1f);
        }).start();
    }

    /** Visible et pas en train de sortir. */
    boolean shown() { return getVisibility() == VISIBLE && getTag() == null; }

    /** L'action prend l'encre de l'accent (elle suit la pochette). */
    void refreshInk() {
        if (inkShown == Style.accentInk) return;
        inkShown = Style.accentInk;
        action.setTextColor(inkShown);
    }
}
