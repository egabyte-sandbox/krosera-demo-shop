package com.krosera.demoshop.inventory;

public class OversoldException extends RuntimeException {

    OversoldException(String sku, int reserved, int stock) {
        super("Stock audit failed for " + sku + ": " + reserved + " units reserved, only " + stock + " in stock");
    }
}
