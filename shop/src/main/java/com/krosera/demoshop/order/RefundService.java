package com.krosera.demoshop.order;

import com.krosera.demoshop.logging.BusinessTx;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Refunds (EGMS-1954 scenario, off by default: no traffic reaches it unless the refund scenario or the counted driver
 * sends some). Every record of a refund carries {@code refund_id} and {@code refund_type} (partial | full); the one
 * completion record also carries {@code refund_status=completed}. A refund left waiting for the provider has no
 * completion record. A retry with the same refund id after completion is answered without a second completion.
 */
@Service
public class RefundService {

    public static final String REFUND_ID = "refund_id";
    public static final String REFUND_TYPE = "refund_type";
    public static final String REFUND_STATUS = "refund_status";

    /** Demo-only outcome steering for the counted driver: provider declines (fail) or never confirms (stall). */
    public enum Outcome { NORMAL, FAIL, STALL }

    public record Result(HttpStatus status, Map<String, Object> body) {
    }

    private static final Logger log = LoggerFactory.getLogger(RefundService.class);
    private static final int COMPLETED_KEPT = 50_000;

    private final Set<String> completed = Collections.synchronizedSet(Collections.newSetFromMap(
            new LinkedHashMap<String, Boolean>(1024, 0.75f, false) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                    return size() > COMPLETED_KEPT;
                }
            }));

    public Result refund(long orderId, RefundRequest request, Outcome outcome) {
        String type = request.type() == null ? "" : request.type().trim().toLowerCase();
        if (!type.equals("partial") && !type.equals("full")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "type must be partial or full");
        }
        String refundId = request.refundId();
        if (refundId == null || refundId.isBlank()) {
            refundId = "RF-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        } else if (!BusinessTx.isValid(refundId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "refundId must match [A-Za-z0-9_-]{1,64}");
        }
        BigDecimal amount = parseAmount(request.amount());
        int installments = request.installments() == null ? 1 : request.installments();
        if (installments < 1 || installments > 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "installments must be 1..12");
        }
        BusinessTx.setIfAbsent(BusinessTx.orderNo(orderId));
        // RequestLogFilter clears the MDC after the request, so the error handler and the access line see these too.
        MDC.put(REFUND_ID, refundId);
        MDC.put(REFUND_TYPE, type);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("refundId", refundId);
        body.put("orderId", orderId);
        body.put("type", type);
        body.put("amount", amount.toPlainString());
        if (completed.contains(refundId)) {
            log.info("Refund {} already completed; retry answered without a new refund", refundId);
            body.put("status", "completed");
            body.put("replayed", true);
            return new Result(HttpStatus.OK, body);
        }
        log.info("Refund {} requested: {} refund of {} on order {} ({} installment(s))", refundId, type,
                amount.toPlainString(), orderId, installments);
        if (type.equals("partial")) {
            List<BigDecimal> parts = RefundSplitter.split(amount, installments);
            log.info("Refund {} spread over {} installment(s) of {}", refundId, parts.size(), parts.get(0).toPlainString());
            body.put("installments", parts.stream().map(BigDecimal::toPlainString).toList());
        }
        if (outcome == Outcome.FAIL) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "refund provider declined refund " + refundId);
        }
        if (outcome == Outcome.STALL) {
            log.info("Refund {} sent to the provider, waiting for confirmation", refundId);
            body.put("status", "pending");
            return new Result(HttpStatus.ACCEPTED, body);
        }
        completed.add(refundId);
        try (MDC.MDCCloseable ignored = MDC.putCloseable(REFUND_STATUS, "completed")) {
            log.info("Refund {} completed: {} refund of {} on order {}", refundId, type, amount.toPlainString(), orderId);
        }
        body.put("status", "completed");
        return new Result(HttpStatus.OK, body);
    }

    private static BigDecimal parseAmount(String raw) {
        try {
            BigDecimal amount = new BigDecimal(raw.trim());
            if (amount.signum() <= 0 || amount.scale() > 2) {
                throw new NumberFormatException();
            }
            return amount;
        } catch (RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "amount must be a positive decimal with at most 2 digits");
        }
    }
}
