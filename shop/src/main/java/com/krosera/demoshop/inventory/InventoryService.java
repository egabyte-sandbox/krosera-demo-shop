package com.krosera.demoshop.inventory;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class InventoryService {

    private static final Logger log = LoggerFactory.getLogger(InventoryService.class);
    private final StockRepository repository;
    private final ConcurrentMap<String, Object> locks = new ConcurrentHashMap<>();

    public InventoryService(StockRepository repository) {
        this.repository = repository;
    }

    public int reserve(String sku, int qty) {
        synchronized (lockFor(sku)) {
            int available = repository.read(sku);
            if (available < qty) {
                throw new OutOfStockException(sku, qty, available);
            }
            repository.write(sku, available - qty);
            repository.recordReservation(sku, qty);
            int reserved = repository.reservedTotal(sku);
            if (reserved > repository.initialStock(sku)) {
                throw new OversoldException(sku, reserved, repository.initialStock(sku));
            }
            log.info("Reserved {} x {}, {} left", qty, sku, available - qty);
            return available - qty;
        }
    }

    public void restock(String sku, int qty) {
        synchronized (lockFor(sku)) {
            repository.restock(sku, qty);
        }
        log.info("Restocked {} to {}", sku, qty);
    }

    private Object lockFor(String sku) {
        return locks.computeIfAbsent(sku, s -> new Object());
    }
}
