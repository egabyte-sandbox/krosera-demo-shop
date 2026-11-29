package com.krosera.demoshop.payment;

import com.krosera.demoshop.logging.BusinessTx;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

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
        if (request.installments() < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "installments must be at least 1");
        }
        return Map.of("installmentCents", checkout.pay(request.orderId(), request.amountCents(), request.installments()));
    }
}
