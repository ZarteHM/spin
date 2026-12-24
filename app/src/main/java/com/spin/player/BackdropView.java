package com.spin.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * Fond du lecteur : les trois couleurs de la pochette en grandes nappes qui dérivent lentement
 * pendant la lecture et respirent avec le volume du morceau ; la pochette floutée en filigrane.
 */
public class BackdropView extends View {
    private Bitmap cur, prev, curSoft, prevSoft;
    private long changedAt;
    private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint blob = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final float[] hv = new float[3];
    private static Bitmap sprite;

    /** Halo radial en ALPHA_8 : opaque au centre, un tiers à mi-rayon, nul au bord. */
    private static Bitmap lightSprite() {
        if (sprite != null) return sprite;
        int n = 128;
        Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ALPHA_8);
        Canvas c = new Canvas(b);
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        q.setShader(new RadialGradient(n / 2f, n / 2f, n / 2f, new int[]{0xFFFFFFFF, 0x55FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(n / 2f, n / 2f, n / 2f, q);
        return sprite = b;
    }
    private final Paint shade = new Paint();
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private int shadeH = -1, fluidShadeH = -1;
    private Paint fluidShade;
    private int[] pal = {0, 0, 0}, prevPal = {0, 0, 0};
    /** Phase du mouvement : n'avance que pendant la lecture. */
    private double phase;
    private long lastFrame;
    private float level, kick;

    // voile de lisibilité derrière la barre du haut, plus dense quand la pochette est claire
    private final Paint veil = new Paint();
    private int veilH = -1, veilInset = -1, insetTop;
    /** Opacité totale visée en haut (Lumières, Pochette fluide) et opacité affichée. */
    private float veilLights = 0.25f, veilFluid = SHADE_FLUID, veilA = -1;
    private static final float SHADE_LIGHTS = 0x40 / 255f, SHADE_FLUID = 0x1A / 255f;

    // voile du milieu : plafonne la luminance du fond derrière le titre, l'onde et les commandes (Style.GROUND_MAX)
    private final Paint midVeil = new Paint();
    private int midH = -1, midTop = -1, contentTop = -1;
    /** Luminance la plus claire du fond (Lumières, Pochette fluide) ; -1 : pas de pochette. */
    private double lLights = -1, lFluid = -1;
    /** Opacité du voile du milieu et luminance du fond affichées, et leurs valeurs au début du fondu. */
    private float midA, midFrom, veilFrom = -1;
    private double groundA = Style.GROUND_MIN, groundFrom = Style.GROUND_MIN;
    private int veilMode = -1;
    // arrêts des voiles sombres du fond (Lumières, Pochette fluide)
    private static final float[] SHADE_POS = {0f, 0.45f, 0.76f, 1f}, FLUID_POS = {0f, 0.45f, 0.78f, 1f};
    private static final float[] SHADE_A = {0x40, 0x60, 0xC0, 0xEE}, FLUID_A = {0x1A, 0x30, 0xA0, 0xE6};

    public BackdropView(Context c) { super(c); }

    void setInsetTop(int t) { if (t != insetTop) { insetTop = t; invalidate(); } }

    /** Deux écrans : ni voile du haut ni voile du milieu ; un voile à droite, derrière les infos du morceau. */
    private boolean bare;
    /** Bord droit du carré du disque (px) : le voile de droite y est complet ; 0 : pas d'infos, pas de voile. */
    private int sideAt;
    private final Paint sideVeil = new Paint();
    private int sideW = -1, sideX = -1;
    /** Sans pochette, les lumières suivent l'accent : leur luminance, recalculée quand il change. */
    private int plainAccent;
    private double plainL = -1;

    void setSide(int x) { if (x != sideAt) { sideAt = x; invalidate(); } }

    void setBare(boolean on) { if (on != bare) { bare = on; veilMode = -1; sizeLow(getWidth(), getHeight()); invalidate(); } }

    /** Haut du bloc titre (px, dans les coordonnées du fond) : le voile du milieu s'y cale. */
    void setContentTop(int t) { if (t != contentTop) { contentTop = t; invalidate(); } }

    int contentTop() { return contentTop; }

    public void setImage(Bitmap b, int[] palette) {
        int[] np = palette != null ? palette : new int[]{0, 0, 0};
        boolean same = b == cur && np[0] == pal[0] && np[1] == pal[1] && np[2] == pal[2];
        if (same) return;
        prevPal = currentPal();
        pal = np.clone();
        // les voiles et le fond repartent de ce qui est affiché, au rythme du fondu
        veilFrom = veilA;
        midFrom = midA;
        groundFrom = groundA;
        updateVeil(np, b);
        if (b != cur) { prev = cur; prevSoft = curSoft; cur = b; curSoft = Art.softRound(b); }
        changedAt = System.currentTimeMillis();
        invalidate();
    }

    /**
     * Opacité du voile d'après la couleur la plus claire de la pochette, après le traitement du fond :
     * 25 % jusqu'à une luminance de 0,05, 75 % à partir de 0,45 (80 % en Pochette fluide), linéaire entre les deux.
     * Les pochettes sombres gardent exactement le voile d'avant.
     */
    private void updateVeil(int[] np, Bitmap b) {
        boolean any = np[0] != 0 || np[1] != 0 || np[2] != 0;
        if (!any) {
            if (b == null) { veilLights = SHADE_LIGHTS; veilFluid = SHADE_FLUID; lLights = lFluid = -1; }   // pas de pochette
            return;   // palette pas encore prête : on garde la valeur précédente
        }
        lLights = 0;
        lFluid = 0;
        for (int c : np) {
            if (c == 0) continue;
            android.graphics.Color.colorToHSV(c, hv);
            lLights = Math.max(lLights, Style.luminance(hv[2] < 0.3f ? Style.DARK_LIGHT : c));
            lFluid = Math.max(lFluid, Style.luminance(fluidColor(c)));
        }
        float kl = (float) Math.max(0, Math.min(1, (lLights - 0.05) / 0.40));
        float kf = (float) Math.max(0, Math.min(1, (lFluid - 0.05) / 0.40));
        veilLights = 0.25f + 0.50f * kl;
        veilFluid = SHADE_FLUID + (0.80f - SHADE_FLUID) * kf;
        invalidate();
    }

    /** La couleur telle que la rend le filtre du fond fluide (saturation 2,5, puis ×1,18 + 8). */
    private static int fluidColor(int c) {
        float r = android.graphics.Color.red(c), g = android.graphics.Color.green(c), b = android.graphics.Color.blue(c);
        float l = 0.213f * r + 0.715f * g + 0.072f * b, s = 2.5f;
        return android.graphics.Color.rgb(lift(l + s * (r - l)), lift(l + s * (g - l)), lift(l + s * (b - l)));
    }

    private static int lift(float v) { return Math.max(0, Math.min(255, Math.round(Math.max(0, Math.min(255, v)) * 1.18f + 8))); }

    private float fade() { return Math.min(1f, (System.currentTimeMillis() - changedAt) / 900f); }

    private int[] currentPal() {
        float t = fade();
        int[] out = new int[3];
        for (int i = 0; i < 3; i++) out[i] = Style.mix(colorOr(prevPal[i], i), colorOr(pal[i], i), t);
        return out;
    }

    /** Sans pochette colorée : l'accent et deux variantes sombres. */
    private static int colorOr(int c, int i) {
        if (c != 0) return c;
        int a = Style.accent;
        return i == 0 ? a : i == 1 ? Style.mix(a, 0xFF3A3A48, 0.6f) : Style.mix(a, 0xFF101018, 0.5f);
    }

    private void drawCrop(Canvas c, Bitmap b, int alpha) {
        float w = getWidth(), h = getHeight();
        float s = Math.max(w / b.getWidth(), h / b.getHeight()) * 1.15f;
        float bw = b.getWidth() * s, bh = b.getHeight() * s;
        src.set(0, 0, b.getWidth(), b.getHeight());
        dst.set((w - bw) / 2, (h - bh) / 2 - h * 0.08f, (w + bw) / 2, (h + bh) / 2 - h * 0.08f);
        p.setAlpha(alpha);
        c.drawBitmap(b, src, dst, p);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        AudioEngine e = AudioEngine.shared;
        boolean playing = e != null && e.mode == AudioEngine.PLAY;
        long now = System.currentTimeMillis();
        float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        if (playing) phase += dt * e.speed;

        // volume du moment : lissé pour la respiration, et ses à-coups pour la vibration
        float target = 0;
        Tape tp = e != null ? e.tape() : null;
        if (playing && tp != null && e.length() > 0) {
            int i = (int) Math.min(Tape.PEAKS - 1, Math.max(0, e.pos / e.length() * Tape.PEAKS));
            target = Math.min(1f, tp.peaks[i] * 1.4f);
        }
        float kickNow = Math.max(0, target - level);
        level += (target - level) * 0.15f;
        kick = Math.max(kick * 0.82f, kickNow);

        float t = fade();
        if (Style.backdropMode(getContext()) == 1 && (cur != null || prev != null)) {
            // pochette fluide : la pochette fondue, en plusieurs couches qui tournent lentement ;
            // ramenées aux couleurs de la palette, elles forment des nappes qui ne se mélangent pas
            if (!drawImmiscible(c, t)) {
                c.drawColor(Style.mix(colorOr(currentPal()[0], 0), 0xFF000000, 0.45f) | 0xFF000000);
                if (prevSoft != null && t < 1) drawFluid(c, prevSoft, 1 - t);
                if (curSoft != null) drawFluid(c, curSoft, t);
            }
        } else drawLights(c, t);

        // voile : couleurs en haut, sombre en bas pour les commandes
        if (shadeH != (int) h) {
            shadeH = (int) h;
            shade.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{0x40000000, 0x60000000, 0xC0000000, 0xEE000000}, new float[]{0f, 0.45f, 0.76f, 1f}, Shader.TileMode.CLAMP));
        }
        if (Style.backdropMode(getContext()) == 1) {
            // pochette fluide : voile plus léger en haut, pour des couleurs franches
            if (fluidShade == null || fluidShadeH != (int) h) {
                fluidShadeH = (int) h;
                fluidShade = new Paint();
                fluidShade.setShader(new LinearGradient(0, 0, 0, h,
                        new int[]{0x1A000000, 0x30000000, 0xA0000000, 0xE6000000}, new float[]{0f, 0.45f, 0.78f, 1f}, Shader.TileMode.CLAMP));
            }
            c.drawRect(0, 0, w, h, fluidShade);
        } else c.drawRect(0, 0, w, h, shade);
        drawVeil(c, w, h);

        if (t < 1) postInvalidateOnAnimation();
        else {
            prev = null;
            prevSoft = null;
            if (!playing) lastFrame = 0; // pendant la lecture, l'horloge du lecteur redessine (~30 images/s)
        }
    }

