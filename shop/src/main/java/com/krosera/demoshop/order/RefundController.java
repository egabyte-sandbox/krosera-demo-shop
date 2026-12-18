package com.krosera.demoshop.order;

import java.util.Locale;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
public class RefundController {

    /** Demo-only header of the counted driver: {@code fail} (provider declines) or {@code stall} (never confirmed). */
    public static final String OUTCOME_HEADER = "X-Demo-Refund-Outcome";

    private final RefundService refunds;

    public RefundController(RefundService refunds) {
        this.refunds = refunds;
    }

    @PostMapping("/{id}/refund")
    public ResponseEntity<Map<String, Object>> refund(@PathVariable long id, @RequestBody RefundRequest request,
            @RequestHeader(name = OUTCOME_HEADER, required = false) String outcome) {
        RefundService.Outcome steer = switch (outcome == null ? "" : outcome.trim().toLowerCase(Locale.ROOT)) {
            case "fail" -> RefundService.Outcome.FAIL;
            case "stall" -> RefundService.Outcome.STALL;
            default -> RefundService.Outcome.NORMAL;
        };
        RefundService.Result result = refunds.refund(id, request, steer);
        return ResponseEntity.status(result.status()).body(result.body());
    }
}
