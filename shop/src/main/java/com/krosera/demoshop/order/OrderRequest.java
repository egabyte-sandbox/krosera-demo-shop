package com.krosera.demoshop.order;

import java.util.List;

public record OrderRequest(String customer, String address, String deliveryDate, List<Item> items) {

    public record Item(String sku, int qty) {
    }
}
