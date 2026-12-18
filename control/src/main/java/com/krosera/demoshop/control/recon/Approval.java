package com.krosera.demoshop.control.recon;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Synthetic stand-in for a binding approval (the customer's signed order form): what was agreed for one business
 * transaction before the order request was prepared. Written once, never changed (one approval version).
 */
public record Approval(String txId, String sku, int qty, long unitPriceKurus, String currency, Instant approvedAt) {

    Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("txId", txId);
        json.put("sku", sku);
        json.put("qty", qty);
        json.put("unitPriceKurus", unitPriceKurus);
        json.put("currency", currency);
        json.put("approvedAt", approvedAt.toString());
        json.put("version", 1);
        return json;
    }
}
