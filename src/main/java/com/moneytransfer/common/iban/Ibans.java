package com.moneytransfer.common.iban;

import java.math.BigInteger;
import java.util.Locale;
import java.util.regex.Pattern;

public final class Ibans {

    private static final Pattern TURKISH_IBAN = Pattern.compile("TR\\d{24}");
    private static final BigInteger NINETY_SEVEN = BigInteger.valueOf(97);

    private Ibans() {
    }

    /** Locale.ROOT is required: in a Turkish locale "i".toUpperCase() is "İ" and the comparison breaks. */
    public static String normalize(String iban) {
        return iban == null ? null : iban.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
    }

    /** ISO 13616: move the first 4 characters to the end, turn letters into numbers; the result mod 97 must be 1. */
    public static boolean isValid(String iban) {
        return iban != null && TURKISH_IBAN.matcher(iban).matches() && mod97(iban) == 1;
    }

    private static int mod97(String iban) {
        String rearranged = iban.substring(4) + iban.substring(0, 4);
        StringBuilder digits = new StringBuilder();
        for (char c : rearranged.toCharArray()) {
            digits.append(Character.getNumericValue(c)); // A=10 ... Z=35
        }
        return new BigInteger(digits.toString()).mod(NINETY_SEVEN).intValue();
    }
}
