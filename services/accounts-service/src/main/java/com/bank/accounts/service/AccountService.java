package com.bank.accounts.service;

import com.bank.accounts.persistence.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private final AccountRepository accounts;
    private final HoldRepository holds;
    private final MovementRepository movements;
    private final InboxRepository inbox;

    public AccountService(AccountRepository accounts, HoldRepository holds, MovementRepository movements,
                          InboxRepository inbox) {
        this.accounts = accounts;
        this.holds = holds;
        this.movements = movements;
        this.inbox = inbox;
    }

    public record MovementSlice(List<MovementEntity> items, String nextCursor) {
    }

    /**
     * Control de propiedad (prevención de BOLA): si la cuenta no es del usuario se responde igual que si no existiera,
     * para no revelar qué identificadores existen.
     */
    @Transactional(readOnly = true)
    public AccountEntity getOwned(UUID accountId, UUID ownerId) {
        return accounts.findById(accountId)
                .filter(a -> a.getOwnerId().equals(ownerId))
                .orElseThrow(AccountNotFoundException::new);
    }

    @Transactional(readOnly = true)
    public MovementSlice listMovements(UUID accountId, UUID ownerId, String cursor, int limit) {
        getOwned(accountId, ownerId);
        PageRequest page = PageRequest.of(0, limit + 1);
        List<MovementEntity> rows = cursor == null
                ? movements.firstPage(accountId, page)
                : movements.after(accountId, cursorTime(cursor), cursorId(cursor), page);
        if (rows.size() <= limit) {
            return new MovementSlice(rows, null);
        }
        List<MovementEntity> items = rows.subList(0, limit);
        MovementEntity last = items.get(limit - 1);
        return new MovementSlice(items, encode(last));
    }

    /** Idempotente: la misma Idempotency-Key devuelve la misma retención sin volver a bloquear fondos. */
    @Transactional
    public HoldEntity createHold(UUID accountId, UUID idempotencyKey, BigDecimal amount, String reference) {
        Optional<HoldEntity> existing = holds.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }
        AccountEntity account = accounts.findById(accountId).orElseThrow(AccountNotFoundException::new);
        if (!"ACTIVE".equals(account.getStatus()) || account.available().compareTo(amount) < 0) {
            throw new InsufficientFundsException();
        }
        account.hold(amount);
        return holds.save(new HoldEntity(accountId, amount, reference, idempotencyKey));
    }

    @Transactional
    public void releaseHold(UUID accountId, UUID holdId) {
        HoldEntity hold = holds.findById(holdId)
                .filter(h -> h.getAccountId().equals(accountId))
                .orElseThrow(AccountNotFoundException::new);
        if (hold.getStatus() != HoldEntity.Status.ACTIVE) {
            return; // liberar dos veces es inocuo (DELETE idempotente)
        }
        AccountEntity account = accounts.findById(accountId).orElseThrow(AccountNotFoundException::new);
        account.releaseHold(hold.getAmount());
        hold.setStatus(HoldEntity.Status.RELEASED);
    }

    /** Convierte la retención en cargo definitivo cuando el pago se ha ejecutado (evento PaymentExecuted). */
    @Transactional
    public void captureHold(String eventId, UUID accountId, UUID holdId, String description) {
        if (inbox.existsById(eventId)) {
            return; // evento duplicado: ya aplicado
        }
        inbox.save(new InboxEntity(eventId));
        HoldEntity hold = holds.findById(holdId).orElseThrow(AccountNotFoundException::new);
        if (hold.getStatus() != HoldEntity.Status.ACTIVE) {
            return;
        }
        AccountEntity account = accounts.findById(accountId).orElseThrow(AccountNotFoundException::new);
        account.releaseHold(hold.getAmount());
        account.debit(hold.getAmount());
        hold.setStatus(HoldEntity.Status.CAPTURED);
        movements.save(new MovementEntity(accountId, hold.getAmount(), "DEBIT", description));
    }

    private static String encode(MovementEntity m) {
        String raw = m.getBookedAt().toInstant().toString() + "|" + m.getId();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private static String[] decode(String cursor) {
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String[] parts = raw.split("\\|");
            if (parts.length != 2) {
                throw new InvalidCursorException();
            }
            return parts;
        } catch (IllegalArgumentException e) {
            throw new InvalidCursorException();
        }
    }

    private static OffsetDateTime cursorTime(String cursor) {
        try {
            return OffsetDateTime.parse(decode(cursor)[0]);
        } catch (java.time.format.DateTimeParseException e) {
            throw new InvalidCursorException();
        }
    }

    private static UUID cursorId(String cursor) {
        try {
            return UUID.fromString(decode(cursor)[1]);
        } catch (IllegalArgumentException e) {
            throw new InvalidCursorException();
        }
    }
}
