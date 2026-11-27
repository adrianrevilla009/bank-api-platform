package com.bank.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.bank.payments.client.AccountNotAccessibleException;
import com.bank.payments.client.AccountsClient;
import com.bank.payments.client.FraudClient;
import com.bank.payments.client.InsufficientFundsException;
import com.bank.payments.persistence.IdempotencyKeyEntity;
import com.bank.payments.persistence.IdempotencyKeyRepository;
import com.bank.payments.persistence.PaymentEntity;
import com.bank.payments.persistence.PaymentRepository;
import com.bank.payments.service.BusinessRuleException;
import com.bank.payments.service.IdempotencyConflictException;
import com.bank.payments.service.PaymentRecorder;
import com.bank.payments.service.PaymentService;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** La saga se prueba sin red ni base de datos: los colaboradores son dobles de prueba. */
class PaymentServiceTest {

    static final UUID OWNER = UUID.randomUUID();
    static final UUID ACCOUNT = UUID.randomUUID();
    static final String IBAN = "DE89370400440532013000";

    PaymentRepository payments = mock(PaymentRepository.class);
    IdempotencyKeyRepository keys = mock(IdempotencyKeyRepository.class);
    PaymentRecorder recorder = mock(PaymentRecorder.class);
    AccountsClient accounts = mock(AccountsClient.class);
    FraudClient fraud = mock(FraudClient.class);
    PaymentService service;

    @BeforeEach
    void setUp() {
        service = new PaymentService(payments, keys, recorder, accounts, fraud);
        when(keys.findById(any())).thenReturn(Optional.empty());
        when(fraud.check(any(), any(), any(), any(), any())).thenReturn(new FraudClient.Verdict(true, ""));
        when(recorder.recordExecuted(any(), any(), any(), any())).thenAnswer(i -> i.getArgument(0));
        when(recorder.recordRejected(any(), any(), any(), any(), any())).thenAnswer(i -> i.getArgument(0));
    }

    PaymentService.NewPayment request(String amount) {
        return new PaymentService.NewPayment(ACCOUNT, IBAN, new BigDecimal(amount), "EUR", "alquiler");
    }

    @Test
    void happyPathHoldsFundsAndRecordsExecuted() {
        UUID hold = UUID.randomUUID();
        when(accounts.createHold(any(), any(), any(), any(), any())).thenReturn(hold);

        service.create(OWNER, "token", UUID.randomUUID(), request("50.00"));

        verify(recorder).recordExecuted(any(), eq(hold), any(), any());
        verify(recorder, never()).recordRejected(any(), any(), any(), any(), any());
        verify(accounts, never()).releaseHold(any(), any());
    }

    @Test
    void fraudRejectionNeverTouchesFunds() {
        when(fraud.check(any(), any(), any(), any(), any())).thenReturn(new FraudClient.Verdict(false, "BLOCKED_COUNTRY"));

        service.create(OWNER, "token", UUID.randomUUID(), request("50.00"));

        verify(recorder).recordRejected(any(), eq("FRAUD_SUSPECTED"), eq("BLOCKED_COUNTRY"), any(), any());
        verify(accounts, never()).createHold(any(), any(), any(), any(), any());
    }

    @Test
    void insufficientFundsRecordsRejection() {
        when(accounts.createHold(any(), any(), any(), any(), any())).thenThrow(new InsufficientFundsException());

        service.create(OWNER, "token", UUID.randomUUID(), request("50.00"));

        verify(recorder).recordRejected(any(), eq("INSUFFICIENT_FUNDS"), any(), any(), any());
        verify(recorder, never()).recordExecuted(any(), any(), any(), any());
    }

    @Test
    void failureAfterHoldReleasesTheHold() {
        UUID hold = UUID.randomUUID();
        when(accounts.createHold(any(), any(), any(), any(), any())).thenReturn(hold);
        when(recorder.recordExecuted(any(), any(), any(), any())).thenThrow(new IllegalStateException("db caída"));

        assertThatThrownBy(() -> service.create(OWNER, "token", UUID.randomUUID(), request("50.00")))
                .isInstanceOf(IllegalStateException.class);

        verify(accounts).releaseHold(ACCOUNT, hold); // compensación de la saga
    }

    @Test
    void accountOfAnotherUserIsBusinessError() {
        doThrow(new AccountNotAccessibleException()).when(accounts).assertOwnedByCaller(any(), any());

        assertThatThrownBy(() -> service.create(OWNER, "token", UUID.randomUUID(), request("50.00")))
                .isInstanceOf(BusinessRuleException.class)
                .extracting(e -> ((BusinessRuleException) e).code()).isEqualTo("DEBTOR_ACCOUNT_INVALID");
        verifyNoInteractions(fraud);
    }

    @Test
    void invalidInputIsRejectedBeforeAnyRemoteCall() {
        assertThatThrownBy(() -> service.create(OWNER, "t", UUID.randomUUID(), request("0.00")))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> service.create(OWNER, "t", UUID.randomUUID(),
                new PaymentService.NewPayment(ACCOUNT, "ES0000000000000000000000", new BigDecimal("1.00"), "EUR", null)))
                .isInstanceOf(BusinessRuleException.class);
        verifyNoInteractions(accounts, fraud);
    }

    @Test
    void sameKeyAndBodyReplaysStoredPayment() {
        UUID key = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        PaymentEntity stored = new PaymentEntity(paymentId, OWNER, ACCOUNT, IBAN, new BigDecimal("50.00"), "EUR", "alquiler");
        service.create(OWNER, "t", key, request("50.00")); // calcula el hash real
        var captured = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(recorder).recordExecuted(any(), any(), eq(key), captured.capture());

        when(keys.findById(key)).thenReturn(Optional.of(new IdempotencyKeyEntity(key, OWNER, captured.getValue(), paymentId)));
        when(payments.findById(paymentId)).thenReturn(Optional.of(stored));

        assertThat(service.create(OWNER, "t", key, request("50.00"))).isSameAs(stored);
        verify(recorder, times(1)).recordExecuted(any(), any(), any(), any()); // no se ejecuta de nuevo
    }

    @Test
    void sameKeyWithDifferentBodyIsConflict() {
        UUID key = UUID.randomUUID();
        when(keys.findById(key)).thenReturn(Optional.of(new IdempotencyKeyEntity(key, OWNER, "otro-hash", UUID.randomUUID())));
        assertThatThrownBy(() -> service.create(OWNER, "t", key, request("50.00")))
                .isInstanceOf(IdempotencyConflictException.class);
    }
}
