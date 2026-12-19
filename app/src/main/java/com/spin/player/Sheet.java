package com.spin.player;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Menu qui monte du bas de l'écran : un en-tête (pochette, titre) puis des actions avec icônes. */
final class Sheet {
    static final class Item {
        final int icon;
        final String title, sub;
        final Runnable run;
        int swatch;
        boolean checked;
        Item(int icon, String title, String sub, Runnable run) { this.icon = icon; this.title = title; this.sub = sub; this.run = run; }
    }

    private final Context c;
    private final float d;
    private final List<Item> items = new ArrayList<>();
    private String title, subtitle;
    private android.graphics.Bitmap art;

    Sheet(Context c) {
        this.c = c;
        d = c.getResources().getDisplayMetrics().density;
    }

    Sheet title(String t, String sub) { title = t; subtitle = sub; return this; }
    Sheet art(android.graphics.Bitmap b) { art = b; return this; }
    Sheet add(int icon, String t, Runnable r) { items.add(new Item(icon, t, null, r)); return this; }
    Sheet add(int icon, String t, String sub, Runnable r) { items.add(new Item(icon, t, sub, r)); return this; }
    Sheet addIf(boolean show, int icon, String t, String sub, Runnable r) { return show ? add(icon, t, sub, r) : this; }
    Sheet swatch(int color, String t, boolean checked, Runnable r) {
        Item it = new Item(0, t, null, r);
        it.swatch = color;
        it.checked = checked;
        items.add(it);
        return this;
    }

    private int dp(float v) { return Math.round(v * d); }

    void show() {
        Dialog dlg = new Dialog(c);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Style.SURFACE);
        float r = dp(28);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(bg);
        box.setPadding(dp(8), dp(10), dp(8), dp(16));

        View handle = new View(c);
        handle.setBackground(Style.round(0x33FFFFFF, dp(2)));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(dp(36), dp(4));
        hl.gravity = Gravity.CENTER_HORIZONTAL;
        hl.bottomMargin = dp(8);
        box.addView(handle, hl);

        if (title != null) {
            LinearLayout head = new LinearLayout(c);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setPadding(dp(16), dp(8), dp(16), dp(12));
            if (art != null) {
                ImageView iv = new ImageView(c);
                iv.setImageBitmap(art);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setClipToOutline(true);
                iv.setBackground(Style.round(Style.SURFACE2, dp(10)));
                LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(dp(52), dp(52));
                al.rightMargin = dp(14);
                head.addView(iv, al);
            }
            LinearLayout tx = new LinearLayout(c);
            tx.setOrientation(LinearLayout.VERTICAL);
            TextView t = new TextView(c);
            t.setText(title);
            t.setTextSize(art != null ? 17 : 20);
            t.setTypeface(Style.bold());
            t.setTextColor(Style.TEXT);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(t);
            if (subtitle != null && !subtitle.isEmpty()) {
                TextView s = new TextView(c);
                s.setText(subtitle);
                s.setTextSize(14);
                s.setTextColor(Style.TEXT2);
                s.setSingleLine(true);
                s.setEllipsize(TextUtils.TruncateAt.END);
                tx.addView(s);
            }
            head.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
            box.addView(head);
            View line = new View(c);
            line.setBackgroundColor(Style.LINE);
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
            ll.setMargins(dp(16), 0, dp(16), dp(6));
            box.addView(line, ll);
        }

        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        for (Item it : items) {
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), dp(6), dp(16), dp(6));
            row.setMinimumHeight(dp(56));
            row.setBackground(Style.ripple(null, dp(14)));
            View lead;
            if (it.icon != 0) {
                ImageView iv = new ImageView(c);
                Drawable ic = c.getDrawable(it.icon).mutate();
                ic.setTint(Style.TEXT);
                iv.setImageDrawable(ic);
                lead = iv;
            } else {
                View sw = new View(c);
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                if (it.swatch != 0) g.setColor(it.swatch);
                else g.setColors(new int[]{0xFFFF7A59, 0xFFFFC145, 0xFF7CF2C2, 0xFF5CC8FF, 0xFFB79CFF});
                if (it.checked) g.setStroke(dp(2), Style.TEXT);
                sw.setBackground(g);
                lead = sw;
            }
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(dp(24), dp(24));
            il.rightMargin = dp(18);
            row.addView(lead, il);
            LinearLayout tx = new LinearLayout(c);
            tx.setOrientation(LinearLayout.VERTICAL);
            TextView t = new TextView(c);
            t.setText(it.title);
            t.setTextSize(16);
            t.setTextColor(it.checked ? Style.accent : Style.TEXT);
            t.setTypeface(it.checked ? Style.medium() : Style.regular());
            tx.addView(t);
            if (it.sub != null) {
                TextView s = new TextView(c);
                s.setText(it.sub);
                s.setTextSize(13);
                s.setTextColor(Style.TEXT3);
                tx.addView(s);
            }
            row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
            row.setOnClickListener(v -> {
                dlg.dismiss();
                if (it.run != null) it.run.run();
            });
            list.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        ScrollView sv = new ScrollView(c);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, -2));

        dlg.setContentView(box);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.setDimAmount(0.6f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setWindowAnimations(android.R.style.Animation_InputMethod);
            w.setNavigationBarColor(Style.SURFACE);
        }
        dlg.show();
    }
}