    /** Voile du haut : palier jusqu'au bas de la barre (insetTop + 60 dp), fondu doux jusqu'à insetTop + 132 dp. */
    private void drawVeil(Canvas c, float w, float h) {
        if (bare) {   // l'onde est sur l'écran du bas, presque noir
            Style.ground = Style.GROUND_MIN;
            drawSideVeil(c, w, h);
            return;
        }
        int mode = Style.backdropMode(getContext());
        boolean fl = mode == 1;
        float target = fl ? veilFluid : veilLights, base = fl ? SHADE_FLUID : SHADE_LIGHTS;
        float dp = getResources().getDisplayMetrics().density;
        // voile du milieu et fond derrière l'onde, visés pour ce mode
        double lsrc = fl ? lFluid : lLights, gTarget = Style.GROUND_MIN;
        float bTarget = 0;
        if (lsrc > 0) {
            double lz = under(lsrc, fl, contentTop > 0 ? Math.min(1f, contentTop / h) : 0.6f);
            bTarget = veilFor(lz);
            gTarget = Math.max(Style.GROUND_MIN, Math.min(Style.GROUND_MAX, lz * Math.pow(1 - bTarget, 2.2)));
        }
        // au rythme du fondu du fond (900 ms) ; un changement de mode passe tout de suite à la nouvelle cible
        if (mode != veilMode || veilA < 0 || veilFrom < 0) {
            veilMode = mode;
            veilFrom = target;
            midFrom = bTarget;
            groundFrom = gTarget;
        }
        float t = fade();
        veilA = veilFrom + (target - veilFrom) * t;
        midA = midFrom + (bTarget - midFrom) * t;
        groundA = groundFrom + (gTarget - groundFrom) * t;
        Style.ground = groundA;
        drawMidVeil(c, w, h, dp);
        // le fond porte déjà un voile en haut (base) : on ajoute juste ce qu'il manque pour atteindre veilA
        float extra = (veilA - base) / (1f - base);
        if (extra < 0.004f) return;
        if (veilH != (int) h || veilInset != insetTop) {
            veilH = (int) h;
            veilInset = insetTop;
            float y1 = insetTop + 60 * dp, y2 = insetTop + 132 * dp, f = y1 / y2;
            int k = Style.VEIL;
            veil.setShader(new LinearGradient(0, 0, 0, y2,
                    new int[]{k, k, Style.alpha(k, 184), Style.alpha(k, 71), Style.alpha(k, 0)},
                    new float[]{0f, f, f + (1 - f) / 3f, f + 2 * (1 - f) / 3f, 1f}, Shader.TileMode.CLAMP));
        }
        veil.setAlpha(Math.round(255 * Math.min(1f, extra)));
        c.drawRect(0, 0, w, insetTop + 132 * dp, veil);
    }

