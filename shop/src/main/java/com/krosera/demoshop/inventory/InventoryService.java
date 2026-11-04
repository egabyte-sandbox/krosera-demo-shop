package com.krosera.demoshop.inventory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class InventoryService {

    private static final Logger log = LoggerFactory.getLogger(InventoryService.class);
    private final StockRepository repository;

    public InventoryService(StockRepository repository) {
        this.repository = repository;
    }

    public int reserve(String sku, int qty) {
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

    public void restock(String sku, int qty) {
        repository.restock(sku, qty);
        log.info("Restocked {} to {}", sku, qty);
    }
}
