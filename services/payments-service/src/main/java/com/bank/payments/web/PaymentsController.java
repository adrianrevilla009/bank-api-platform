package com.bank.payments.web;

import com.bank.common.web.CurrentUser;
import com.bank.payments.api.PaymentsApi;
import com.bank.payments.api.model.*;
import com.bank.payments.persistence.PaymentEntity;
import com.bank.payments.service.PaymentService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** Implementa la interfaz generada desde payments-api.v1.yaml. */
@RestController
public class PaymentsController implements PaymentsApi {

    private static final String SUNSET = "Wed, 30 Jun 2027 00:00:00 GMT"; // x-sunset del contrato

    private final PaymentService service;

    public PaymentsController(PaymentService service) {
        this.service = service;
    }

    @Override
    public ResponseEntity<Payment> createPayment(UUID idempotencyKey, CreatePaymentRequest request) {
        PaymentEntity payment = service.create(CurrentUser.subject(), CurrentUser.token(), idempotencyKey,
                new PaymentService.NewPayment(request.getDebtorAccountId(), request.getCreditorIban(),
                        new BigDecimal(request.getAmount().getAmount()), request.getAmount().getCurrency(),
                        request.getReference()));
        return ResponseEntity.created(URI.create("/v1/payments/" + payment.getId())).body(toApi(payment));
    }

    @Override
    public ResponseEntity<Payment> getPayment(UUID paymentId) {
        return ResponseEntity.ok(toApi(service.get(paymentId, CurrentUser.subject())));
    }

    /** Operación obsoleta: sigue funcionando hasta la fecha de retirada y avisa con cabeceras estándar. */
    @Override
    public ResponseEntity<PaymentStatusResponse> getPaymentStatus(UUID paymentId) {
        PaymentEntity payment = service.get(paymentId, CurrentUser.subject());
        return ResponseEntity.ok()
                .header("Deprecation", "true")
                .header("Sunset", SUNSET)
                .header(HttpHeaders.LINK, "</v1/payments/" + paymentId + ">; rel=\"successor-version\"")
                .body(new PaymentStatusResponse(payment.getId(), PaymentStatus.fromValue(payment.getStatus().name())));
    }

    @Override
    public ResponseEntity<PaymentPage> listPayments(String cursor, Integer limit, PaymentStatus status) {
        PaymentEntity.Status filter = status == null ? null : PaymentEntity.Status.valueOf(status.getValue());
        PaymentService.PaymentSlice slice = service.list(CurrentUser.subject(), cursor, limit, filter);
        PaymentPage page = new PaymentPage();
        slice.items().forEach(p -> page.addItemsItem(toApi(p)));
        page.setNextCursor(slice.nextCursor());
        return ResponseEntity.ok(page);
    }

    private static Payment toApi(PaymentEntity p) {
        Payment payment = new Payment(p.getId(), p.getDebtorAccountId(), p.getCreditorIban(),
                new Money(p.getAmount().setScale(2, RoundingMode.HALF_EVEN).toPlainString(), p.getCurrency()),
                PaymentStatus.fromValue(p.getStatus().name()), p.getCreatedAt().withOffsetSameInstant(ZoneOffset.UTC));
        payment.setReference(p.getReference());
        payment.setRejectionCode(p.getRejectionCode());
        return payment;
    }
}
