package com.bank.payments.client;

public class DownstreamUnavailableException extends RuntimeException {
    public DownstreamUnavailableException(String service, Throwable cause) {
        super("Servicio no disponible: " + service, cause);
    }
}
