package com.moneytransfer.common.privacy;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Masks IBANs, phone numbers and emails in free text, as required by KVKK, Turkey's data protection law. */
public final class PiiMasker {

    // Also catches IBANs written with spaces: "TR12 0006 1005 ..."
    private static final Pattern IBAN = Pattern.compile("\\bTR\\d{2}(?: ?\\d){18} ?(\\d) ?(\\d) ?(\\d) ?(\\d)\\b");
    private static final Pattern PHONE = Pattern.compile("(?<![\\w])(?:\\+90|0090|90|0)? ?5\\d{2} ?\\d{3} ?\\d{2} ?(\\d{2})(?!\\w)");
    private static final Pattern EMAIL = Pattern.compile("\\b([A-Za-z0-9])[A-Za-z0-9._%+-]*@([A-Za-z0-9.-]+\\.[A-Za-z]{2,})\\b");

    private PiiMasker() {
    }

    public static String mask(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String masked = replace(IBAN, text, "TR** **** $1$2$3$4");
        masked = replace(PHONE, masked, "*** *** ** $1");
        return replace(EMAIL, masked, "$1***@$2");
    }

    private static String replace(Pattern pattern, String text, String replacement) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.replaceAll(replacement) : text;
    }
}
