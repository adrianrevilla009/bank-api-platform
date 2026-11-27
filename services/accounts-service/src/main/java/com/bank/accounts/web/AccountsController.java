package com.bank.accounts.web;

import com.bank.accounts.api.AccountsApi;
import com.bank.accounts.api.model.*;
import com.bank.accounts.persistence.AccountEntity;
import com.bank.accounts.persistence.HoldEntity;
import com.bank.accounts.persistence.MovementEntity;
import com.bank.accounts.service.AccountService;
import com.bank.common.web.CurrentUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** Implementa la interfaz generada desde accounts-api.v1.yaml: si el contrato cambia, esto deja de compilar. */
@RestController
public class AccountsController implements AccountsApi {

    private final AccountService service;

    public AccountsController(AccountService service) {
        this.service = service;
    }

    @Override
    public ResponseEntity<Account> getAccount(UUID accountId) {
        return ResponseEntity.ok(toApi(service.getOwned(accountId, CurrentUser.subject())));
    }

    @Override
    public ResponseEntity<MovementPage> listMovements(UUID accountId, String cursor, Integer limit) {
        AccountService.MovementSlice slice = service.listMovements(accountId, CurrentUser.subject(), cursor, limit);
        MovementPage page = new MovementPage();
        slice.items().forEach(m -> page.addItemsItem(toApi(m)));
        page.setNextCursor(slice.nextCursor());
        return ResponseEntity.ok(page);
    }

    @Override
    public ResponseEntity<Hold> createHold(UUID accountId, UUID idempotencyKey, CreateHoldRequest request) {
        HoldEntity hold = service.createHold(accountId, idempotencyKey,
                new BigDecimal(request.getAmount().getAmount()), request.getReference());
        Hold body = new Hold(hold.getId(), accountId, request.getAmount(), hold.getReference());
        return ResponseEntity.created(URI.create("/v1/accounts/" + accountId + "/holds/" + hold.getId())).body(body);
    }

    @Override
    public ResponseEntity<Void> releaseHold(UUID accountId, UUID holdId) {
        service.releaseHold(accountId, holdId);
        return ResponseEntity.noContent().build();
    }

    static Money money(BigDecimal value, String currency) {
        return new Money(value.setScale(2, RoundingMode.HALF_EVEN).toPlainString(), currency);
    }

    private static Account toApi(AccountEntity a) {
        return new Account(a.getId(), a.getIban(), Account.StatusEnum.fromValue(a.getStatus()),
                money(a.getBalance(), a.getCurrency()), money(a.available(), a.getCurrency()));
    }

    private static Movement toApi(MovementEntity m) {
        Movement movement = new Movement(m.getId(), m.getBookedAt().withOffsetSameInstant(ZoneOffset.UTC),
                money(m.getAmount(), "EUR"), Movement.DirectionEnum.fromValue(m.getDirection()));
        movement.setDescription(m.getDescription());
        return movement;
    }
}
