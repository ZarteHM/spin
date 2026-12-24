package com.spin.player;

import android.content.Context;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.Consumer;

/**
 * Champ du haut (deux écrans) : toutes les saisies s'y font, car le clavier d'Android ne s'ouvre que sur l'écran
 * qui a le focus. Le texte est recopié en bas à chaque frappe.
 */
final class TopField extends FrameLayout {
    /** Une saisie : ce qu'on demande, et ce qu'on en fait. */
    static final class Ask {
        final String label;
        String text = "", hint = "";
        int type = InputType.TYPE_CLASS_TEXT, action = EditorInfo.IME_ACTION_DONE;
        /** Nom de la touche du clavier (null : celui du clavier). */
        String key;
        /** Texte entier sélectionné à l'ouverture. */
        boolean select;
        /** Nom ou adresse : « OK » inactif si vide, écran du bas voilé ; fermer autrement annule. */
        boolean needed;
        /** À chaque frappe ; sur « OK » ; touche « Suivant » ; toujours, une fois fermé. */
        Consumer<String> change, done;
        Runnable next, closed;
        Ask(String label) { this.label = label; }
    }

    private final float d;
    private final EditText edit;
    private final TextView label, ok;
    private final Runnable onState;
    private Ask ask;
    /** Le clavier a été vu : s'il disparaît, le champ se ferme avec lui. */
    private boolean keyboard;
    private boolean filling;

