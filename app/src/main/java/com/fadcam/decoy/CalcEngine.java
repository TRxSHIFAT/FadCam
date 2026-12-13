package com.fadcam.decoy;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * Tiny arithmetic evaluator for the decoy calculator: + - × ÷, unary minus, postfix %,
 * operator precedence. Pure Java (no Android dependencies) so it can be unit-tested anywhere.
 */
public final class CalcEngine {

    private static final MathContext MC = new MathContext(12, RoundingMode.HALF_UP);

    private final String s;
    private int pos = 0;

    private CalcEngine(String s) {
        this.s = s;
    }

    /** @throws ArithmeticException on division by zero or a malformed expression */
    public static String evaluate(String expr) {
        String e = expr.replace('\u00D7', '*').replace('\u00F7', '/').replace('\u2212', '-').replace(" ", "");
        while (!e.isEmpty() && "+-*/".indexOf(e.charAt(e.length() - 1)) >= 0) {
            e = e.substring(0, e.length() - 1); // ignore dangling operators ("5+" -> "5")
        }
        if (e.isEmpty()) return "0";
        CalcEngine p = new CalcEngine(e);
        BigDecimal v = p.parseExpr();
        if (p.pos != p.s.length()) throw new ArithmeticException("Bad expression");
        return format(v);
    }

    private BigDecimal parseExpr() {
        BigDecimal v = parseTerm();
        while (pos < s.length()) {
            char c = s.charAt(pos);
            if (c != '+' && c != '-') break;
            pos++;
            BigDecimal r = parseTerm();
            v = (c == '+') ? v.add(r, MC) : v.subtract(r, MC);
        }
        return v;
    }

    private BigDecimal parseTerm() {
        BigDecimal v = parseFactor();
        while (pos < s.length()) {
            char c = s.charAt(pos);
            if (c != '*' && c != '/') break;
            pos++;
            BigDecimal r = parseFactor();
            if (c == '*') {
                v = v.multiply(r, MC);
            } else {
                if (r.signum() == 0) throw new ArithmeticException("Cannot divide by zero");
                v = v.divide(r, MC);
            }
        }
        return v;
    }

    private BigDecimal parseFactor() {
        boolean neg = false;
        while (pos < s.length() && (s.charAt(pos) == '-' || s.charAt(pos) == '+')) {
            if (s.charAt(pos) == '-') neg = !neg;
            pos++;
        }
        int start = pos;
        boolean dot = false;
        while (pos < s.length()) {
            char c = s.charAt(pos);
            if (c >= '0' && c <= '9') {
                pos++;
            } else if (c == '.' && !dot) {
                dot = true;
                pos++;
            } else {
                break;
            }
        }
        if (pos == start || (pos - start == 1 && dot)) throw new ArithmeticException("Bad expression");
        BigDecimal n = new BigDecimal(s.substring(start, pos));
        while (pos < s.length() && s.charAt(pos) == '%') {
            pos++;
            n = n.divide(BigDecimal.valueOf(100), MC);
        }
        return neg ? n.negate() : n;
    }

    private static String format(BigDecimal v) {
        v = v.round(MC);
        if (v.signum() == 0) return "0";
        String r = v.stripTrailingZeros().toPlainString();
        if (r.length() > 16) {
            r = v.round(new MathContext(8, RoundingMode.HALF_UP)).stripTrailingZeros().toString();
        }
        return r;
    }
}