    /** Luminance du fond à la hauteur y (fraction de l'écran), sous son voile sombre. */
    private static double under(double l, boolean fl, float y) {
        return l * Math.pow(1 - shadeAt(fl ? FLUID_POS : SHADE_POS, fl ? FLUID_A : SHADE_A, y), 2.2);
    }

    /** Opacité du voile qui ramène la luminance l à GROUND_MAX. */
    private static float veilFor(double l) {
        return l <= Style.GROUND_MAX ? 0 : (float) Math.min(0.85, 1 - Math.pow(Style.GROUND_MAX / l, 1 / 2.2));
    }

    /**
     * Voile de droite (deux écrans) : fondu doux de 96 dp jusqu'au bord du carré du disque, puis palier jusqu'à droite.
     * Réglé pour le bloc d'infos le plus haut (40 dp du bord) : il ne change pas avec le nombre de lignes du titre.
     */
    private void drawSideVeil(Canvas c, float w, float h) {
        if (sideAt <= 0) return;
        int mode = Style.backdropMode(getContext());
        float dp = getResources().getDisplayMetrics().density;
        boolean fl = mode == 1 && (cur != null || prev != null);
        double l = fl ? lFluid : lLights;
        if (l <= 0 || pal[0] == 0 || pal[1] == 0 || pal[2] == 0) l = Math.max(l, plainLight());
        float target = veilFor(under(l, fl, Math.min(1f, 40 * dp / h)));
        if (mode != veilMode) { veilMode = mode; midFrom = target; }
        midA = midFrom + (target - midFrom) * fade();
        if (midA < 0.004f) return;
        float x0 = sideAt - 96 * dp;
        if (sideW != (int) w || sideX != sideAt) {
            sideW = (int) w;
            sideX = sideAt;
            float f = Math.min(1f, 96 * dp / Math.max(1f, w - x0));
            int k = Style.VEIL;
            sideVeil.setShader(new LinearGradient(x0, 0, w, 0,
                    new int[]{Style.alpha(k, 0), Style.alpha(k, 71), Style.alpha(k, 184), k, k},
                    new float[]{0f, f / 3f, 2 * f / 3f, f, 1f}, Shader.TileMode.CLAMP));
        }
        sideVeil.setAlpha(Math.round(255 * Math.min(1f, midA)));
        // dès 1 dp : au tout premier pixel d'un dégradé, certains rendus tracent une ligne sombre
        c.drawRect(x0 + dp, 0, w, h, sideVeil);
    }

