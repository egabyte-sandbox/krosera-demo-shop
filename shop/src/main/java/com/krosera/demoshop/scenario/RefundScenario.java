package com.krosera.demoshop.scenario;

import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Partial refund scenario (EGMS-1954), separate from the eight-bug catalog and off by default. When on, the traffic
 * generator also sends refunds (POST /api/orders/{id}/refund), some of them partial refunds whose amount cannot be
 * spread evenly over the installments (the error path of the scenario).
 */
@RestController
@RequestMapping("/demo/api/refund-scenario")
public class RefundScenario {

    private final AtomicBoolean active;

    public RefundScenario(@Value("${demo.refunds.traffic:false}") boolean initial) {
        this.active = new AtomicBoolean(initial);
    }

    public boolean isActive() {
        return active.get();
    }

    @GetMapping
    public Map<String, Object> state() {
        return Map.of("active", active.get());
    }

    @PutMapping
    public Map<String, Object> set(@RequestParam boolean active) {
        this.active.set(active);
        return state();
    }
}
