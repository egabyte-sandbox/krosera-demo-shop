package com.krosera.demoshop.payment;

import com.krosera.demoshop.logging.BusinessTx;
import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/checkout")
public class CheckoutController {

    public record CheckoutRequest(long orderId, int amountCents, int installments) {
    }

    private final CheckoutService checkout;

    public CheckoutController(CheckoutService checkout) {
        this.checkout = checkout;
    }

    @PostMapping
    public Map<String, Integer> pay(@RequestBody CheckoutRequest request) {
        BusinessTx.setIfAbsent(BusinessTx.orderNo(request.orderId()));
        return Map.of("installmentCents", checkout.pay(request.orderId(), request.amountCents(), request.installments()));
    }
}