    /** Luminance la plus claire des lumières tirées de l'accent (couleur absente de la palette). */
    private double plainLight() {
        int a = Style.accent;
        if (a != plainAccent || plainL < 0) {
            plainAccent = a;
            plainL = 0;
            for (int i = 0; i < 3; i++) {
                int k = colorOr(0, i);
                android.graphics.Color.colorToHSV(k, hv);
                plainL = Math.max(plainL, Style.luminance(hv[2] < 0.3f ? Style.DARK_LIGHT : k));
            }
        }
        return plainL;
    }

    /** Opacité (0 à 1) du voile sombre du fond à la hauteur y (fraction de l'écran), entre ses arrêts. */
    private static float shadeAt(float[] pos, float[] a, float y) {
        for (int i = 1; i < pos.length; i++) {
            if (y <= pos[i]) {
                float k = (y - pos[i - 1]) / (pos[i] - pos[i - 1]);
                return (a[i - 1] + (a[i] - a[i - 1]) * Math.max(0f, k)) / 255f;
            }
        }
        return a[a.length - 1] / 255f;
    }

    /**
     * Voile du milieu : fondu doux de 96 dp jusqu'au haut du bloc titre, puis palier jusqu'en bas, à l'opacité midA.
     * Il ne bouge pas avec les lumières et ne respire pas avec le son.
     */
    private void drawMidVeil(Canvas c, float w, float h, float dp) {
        if (contentTop <= 0 || midA < 0.004f) return;
        float y0 = contentTop - 96 * dp;
        if (midH != (int) h || midTop != contentTop) {
            midH = (int) h;
            midTop = contentTop;
            float f = Math.min(1f, 96 * dp / Math.max(1f, h - y0));
            int k = Style.VEIL;
            midVeil.setShader(new LinearGradient(0, y0, 0, h,
                    new int[]{Style.alpha(k, 0), Style.alpha(k, 71), Style.alpha(k, 184), k, k},
                    new float[]{0f, f / 3f, 2 * f / 3f, f, 1f}, Shader.TileMode.CLAMP));
        }
        midVeil.setAlpha(Math.round(255 * Math.min(1f, midA)));
        c.drawRect(0, Math.max(0, y0), w, h, midVeil);
    }

