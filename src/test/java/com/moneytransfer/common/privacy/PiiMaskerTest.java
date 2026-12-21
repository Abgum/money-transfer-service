package com.moneytransfer.common.privacy;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PiiMaskerTest {

    @ParameterizedTest
    @CsvSource({
            "TR330006100519786457841326,               TR** **** 1326",
            "TR33 0006 1005 1978 6457 8413 26,         TR** **** 1326",
            "+905550000001,                            *** *** ** 01",
            "05550000001,                              *** *** ** 01",
            "0555 000 00 01,                           *** *** ** 01",
            "ayse.yilmaz@example.com,                  a***@example.com"
    })
    void masksPersonalData(String raw, String masked) {
        assertThat(PiiMasker.mask("value=" + raw + " end")).isEqualTo("value=" + masked + " end");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "transfer 7f3c1a52-5550-4000-8001-905550000001a done",
            "amount=1500.00 TRY",
            "2026-12-21T17:09:00.123+03:00"
    })
    void leavesOtherValuesAlone(String text) {
        assertThat(PiiMasker.mask(text)).isEqualTo(text);
    }

    @Test
    void logLayoutMasksMessageAndStackTrace() {
        LoggerContext context = new LoggerContext();
        MaskingPatternLayout layout = new MaskingPatternLayout();
        layout.setContext(context);
        layout.setPattern("%msg%n%ex");
        layout.start();

        Exception cause = new IllegalStateException("Key (iban)=(TR330006100519786457841326) already exists");
        String line = layout.doLayout(new LoggingEvent(
                "fqcn", context.getLogger("test"), Level.ERROR, "recipient +905550000001", cause, null));

        assertThat(line)
                .contains("TR** **** 1326", "*** *** ** 01")
                .doesNotContain("TR330006100519786457841326", "5550000001");
    }
}
