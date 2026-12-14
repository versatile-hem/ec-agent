package com.ek.app.pnl.parse;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Lenient number parsing for marketplace reports ("1,234.50", "", "-", "₹ 99"). */
public final class Num {

    private Num() {
    }

    public static BigDecimal dec(Object v) {
        if (v == null) return BigDecimal.ZERO;
        if (v instanceof BigDecimal b) return b;
        if (v instanceof Number n) return BigDecimal.valueOf(n.doubleValue()).setScale(4, RoundingMode.HALF_UP);
        String s = v.toString().replace(",", "").replace("₹", "").replace("Rs.", "").trim();
        if (s.isEmpty() || s.equals("-") || s.equalsIgnoreCase("NA")) return BigDecimal.ZERO;
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    public static int units(Object v) {
        return dec(v).setScale(0, RoundingMode.HALF_UP).intValue();
    }
}