    private final Paint fluid = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    {
        android.graphics.ColorMatrix cm = new android.graphics.ColorMatrix();
        cm.setSaturation(2.5f);
        // un peu plus lumineux : les couleurs ressortent sous le voile
        android.graphics.ColorMatrix lift = new android.graphics.ColorMatrix(new float[]{
                1.18f, 0, 0, 0, 8, 0, 1.18f, 0, 0, 8, 0, 0, 1.18f, 0, 8, 0, 0, 0, 1, 0});
        cm.postConcat(lift);
        fluid.setColorFilter(new android.graphics.ColorMatrixColorFilter(cm));
    }

    /** Couches : position (fractions de l'écran), taille, vitesse de rotation, rayon d'orbite, opacité. */
    private static final float[][] LAYERS = {
            {0.5f, 0.42f, 2.3f, 9f, 0.00f, 1.0f},
            {0.25f, 0.25f, 1.5f, -14f, 0.10f, 0.9f},
            {0.78f, 0.55f, 1.3f, 19f, 0.12f, 0.85f},
            {0.45f, 0.80f, 1.2f, -24f, 0.09f, 0.8f},
    };

    private void drawFluid(Canvas c, Bitmap b, float alpha) {
        float w = getWidth(), h = getHeight();
        float big = Math.max(w, h);
        src.set(0, 0, b.getWidth(), b.getHeight());
        for (int i = 0; i < LAYERS.length; i++) {
            float[] q = LAYERS[i];
            double a = phase * 0.6 + i * 1.7;
            float x = w * q[0] + big * q[4] * (float) Math.cos(a);
            float y = h * q[1] + big * q[4] * (float) Math.sin(a * 0.8);
            float size = big * q[2] * (1f + 0.07f * level + 0.06f * kick);
            c.save();
            c.translate(x, y);
            c.rotate((float) (phase * q[3] + i * 60));
            dst.set(-size / 2, -size / 2, size / 2, size / 2);
            fluid.setAlpha(Math.round(255 * q[5] * alpha));
            c.drawBitmap(b, src, dst, fluid);
            c.restore();
        }
    }

