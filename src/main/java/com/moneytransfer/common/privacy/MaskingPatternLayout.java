package com.moneytransfer.common.privacy;

import ch.qos.logback.classic.PatternLayout;
import ch.qos.logback.classic.spi.ILoggingEvent;

/**
 * Masks a log line just before it is written. The code should not log personal data in the first place; this layer
 * covers what slips through, and exception messages such as "Key (iban)=(TR...) already exists".
 */
public class MaskingPatternLayout extends PatternLayout {

    @Override
    public String doLayout(ILoggingEvent event) {
        return PiiMasker.mask(super.doLayout(event));
    }
}
