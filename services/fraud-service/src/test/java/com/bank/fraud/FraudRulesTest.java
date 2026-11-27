package com.bank.fraud;

import static org.assertj.core.api.Assertions.assertThat;

import com.bank.fraud.v1.CheckPaymentRequest;
import com.bank.fraud.v1.Decision;
import org.junit.jupiter.api.Test;

class FraudRulesTest {

    private final FraudRules rules = new FraudRules();

    private CheckPaymentRequest request(String iban, String amount) {
        return CheckPaymentRequest.newBuilder().setPaymentId("p1").setDebtorAccountId("a1")
                .setCreditorIban(iban).setAmount(amount).setCurrency("EUR").build();
    }

    @Test
    void approvesNormalPayment() {
        assertThat(rules.evaluate(request("ES9121000418450200051332", "100.00")).decision())
                .isEqualTo(Decision.DECISION_APPROVE);
    }

    @Test
    void rejectsAmountAboveLimit() {
        assertThat(rules.evaluate(request("ES9121000418450200051332", "10000.01")).reason())
                .isEqualTo("AMOUNT_ABOVE_LIMIT");
    }

    @Test
    void rejectsBlockedCountry() {
        assertThat(rules.evaluate(request("KP00000000000000", "10.00")).reason())
                .isEqualTo("BLOCKED_COUNTRY");
    }
}
