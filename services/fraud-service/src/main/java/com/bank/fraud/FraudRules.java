package com.bank.fraud;

import com.bank.fraud.v1.CheckPaymentRequest;
import com.bank.fraud.v1.Decision;
import java.math.BigDecimal;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Reglas deliberadamente simples: lo importante del ejemplo es el contrato gRPC, no el motor antifraude. */
@Component
public class FraudRules {

    static final BigDecimal MAX_AMOUNT = new BigDecimal("10000.00");
    static final Set<String> BLOCKED_COUNTRIES = Set.of("KP", "IR");

    public record Verdict(Decision decision, String reason) {
    }

    public Verdict evaluate(CheckPaymentRequest request) {
        BigDecimal amount = new BigDecimal(request.getAmount());
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            return new Verdict(Decision.DECISION_REJECT, "AMOUNT_ABOVE_LIMIT");
        }
        String iban = request.getCreditorIban();
        if (iban.length() >= 2 && BLOCKED_COUNTRIES.contains(iban.substring(0, 2).toUpperCase())) {
            return new Verdict(Decision.DECISION_REJECT, "BLOCKED_COUNTRY");
        }
        return new Verdict(Decision.DECISION_APPROVE, "");
    }
}
