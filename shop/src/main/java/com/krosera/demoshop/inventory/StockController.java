package com.krosera.demoshop.inventory;

import java.util.Map;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/stock")
public class StockController {

    public record ReserveRequest(String sku, int qty) {
    }

    public record RestockRequest(int qty) {
    }

    private final InventoryService inventory;

    public StockController(InventoryService inventory) {
        this.inventory = inventory;
    }

    @PostMapping("/reserve")
    public Map<String, Integer> reserve(@RequestBody ReserveRequest request) {
        return Map.of("left", inventory.reserve(request.sku(), request.qty()));
    }

    @PostMapping("/{sku}/restock")
    public Map<String, Integer> restock(@PathVariable String sku, @RequestBody RestockRequest request) {
        inventory.restock(sku, request.qty());
        return Map.of("stock", request.qty());
    }
}
