package com.fadcam.decoy;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.TextViewCompat;

import com.fadcam.MainActivity;

/**
 * A working basic calculator. Typing the decoy PIN and pressing "=" opens the real app;
 * anything else is just arithmetic. Built in code (no XML) so it never depends on app themes.
 */
public class DecoyCalculatorActivity extends Activity {

    private TextView display;
    private final StringBuilder expr = new StringBuilder();
    private boolean justEvaluated = false;

    private static final String[][] KEYS = {
            {"C", "\u232B", "%", "\u00F7"},
            {"7", "8", "9", "\u00D7"},
            {"4", "5", "6", "\u2212"},
            {"1", "2", "3", "+"},
            {"\u00B1", "0", ".", "="},
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(0xFF121212);
        getWindow().setNavigationBarColor(0xFF121212);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF121212);
        final int pad = dp(12);
        root.setPadding(pad, pad, pad, pad);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(pad + insets.getSystemWindowInsetLeft(), pad + insets.getSystemWindowInsetTop(),
                    pad + insets.getSystemWindowInsetRight(), pad + insets.getSystemWindowInsetBottom());
            return insets;
        });

        display = new TextView(this);
        display.setGravity(Gravity.END | Gravity.BOTTOM);
        display.setTextColor(Color.WHITE);
        display.setMaxLines(1);
        display.setPadding(dp(8), dp(8), dp(8), dp(16));
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(display, 22, 64, 2,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        root.addView(display, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 2f));

        LinearLayout pad4 = new LinearLayout(this);
        pad4.setOrientation(LinearLayout.VERTICAL);
        for (String[] row : KEYS) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            for (final String k : row) {
                r.addView(makeKey(k), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            }
            pad4.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }
        root.addView(pad4, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 5f));
        setContentView(root);
        refresh();
    }

    private View makeKey(final String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(24);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setStateListAnimator(null);
        int bg;
        if ("=".equals(label) || isOp(label)) bg = 0xFFE08A00;
        else if ("C".equals(label) || "\u232B".equals(label) || "%".equals(label) || "\u00B1".equals(label)) bg = 0xFF4A4A4A;
        else bg = 0xFF2B2B2B;
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(18));
        d.setColor(bg);
        b.setBackground(d);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> onKey(label));
        return b;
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
            expr.setLength(0);
            expr.append(r.startsWith("-") ? "\u2212" + r.substring(1) : r);
            justEvaluated = true;
            refresh();
        } catch (ArithmeticException | NumberFormatException e) {
            expr.setLength(0);
            justEvaluated = true;
            display.setText("Error");
        }
    }

    private void refresh() {
        display.setText(expr.length() == 0 ? "0" : expr.toString());
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
