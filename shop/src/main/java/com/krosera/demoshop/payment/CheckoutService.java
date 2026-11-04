package com.krosera.demoshop.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class CheckoutService {

    private static final Logger log = LoggerFactory.getLogger(CheckoutService.class);
    private final PaymentGatewayClient gateway;

    public CheckoutService(PaymentGatewayClient gateway) {
        this.gateway = gateway;
    }

    public int pay(long orderId, int amountCents, int installments) {
        int each = InstallmentCalculator.perInstallment(amountCents, installments);
        String authorization = gateway.authorize(amountCents);
        log.info("Order {} paid: {} x {} cents, authorization {}", orderId, installments, each, authorization);
        return each;
    }
}
