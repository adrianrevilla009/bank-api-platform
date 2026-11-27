package com.bank.payments;

import static org.assertj.core.api.Assertions.assertThat;

import com.bank.payments.service.IbanValidator;
import org.junit.jupiter.api.Test;

class IbanValidatorTest {

    @Test
    void acceptsValidIbans() {
        assertThat(IbanValidator.isValid("ES9121000418450200051332")).isTrue();
        assertThat(IbanValidator.isValid("DE89370400440532013000")).isTrue();
    }

    @Test
    void rejectsWrongCheckDigitsAndBadFormat() {
        assertThat(IbanValidator.isValid("ES9221000418450200051332")).isFalse();
        assertThat(IbanValidator.isValid("es9121000418450200051332")).isFalse();
        assertThat(IbanValidator.isValid("12345")).isFalse();
        assertThat(IbanValidator.isValid(null)).isFalse();
    }
}
