package com.bank.payments.service;

import com.bank.payments.client.AccountNotAccessibleException;
import com.bank.payments.client.AccountsClient;
import com.bank.payments.client.FraudClient;
import com.bank.payments.client.InsufficientFundsException;
import com.bank.payments.persistence.IdempotencyKeyEntity;
import com.bank.payments.persistence.IdempotencyKeyRepository;
import com.bank.payments.persistence.PaymentEntity;
import com.bank.payments.persistence.PaymentRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * Saga de orquestación de un pago (paso a paso, con compensación):
 *   1. comprobar que la cuenta de origen es del usuario      (accounts-service, REST, token del usuario)
 *   2. antifraude                                            (fraud-service, gRPC)
 *   3. retener fondos                                        (accounts-service, REST, token de servicio)
 *   4. guardar pago + evento PaymentExecuted (outbox)        (una transacción local)
 * Si el paso 4 falla después de retener, se compensa liberando la retención. Si antifraude o saldo rechazan,
 * se guarda el pago como REJECTED y se emite PaymentRejected.
 * Este método NO es transaccional a propósito: no se mantiene una transacción de base de datos abierta
 * mientras se espera a otros servicios.
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    public record NewPayment(UUID debtorAccountId, String creditorIban, BigDecimal amount, String currency,
                             String reference) {
    }

    public record PaymentSlice(List<PaymentEntity> items, String nextCursor) {
    }

    private final PaymentRepository payments;
    private final IdempotencyKeyRepository keys;
    private final PaymentRecorder recorder;
    private final AccountsClient accounts;
    private final FraudClient fraud;

    public PaymentService(PaymentRepository payments, IdempotencyKeyRepository keys, PaymentRecorder recorder,
                          AccountsClient accounts, FraudClient fraud) {
        this.payments = payments;
        this.keys = keys;
        this.recorder = recorder;
        this.accounts = accounts;
        this.fraud = fraud;
    }

    public PaymentEntity create(UUID ownerId, String userToken, UUID idempotencyKey, NewPayment request) {
        String hash = hash(request);
        Optional<IdempotencyKeyEntity> previous = keys.findById(idempotencyKey);
        if (previous.isPresent()) {
            return replay(previous.get(), ownerId, hash);
        }
        validate(request);

        // El identificador del pago se deriva de la clave: un reintento reutiliza el mismo pago y la misma retención.
        UUID paymentId = UUID.nameUUIDFromBytes(("payment:" + idempotencyKey).getBytes(StandardCharsets.UTF_8));
        PaymentEntity payment = new PaymentEntity(paymentId, ownerId, request.debtorAccountId(),
                request.creditorIban(), request.amount(), request.currency(), request.reference());

        try {
            accounts.assertOwnedByCaller(request.debtorAccountId(), userToken);
        } catch (AccountNotAccessibleException e) {
            throw new BusinessRuleException("DEBTOR_ACCOUNT_INVALID", "La cuenta de origen no existe o no es tuya.");
        }

        FraudClient.Verdict verdict = fraud.check(paymentId, request.debtorAccountId(), request.creditorIban(),
                request.amount(), request.currency());
        if (!verdict.approved()) {
            return persistOrReplay(idempotencyKey, ownerId, hash,
                    () -> recorder.recordRejected(payment, "FRAUD_SUSPECTED", verdict.reason(), idempotencyKey, hash));
        }

        UUID holdId;
        try {
            holdId = accounts.createHold(request.debtorAccountId(), paymentId, request.amount(), request.currency(),
                    "payment:" + paymentId);
        } catch (InsufficientFundsException e) {
            return persistOrReplay(idempotencyKey, ownerId, hash, () -> recorder.recordRejected(payment,
                    "INSUFFICIENT_FUNDS", "El saldo disponible no cubre el pago.", idempotencyKey, hash));
        }

        try {
            return persistOrReplay(idempotencyKey, ownerId, hash,
                    () -> recorder.recordExecuted(payment, holdId, idempotencyKey, hash));
        } catch (RuntimeException e) {
            compensate(request.debtorAccountId(), holdId);
            throw e;
        }
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public PaymentEntity get(UUID paymentId, UUID ownerId) {
        return payments.findById(paymentId).filter(p -> p.getOwnerId().equals(ownerId))
                .orElseThrow(PaymentNotFoundException::new);
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public PaymentSlice list(UUID ownerId, String cursor, int limit, PaymentEntity.Status status) {
        PageRequest page = PageRequest.of(0, limit + 1);
        List<PaymentEntity> rows;
        if (cursor == null) {
            rows = payments.firstPage(ownerId, status, page);
        } else {
            String[] parts = decode(cursor);
            try {
                rows = payments.after(ownerId, status, OffsetDateTime.parse(parts[0]), UUID.fromString(parts[1]), page);
            } catch (RuntimeException e) {
                throw new InvalidCursorException();
            }
        }
        if (rows.size() <= limit) {
            return new PaymentSlice(rows, null);
        }
        List<PaymentEntity> items = rows.subList(0, limit);
        PaymentEntity last = items.get(limit - 1);
        String raw = last.getCreatedAt().toInstant() + "|" + last.getId();
        return new PaymentSlice(items, Base64.getUrlEncoder().withoutPadding()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8)));
    }

    private void validate(NewPayment request) {
        if (request.amount().signum() <= 0) {
            throw new BusinessRuleException("INVALID_AMOUNT", "El importe debe ser mayor que cero.");
        }
        if (!"EUR".equals(request.currency())) {
            throw new BusinessRuleException("UNSUPPORTED_CURRENCY", "Solo se admiten pagos en EUR.");
        }
        if (!IbanValidator.isValid(request.creditorIban())) {
            throw new BusinessRuleException("INVALID_CREDITOR_IBAN", "El IBAN del beneficiario no es válido.");
        }
    }

    private PaymentEntity replay(IdempotencyKeyEntity previous, UUID ownerId, String hash) {
        if (!previous.getOwnerId().equals(ownerId) || !previous.getRequestHash().equals(hash)) {
            throw new IdempotencyConflictException();
        }
        return payments.findById(previous.getPaymentId()).orElseThrow(PaymentNotFoundException::new);
    }

    /** Dos peticiones simultáneas con la misma clave: gana la primera y la segunda devuelve su resultado. */
    private PaymentEntity persistOrReplay(UUID key, UUID ownerId, String hash,
                                          java.util.function.Supplier<PaymentEntity> action) {
        try {
            return action.get();
        } catch (DataIntegrityViolationException e) {
            return keys.findById(key).map(k -> replay(k, ownerId, hash)).orElseThrow(() -> e);
        }
    }

    private void compensate(UUID accountId, UUID holdId) {
        try {
            accounts.releaseHold(accountId, holdId);
            log.warn("Compensación aplicada: retención {} liberada", holdId);
        } catch (RuntimeException e) {
            // Si ni siquiera se puede liberar, queda registrado para conciliación manual/automática.
            log.error("No se pudo liberar la retención {} de la cuenta {}: requiere conciliación", holdId, accountId, e);
        }
    }

    private static String[] decode(String cursor) {
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\|");
            if (parts.length != 2) {
                throw new InvalidCursorException();
            }
            return parts;
        } catch (IllegalArgumentException e) {
            throw new InvalidCursorException();
        }
    }

    static String hash(NewPayment r) {
        try {
            String canonical = r.debtorAccountId() + "|" + r.creditorIban() + "|" + r.amount().toPlainString() + "|"
                    + r.currency() + "|" + (r.reference() == null ? "" : r.reference());
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