    // ---------- nappes non miscibles (Pochette fluide) ----------
    /** Largeur du rendu basse résolution ; agrandi avec lissage, il adoucit les bords sans escalier. */
    private static final int LOW_W = 96;
    /** Au plus 30 recalculs par seconde ; entre deux, le dernier rendu est redessiné. */
    private static final long QUANT_MS = 33;
    /** Largeur de la frontière (fraction de l'écart entre les deux couleurs) et hystérésis (8 %). */
    private static final float EDGE = 0.25f, KEEP = 1.08f * 1.08f;
    private Bitmap low;
    private Canvas lowC;
    private int[] px;
    private byte[] idx;
    private long quantAt;
    private final Paint lowPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect lowSrc = new Rect();
    /** Les 4 couleurs des nappes (r, g, b) et leurs écarts deux à deux. */
    private final float[] qr = new float[4], qg = new float[4], qb = new float[4], qd = new float[16];
    private final int[] qc = new int[4];

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        sizeLow(w, h);
    }

    /** Petit rendu des nappes ; deux écrans : LOW_W compte pour la hauteur, sinon les bords feraient des marches en paysage. */
    private void sizeLow(int w, int h) {
        if (w <= 0 || h <= 0) return;
        int lw = bare && w > h ? Math.round(LOW_W * (float) w / h) : LOW_W;
        int lh = Math.max(1, Math.round(lw * (float) h / w));
        // seulement au changement de taille : rien n'est créé pendant le dessin
        low = Bitmap.createBitmap(lw, lh, Bitmap.Config.ARGB_8888);
        lowC = new Canvas(low);
        px = new int[lw * lh];
        idx = new byte[lw * lh];
        quantAt = 0;
    }

    /** Distance RVB pondérée (2, 4, 3), au carré. */
    private static float dist2(float dr, float dg, float db) { return 2 * dr * dr + 4 * dg * dg + 3 * db * db; }

    /**
     * Pochette fluide en nappes franches : les couches sont dessinées en petit, chaque pixel prend la plus proche
     * des 4 couleurs de la palette (fondu court vers la deuxième près de la frontière, liseré plus sombre),
     * puis le tout est agrandi avec lissage. Faux (rendu habituel) sans palette ou si ses couleurs se confondent.
     */
    private boolean drawImmiscible(Canvas c, float t) {
        if (low == null || pal[0] == 0 && pal[1] == 0 && pal[2] == 0) return false;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - quantAt >= QUANT_MS || quantAt == 0) {
            // palette des nappes : les 3 couleurs telles que les rend le filtre, plus la plus sombre à 35 %
            int[] cp = currentPal();
            int dark = 0;
            float dl = Float.MAX_VALUE, spread = 0;
            for (int i = 0; i < 3; i++) {
                qc[i] = fluidColor(colorOr(cp[i], i));
                float l = (float) Style.luminance(qc[i]);
                if (l < dl) { dl = l; dark = qc[i]; }
            }
            qc[3] = Style.mix(dark, 0xFF000000, 0.65f) | 0xFF000000;
            for (int i = 0; i < 4; i++) {
                qr[i] = android.graphics.Color.red(qc[i]);
                qg[i] = android.graphics.Color.green(qc[i]);
                qb[i] = android.graphics.Color.blue(qc[i]);
            }
            for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) {
                qd[i * 4 + j] = (float) Math.sqrt(dist2(qr[i] - qr[j], qg[i] - qg[j], qb[i] - qb[j]));
                if (i < 3 && j < 3) spread = Math.max(spread, qd[i * 4 + j]);
            }
            if (spread < 40) return false;   // couleurs presque identiques : rendu habituel
            quantAt = now;
            // les couches, à l'échelle du petit rendu
            float k = low.getWidth() / (float) getWidth();
            lowC.drawColor(Style.mix(colorOr(cp[0], 0), 0xFF000000, 0.45f) | 0xFF000000);
            lowC.save();
            lowC.scale(k, k);
            if (prevSoft != null && t < 1) drawFluid(lowC, prevSoft, 1 - t);
            if (curSoft != null) drawFluid(lowC, curSoft, t);
            lowC.restore();
            int lw = low.getWidth(), lh = low.getHeight();
            low.getPixels(px, 0, lw, 0, 0, lw, lh);
            for (int n = 0; n < px.length; n++) {
                int v = px[n];
                float r = (v >> 16) & 0xFF, g = (v >> 8) & 0xFF, b = v & 0xFF;
                int i1 = 0, i2 = 1;
                float d1 = Float.MAX_VALUE, d2 = Float.MAX_VALUE;
                for (int j = 0; j < 4; j++) {
                    float dj = dist2(r - qr[j], g - qg[j], b - qb[j]);
                    if (dj < d1) { d2 = d1; i2 = i1; d1 = dj; i1 = j; }
                    else if (dj < d2) { d2 = dj; i2 = j; }
                }
                // hystérésis : le pixel garde sa nappe tant que la nouvelle n'est pas nettement plus proche
                int was = idx[n];
                if (was != i1) {
                    float dw = dist2(r - qr[was], g - qg[was], b - qb[was]);
                    if (dw <= d1 * KEEP) { i2 = i1; d2 = d1; i1 = was; d1 = dw; }
                }
                idx[n] = (byte) i1;
                float e = (float) Math.sqrt(d2) - (float) Math.sqrt(d1);
                float m = EDGE * qd[i1 * 4 + i2];
                float cr = qr[i1], cg = qg[i1], cb = qb[i1];
                if (m > 0 && e < m) {
                    // fondu vers la deuxième nappe : 50 % sur la frontière, 0 % à l'écart m (smoothstep)
                    float x = Math.max(0f, e / m), f = 0.5f * (1f - x * x * (3 - 2 * x));
                    cr += (qr[i2] - cr) * f;
                    cg += (qg[i2] - cg) * f;
                    cb += (qb[i2] - cb) * f;
                    if (e < m / 3) { cr *= 0.85f; cg *= 0.85f; cb *= 0.85f; }   // liseré, comme un ménisque
                }
                px[n] = 0xFF000000 | ((int) cr << 16) | ((int) cg << 8) | (int) cb;
            }
            low.setPixels(px, 0, lw, 0, 0, lw, lh);
        }
        lowSrc.set(0, 0, low.getWidth(), low.getHeight());
        dst.set(0, 0, getWidth(), getHeight());
        c.drawBitmap(low, lowSrc, dst, lowPaint);
        return true;
    }

    private void drawLights(Canvas c, float t) {
        float w = getWidth(), h = getHeight();
        c.drawColor(Style.BG);
        // la pochette, en filigrane
        if (prev != null && t < 1) drawCrop(c, prev, Math.round(55 * (1 - t)));
        if (cur != null) drawCrop(c, cur, Math.round(55 * t));

        // trois lumières, une par couleur, bien séparées, qui dérivent et vibrent avec le son
        int[] cp = currentPal();
        float big = Math.max(w, h);
        double ph = phase * 0.13;
        float[][] path = {
                {0.22f, 0.20f, 0.50f, 1.0f, 1.3f},
                {0.86f, 0.36f, 0.46f, 0.8f, 1.7f},
                {0.40f, 0.70f, 0.44f, 1.25f, 0.9f},
        };
        float jitter = 6f * kick;
        for (int i = 2; i >= 0; i--) {
            float[] q = path[i];
            float x = w * (q[0] + 0.16f * (float) Math.sin(ph * q[3] + i * 2.1)) + jitter * (float) Math.sin(phase * 47 + i * 3);
            float y = h * (q[1] + 0.10f * (float) Math.cos(ph * q[4] + i * 1.3)) + jitter * (float) Math.cos(phase * 53 + i);
            float r = big * q[2] * (1f + 0.16f * level + 0.14f * kick + 0.04f * (float) Math.sin(ph * 2.3 + i));
            int col = cp[i];
            // une lumière noire ne se verrait pas : elle devient un gris profond
            android.graphics.Color.colorToHSV(col, hv);
            if (hv[2] < 0.3f) col = Style.DARK_LIGHT;
            int a0 = Math.min(0xFF, Math.round((i == 0 ? 0xD8 : 0xC8) * (0.85f + 0.15f * level + 0.2f * kick)));
            // une seule image de lumière (niveaux de gris), teintée par la couleur du pinceau : rien à créer par image
            blob.setColor(Style.alpha(col, a0));
            dst.set(x - r, y - r, x + r, y + r);
            c.drawBitmap(lightSprite(), null, dst, blob);
        }
    }
}