    /** onState : appelé quand une saisie commence ou finit. */
    TopField(Context c, Runnable onState) {
        super(c);
        this.onState = onState;
        d = c.getResources().getDisplayMetrics().density;
        setBackgroundColor(Style.SCRIM);
        setOnClickListener(v -> close(false));
        setVisibility(GONE);

        LinearLayout col = new Column(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClickable(true);
        label = new TextView(c);
        label.setTextSize(13);
        label.setTypeface(Style.medium());
        label.setTextColor(Style.TEXT2);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER_VERTICAL);
        label.setMinHeight(dp(20));
        label.setPadding(dp(4), 0, dp(4), 0);
        col.addView(label, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Style.round(Style.SURFACE2, dp(16)));
        row.setPadding(dp(16), 0, dp(4), 0);
        edit = new Field(c);
        edit.setSingleLine(true);
        edit.setTextSize(18);
        edit.setTextColor(Style.TEXT);
        edit.setHintTextColor(Style.TEXT3);
        edit.setBackground(null);
        edit.setPadding(0, 0, dp(8), 0);
        edit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int e) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int e) {}
            @Override public void afterTextChanged(Editable s) {
                refreshOk();
                if (!filling && ask != null && ask.change != null) ask.change.accept(s.toString());
            }
        });
        edit.setOnEditorActionListener((v, id, e) -> {
            if (e != null && e.getAction() != KeyEvent.ACTION_DOWN) return true;   // Entrée d'un clavier branché : une seule fois
            if (ask != null && ask.next != null) ask.next.run(); else close(true);
            return true;
        });
        row.addView(edit, new LinearLayout.LayoutParams(0, -1, 1));
        IconButton clear = new IconButton(c, R.drawable.ic_close, 20, "Effacer");
        clear.setColor(Style.TEXT2);
        clear.setOnClickListener(v -> edit.setText(""));
        row.addView(clear, new LinearLayout.LayoutParams(dp(48), dp(48)));
        ok = new TextView(c);
        ok.setText("OK");
        ok.setTextSize(15);
        ok.setTypeface(Style.medium());
        ok.setGravity(Gravity.CENTER);
        ok.setBackground(Style.ripple(null, dp(12)));
        ok.setOnClickListener(v -> close(true));
        row.addView(ok, new LinearLayout.LayoutParams(dp(64), dp(48)));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, dp(56));
        rl.topMargin = dp(8);
        col.addView(row, rl);
        LayoutParams cl = new LayoutParams(-1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        cl.setMargins(dp(16), dp(16), dp(16), 0);
        addView(col, cl);
    }

    private int dp(float v) { return Math.round(v * d); }

    boolean isOpen() { return ask != null; }

    /** Saisie qui voile l'écran du bas (nom, adresse). */
    boolean covers() { return ask != null && ask.needed; }

    /** Ouvre le champ, ou passe à la saisie suivante sans refermer le clavier. */
    void open(Ask a) {
        Ask old = ask;
        ask = a;
        if (old != null && old.closed != null) old.closed.run();
        label.setText(a.label);
        filling = true;
        edit.setInputType(a.type);
        edit.setTypeface(Style.regular());   // un mot de passe passerait en chasse fixe
        // jamais en plein écran : il cacherait le champ
        edit.setImeOptions(a.action | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        edit.setImeActionLabel(a.key, a.key != null ? a.action : 0);
        edit.setHint(a.hint);
        edit.setContentDescription(a.label);
        edit.setText(a.text);
        if (a.select) edit.selectAll(); else edit.setSelection(edit.length());
        filling = false;
        refreshOk();
        animate().cancel();
        if (getVisibility() != VISIBLE) { setAlpha(0f); setVisibility(VISIBLE); keyboard = false; }
        animate().alpha(1f).setDuration(150).start();
        edit.requestFocus();
        InputMethodManager im = im();
        if (im != null) im.restartInput(edit);
        edit.post(() -> { if (ask != null && im != null) im.showSoftInput(edit, 0); });
        onState.run();
    }

    /** commit : « OK » (sans effet si le texte est nécessaire et vide) ; sinon Retour, voile ou clavier fermé. */
    void close(boolean commit) {
        Ask a = ask;
        if (a == null) return;
        String s = edit.getText().toString();
        if (commit && a.needed && s.trim().isEmpty()) return;
        ask = null;
        InputMethodManager im = im();
        if (im != null) im.hideSoftInputFromWindow(getWindowToken(), 0);
        edit.clearFocus();
        animate().cancel();
        animate().alpha(0f).setDuration(150).withEndAction(this::gone).start();
        end(a);
        if (commit && a.done != null) a.done.accept(s);
    }

    /** Fermé sans animation ni effet (changement d'écran). */
    void drop() {
        Ask a = ask;
        ask = null;
        animate().cancel();
        InputMethodManager im = im();
        if (a != null && im != null) im.hideSoftInputFromWindow(getWindowToken(), 0);
        gone();
        if (a != null) end(a);
    }

    /** Le focus revient à l'écran du haut après l'ouverture : le clavier peut enfin s'afficher. */
    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        InputMethodManager im = im();
        if (has && ask != null && im != null) edit.post(() -> { if (ask != null) im.showSoftInput(edit, 0); });
    }

    private void end(Ask a) {
        if (a.closed != null) a.closed.run();
        onState.run();
    }

    private void gone() {
        setVisibility(GONE);
        filling = true;
        edit.setText("");   // rien ne reste (mot de passe)
        filling = false;
    }

    /** Clavier visible ou non, d'après les marges de la fenêtre. */
    void setKeyboard(boolean shown) {
        if (ask == null) return;
        if (shown) keyboard = true;
        else if (keyboard) { keyboard = false; close(false); }
    }

    private void refreshOk() {
        boolean on = ask == null || !ask.needed || !edit.getText().toString().trim().isEmpty();
        ok.setEnabled(on);
        ok.setTextColor(on ? Style.accentInk : Style.TEXT3);
    }

    private InputMethodManager im() { return (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE); }

    /** 560 dp de large au plus. */
    private final class Column extends LinearLayout {
        Column(Context c) { super(c); }
        @Override protected void onMeasure(int ws, int hs) {
            super.onMeasure(MeasureSpec.makeMeasureSpec(Math.min(dp(560), MeasureSpec.getSize(ws)), MeasureSpec.EXACTLY), hs);
        }
    }

    /** Retour ferme le champ et le clavier d'un seul appui (sinon le premier ne fermerait que le clavier). */
    private final class Field extends EditText {
        Field(Context c) { super(c); }
        @Override public boolean onKeyPreIme(int code, KeyEvent e) {
            if (code != KeyEvent.KEYCODE_BACK || ask == null) return super.onKeyPreIme(code, e);
            if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) close(false);
            return true;
        }
    }
}
