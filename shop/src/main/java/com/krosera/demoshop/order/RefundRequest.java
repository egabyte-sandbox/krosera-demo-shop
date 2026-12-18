package com.krosera.demoshop.order;

/**
 * Refund of (part of) an order. {@code refundId} identifies the refund across retries (a client that retries sends the
 * same id; without one the shop assigns it). {@code amount} is a decimal string ("120.50"); {@code installments} is the
 * number of installments the order was paid in (a partial refund is spread back over them, default 1).
 */
public record RefundRequest(String refundId, String type, String amount, Integer installments) {
}
