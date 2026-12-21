package com.moneytransfer.common.correlation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CorrelationIdTest {

    @Test
    void keepsValidIdFromClientAndCleansUp() {
        try (CorrelationId.Scope scope = CorrelationId.open("request-12345678")) {
            assertThat(scope.id()).isEqualTo("request-12345678");
            assertThat(CorrelationId.current()).isEqualTo("request-12345678");
        }
        assertThat(CorrelationId.current()).isNull();
    }

    @Test
    void replacesUnsafeValueSoLogsCannotBeForged() {
        try (CorrelationId.Scope scope = CorrelationId.open("abc\n2026-12-21 INFO forged line")) {
            assertThat(scope.id()).matches("[0-9a-f-]{36}");
        }
    }
}
