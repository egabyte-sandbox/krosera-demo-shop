package com.krosera.demoshop.inventory;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Component;

/** In-memory stand-in for the stock tables; every call pays a small simulated database round trip. */
@Component
public class StockRepository {

    static final String LIMITED_SKU = "SKU-LTD";
    private static final int BULK_STOCK = 1_000_000;

    private final ConcurrentMap<String, Integer> stock = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Integer> initial = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, List<Integer>> reservations = new ConcurrentHashMap<>();

    public StockRepository() {
        restock(LIMITED_SKU, 5);
    }

    int read(String sku) {
        roundTrip();
        return stock.computeIfAbsent(sku, s -> BULK_STOCK);
    }

    void write(String sku, int quantity) {
        roundTrip();
        stock.put(sku, quantity);
    }

    void recordReservation(String sku, int qty) {
        if (!initial.containsKey(sku)) {
            return;
        }
        reservations.computeIfAbsent(sku, s -> new CopyOnWriteArrayList<>()).add(qty);
    }

    int reservedTotal(String sku) {
        return reservations.getOrDefault(sku, List.of()).stream().mapToInt(Integer::intValue).sum();
    }

    int initialStock(String sku) {
        return initial.getOrDefault(sku, BULK_STOCK);
    }

    public void restock(String sku, int quantity) {
        initial.put(sku, quantity);
        stock.put(sku, quantity);
        reservations.remove(sku);
    }

    private static void roundTrip() {
        try {
            Thread.sleep(3);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
