package com.bank.fraud;

import com.bank.fraud.v1.CheckPaymentRequest;
import com.bank.fraud.v1.CheckPaymentResponse;
import com.bank.fraud.v1.FraudServiceGrpc;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import net.devh.boot.grpc.server.service.GrpcService;

@GrpcService
public class FraudGrpcService extends FraudServiceGrpc.FraudServiceImplBase {

    private final FraudRules rules;

    public FraudGrpcService(FraudRules rules) {
        this.rules = rules;
    }

    @Override
    public void checkPayment(CheckPaymentRequest request, StreamObserver<CheckPaymentResponse> observer) {
        try {
            FraudRules.Verdict verdict = rules.evaluate(request);
            observer.onNext(CheckPaymentResponse.newBuilder()
                    .setDecision(verdict.decision())
                    .setReason(verdict.reason())
                    .build());
            observer.onCompleted();
        } catch (NumberFormatException e) {
            observer.onError(Status.INVALID_ARGUMENT.withDescription("amount no es un número válido").asException());
        }
    }
}
