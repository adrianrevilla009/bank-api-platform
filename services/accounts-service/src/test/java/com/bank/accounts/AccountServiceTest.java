package com.bank.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.bank.accounts.persistence.*;
import com.bank.accounts.service.AccountNotFoundException;
import com.bank.accounts.service.AccountService;
import com.bank.accounts.service.InsufficientFundsException;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccountServiceTest {

    private final AccountRepository accounts = mock(AccountRepository.class);
    private final HoldRepository holds = mock(HoldRepository.class);
    private final MovementRepository movements = mock(MovementRepository.class);
    private final InboxRepository inbox = mock(InboxRepository.class);
    private final AccountService service = new AccountService(accounts, holds, movements, inbox);

    private AccountEntity account(UUID id, UUID owner, String balance, String status) throws Exception {
        var ctor = AccountEntity.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        AccountEntity a = ctor.newInstance();
        set(a, "id", id);
        set(a, "ownerId", owner);
        set(a, "iban", "ES9121000418450200051332");
        set(a, "status", status);
        set(a, "currency", "EUR");
        set(a, "balance", new BigDecimal(balance));
        set(a, "held", BigDecimal.ZERO);
        return a;
    }

    private static void set(Object target, String field, Object value) throws Exception {
        var f = target.getClass().getDeclaredField(field);
        f.setAccessible(true);
        f.set(target, value);
    }

    @Test
    void otherUsersAccountLooksLikeItDoesNotExist() throws Exception {
        UUID id = UUID.randomUUID();
        when(accounts.findById(id)).thenReturn(Optional.of(account(id, UUID.randomUUID(), "100.00", "ACTIVE")));
        assertThatThrownBy(() -> service.getOwned(id, UUID.randomUUID()))
                .isInstanceOf(AccountNotFoundException.class);
    }

    @Test
    void holdReducesAvailableBalance() throws Exception {
        UUID id = UUID.randomUUID();
        AccountEntity a = account(id, UUID.randomUUID(), "100.00", "ACTIVE");
        when(holds.findByIdempotencyKey(any())).thenReturn(Optional.empty());
        when(accounts.findById(id)).thenReturn(Optional.of(a));
        when(holds.save(any())).thenAnswer(i -> i.getArgument(0));
        service.createHold(id, UUID.randomUUID(), new BigDecimal("40.00"), "ref");
        assertThat(a.available()).isEqualByComparingTo("60.00");
    }

    @Test
    void holdAboveAvailableIsRejected() throws Exception {
        UUID id = UUID.randomUUID();
        when(holds.findByIdempotencyKey(any())).thenReturn(Optional.empty());
        when(accounts.findById(id)).thenReturn(Optional.of(account(id, UUID.randomUUID(), "10.00", "ACTIVE")));
        assertThatThrownBy(() -> service.createHold(id, UUID.randomUUID(), new BigDecimal("10.01"), "ref"))
                .isInstanceOf(InsufficientFundsException.class);
    }

    @Test
    void sameIdempotencyKeyReturnsSameHoldWithoutBlockingMoreFunds() throws Exception {
        UUID id = UUID.randomUUID();
        UUID key = UUID.randomUUID();
        HoldEntity existing = new HoldEntity(id, new BigDecimal("5.00"), "ref", key);
        when(holds.findByIdempotencyKey(key)).thenReturn(Optional.of(existing));
        assertThat(service.createHold(id, key, new BigDecimal("5.00"), "ref")).isSameAs(existing);
        verify(accounts, never()).findById(any());
    }

    @Test
    void duplicatedEventIsAppliedOnlyOnce() {
        when(inbox.existsById("evt-1")).thenReturn(true);
        service.captureHold("evt-1", UUID.randomUUID(), UUID.randomUUID(), "Pago");
        verifyNoInteractions(holds, movements);
    }
}
