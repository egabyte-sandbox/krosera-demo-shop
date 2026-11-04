package com.krosera.demoshop.payment;

public class PaymentProviderTimeoutException extends RuntimeException {

    PaymentProviderTimeoutException(String message, Throwable cause) {
        super(message, cause);
    }
}
