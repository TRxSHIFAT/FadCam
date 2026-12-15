package com.fadcam.decoy;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.TextViewCompat;

import com.fadcam.MainActivity;

/**
 * A working basic calculator. Typing the decoy PIN and pressing "=" opens the real app;
 * anything else is just arithmetic. Built in code (no XML) so it never depends on app themes.
 */
public class DecoyCalculatorActivity extends Activity {

    private static final int BG = 0xFF0B0B0C, PANEL = 0xFF1E1E1F, KEY = 0xFF1F1F21,
            EDGE = 0xFF38383A, ACCENT = 0xFFE53935;

    private TextView display;
    private TextView preview;
    private final StringBuilder expr = new StringBuilder();
    private final java.util.ArrayList<String> history = new java.util.ArrayList<>();
    private boolean justEvaluated = false;

    private static final String[][] KEYS = {
            {"C", "\u00B1", "%", "\u00F7"},
            {"7", "8", "9", "\u00D7"},
            {"4", "5", "6", "\u2212"},
            {"1", "2", "3", "+"},
            {"0", ".", "\u232B", "="},
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(PANEL);
        getWindow().setNavigationBarColor(BG);

        LinearLayout root = column();
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), 0,
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            View top = ((ViewGroup) v).getChildAt(0);
            top.setPadding(dp(24), insets.getSystemWindowInsetTop() + dp(12), dp(16), dp(16));
            return insets;
        });

        LinearLayout panel = column();
        float r = dp(28);
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(PANEL);
        panelBg.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
        panel.setBackground(panelBg);
        panel.setPadding(dp(24), dp(12), dp(16), dp(16));

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(20, Color.WHITE, Gravity.START);
        title.setText("Calculator");
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView clock = text(24, 0xFF9E9E9E, Gravity.CENTER);
        clock.setText("\u21BA");
        clock.setContentDescription("History");
        clock.setBackground(ripple(null));
        clock.setOnClickListener(v -> showHistory());
        bar.addView(clock, new LinearLayout.LayoutParams(dp(48), dp(48)));
        panel.addView(bar);

        preview = text(28, 0xFF8E8E93, Gravity.END | Gravity.BOTTOM);
        preview.setMaxLines(1);
        preview.setEllipsize(android.text.TextUtils.TruncateAt.START);
        panel.addView(preview, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        display = text(64, Color.WHITE, Gravity.END | Gravity.CENTER_VERTICAL);
        display.setMaxLines(1);
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(display, 24, 68, 2,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        panel.addView(display, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(88)));
        root.addView(panel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 2f));

        LinearLayout keys = column();
        keys.setPadding(dp(10), dp(12), dp(10), dp(12));
        int index = 0;
        for (String[] row : KEYS) {
            LinearLayout line = new LinearLayout(this);
            for (String k : row) {
                View key = makeKey(k);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                lp.setMargins(dp(6), dp(6), dp(6), dp(6));
                line.addView(key, lp);
                // Staggered entrance.
                key.setAlpha(0f);
                key.setTranslationY(dp(24));
                key.animate().alpha(1f).translationY(0f).setStartDelay(index++ * 14L)
                        .setDuration(220).start();
            }
            keys.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }
        root.addView(keys, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 3.4f));
        setContentView(root);
        refresh();
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private TextView text(int sp, int color, int gravity) {
        TextView view = new TextView(this);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setGravity(gravity);
        return view;
    }

    private android.graphics.drawable.Drawable ripple(GradientDrawable content) {
        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(dp(18));
        mask.setColor(Color.WHITE);
        return new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x40FFFFFF), content, mask);
    }

    private View makeKey(final String label) {
        boolean equals = "=".equals(label);
        boolean accent = isOp(label) || "C".equals(label) || "%".equals(label) || "\u00B1".equals(label);
        TextView key = text(28, equals ? Color.WHITE : accent ? ACCENT : Color.WHITE, Gravity.CENTER);
        key.setText(label);
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(18));
        shape.setColor(equals ? ACCENT : KEY);
        shape.setStroke(dp(1), equals ? ACCENT : EDGE);
        key.setBackground(ripple(shape));
        key.setClickable(true);
        key.setFocusable(true);
        com.fadcam.Utils.attachPressScale(key);
        key.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
            onKey(label);
        });
        return key;
    }

    private void showHistory() {
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("History")
                .setMessage(history.isEmpty() ? "No calculations yet"
                        : android.text.TextUtils.join("\n\n", history))
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton("Clear", (dialog, which) -> history.clear())
                .show();
    }

    private static boolean isOp(String s) {
        return "+".equals(s) || "\u2212".equals(s) || "\u00D7".equals(s) || "\u00F7".equals(s);
    }

    private static boolean isOp(char c) {
        return isOp(String.valueOf(c));
    }

    private void onKey(String k) {
        if (k.length() == 1 && k.charAt(0) >= '0' && k.charAt(0) <= '9') {
            if (justEvaluated) {
                expr.setLength(0);
                justEvaluated = false;
            }
            if (expr.length() < 24) expr.append(k);
        } else if (".".equals(k)) {
            if (justEvaluated) {
                expr.setLength(0);
                justEvaluated = false;
            }
            int i = expr.length() - 1;
            while (i >= 0 && (Character.isDigit(expr.charAt(i)) || expr.charAt(i) == '.')) i--;
            String currentNumber = expr.substring(i + 1);
            if (!currentNumber.contains(".")) {
                if (currentNumber.isEmpty()) expr.append('0');
                expr.append('.');
            }
        } else if (isOp(k)) {
            justEvaluated = false;
            if (expr.length() == 0) {
                if ("\u2212".equals(k)) expr.append(k);
            } else if (isOp(expr.charAt(expr.length() - 1))) {
                expr.setCharAt(expr.length() - 1, k.charAt(0));
            } else {
                expr.append(k);
            }
        } else if ("%".equals(k)) {
            if (expr.length() > 0 && Character.isDigit(expr.charAt(expr.length() - 1))) expr.append('%');
        } else if ("C".equals(k)) {
            expr.setLength(0);
            justEvaluated = false;
        } else if ("\u232B".equals(k)) {
            if (expr.length() > 0) expr.setLength(expr.length() - 1);
            justEvaluated = false;
        } else if ("\u00B1".equals(k)) {
            toggleSign();
        } else if ("=".equals(k)) {
            equalsPressed();
            return;
        }
        refresh();
    }

    private void toggleSign() {
        int end = expr.length();
        int i = end - 1;
        while (i >= 0 && (Character.isDigit(expr.charAt(i)) || expr.charAt(i) == '.')) i--;
        int start = i + 1;
        if (start == end) return; // no number at the end
        if (start > 0 && expr.charAt(start - 1) == '\u2212' && (start - 1 == 0 || isOp(expr.charAt(start - 2)))) {
            expr.deleteCharAt(start - 1);
        } else {
            expr.insert(start, '\u2212');
        }
    }

    private void equalsPressed() {
        String typed = expr.toString();
        if (DecoyPin.isValidFormat(typed) && DecoyGate.verifyPin(this, typed)) {
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }
        try {
            String r = CalcEngine.evaluate(typed);
            boolean calculation = false;
            for (int i = 1; i < typed.length(); i++) calculation |= isOp(typed.charAt(i)) || typed.charAt(i) == '%';
            expr.setLength(0);
            expr.append(r.startsWith("-") ? "\u2212" + r.substring(1) : r);
            justEvaluated = true;
            refresh();
            // Bare numbers are never stored, so a mistyped PIN leaves no trace.
            if (calculation) {
                history.add(0, typed + " = " + display.getText());
                if (history.size() > 20) history.remove(20);
                preview.setText(typed);
                display.setAlpha(0f);
                display.setTranslationY(dp(20));
                display.animate().alpha(1f).translationY(0f).setDuration(180).start();
            }
        } catch (ArithmeticException | NumberFormatException e) {
            expr.setLength(0);
            justEvaluated = true;
            preview.setText("");
            display.setText("Error");
        }
    }

    private void refresh() {
        display.setText(expr.length() == 0 ? "0" : expr.toString());
        // Right after "=" the line above keeps the calculation; otherwise show a live result.
        if (justEvaluated) return;
        String live = "";
        boolean hasOperator = false;
        for (int i = 1; i < expr.length(); i++) hasOperator |= isOp(expr.charAt(i));
        if (hasOperator && !isOp(expr.charAt(expr.length() - 1))) {
            try {
                live = CalcEngine.evaluate(expr.toString());
            } catch (ArithmeticException | NumberFormatException e) {
                live = "";
            }
        }
        preview.setText(live);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
