package com.krosera.demoshop.payment;

public class ReceiptDeliveryException extends RuntimeException {

    ReceiptDeliveryException(Throwable cause) {
        super("Payment receipt could not be sent", cause);
    }
}
