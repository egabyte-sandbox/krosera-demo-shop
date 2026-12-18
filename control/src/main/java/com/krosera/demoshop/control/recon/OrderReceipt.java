package com.krosera.demoshop.control.recon;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What the driver took from the shop's answer to {@code POST /api/orders} for one business transaction. On HTTP 201
 * {@code orderId}, {@code sku}, {@code qty} and {@code deliveryDate} come from the response body (the item of the
 * ordered product), not from the request. Otherwise they are null and {@code error} says why.
 */
public record OrderReceipt(String txId, int httpStatus, int attempts, Long orderId, String sku, Integer qty,
                           String deliveryDate, Instant receivedAt, String error) {

    boolean created() {
        return httpStatus == 201 && qty != null;
    }

    Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("txId", txId);
        json.put("httpStatus", httpStatus);
        json.put("attempts", attempts);
        json.put("orderId", orderId);
        json.put("sku", sku);
        json.put("qty", qty);
        json.put("deliveryDate", deliveryDate);
        json.put("receivedAt", receivedAt.toString());
        if (error != null) {
            json.put("error", error);
        }
        return json;
    }
}
