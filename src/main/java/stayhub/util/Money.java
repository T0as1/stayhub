package stayhub.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Conversion between BigDecimal amounts and the integer minor units stored in the database. */
public final class Money {
    private Money() { }
    public static long toMinor(BigDecimal amount) { return amount.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact(); }
    public static BigDecimal fromMinor(long minor) { return BigDecimal.valueOf(minor, 2); }
}
