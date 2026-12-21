package com.moneytransfer.common.iban;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class IbansTest {

    @Test
    void acceptsIbanWithCorrectCheckDigits() {
        assertThat(Ibans.isValid("TR330006100519786457841326")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "TR330006100519786457841327", // last digit wrong
            "TR330006100519786457843126", // two digits swapped
            "TR33000610051978645784132",  // too short
            "DE89370400440532013000",     // not Turkish
            ""
    })
    void rejectsInvalidIban(String iban) {
        assertThat(Ibans.isValid(iban)).isFalse();
    }

    @Test
    void normalizesSpacesAndCase() {
        assertThat(Ibans.normalize("tr33 0006 1005 1978 6457 8413 26")).isEqualTo("TR330006100519786457841326");
    }
}
