package com.krosera.demoshop.inventory;

public class OutOfStockException extends RuntimeException {

    public OutOfStockException(String sku, int requested, int available) {
        super("Not enough stock for " + sku + ": requested " + requested + ", available " + available);
    }
}
