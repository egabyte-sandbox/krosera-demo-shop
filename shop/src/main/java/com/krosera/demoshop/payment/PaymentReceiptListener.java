package com.krosera.demoshop.payment;

import com.krosera.demoshop.logging.BusinessTx;
import com.krosera.demoshop.logging.EntryPointFields;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

/**
 * Consumer of the {@value #DESTINATION} queue (in memory, one worker): asks the provider to send the receipt of a paid
 * order. It fails only while the provider stalls (scenario 6); the payment itself has already succeeded then.
 */
@Component
public class PaymentReceiptListener {

    static final String SYSTEM = "in-memory";
    static final String DESTINATION = "payment-receipts";

    private static final Logger log = LoggerFactory.getLogger(PaymentReceiptListener.class);
    private final PaymentGatewayClient gateway;
    private final ThreadPoolExecutor queue = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(100), new ThreadPoolExecutor.DiscardOldestPolicy());

    public PaymentReceiptListener(PaymentGatewayClient gateway) {
        this.gateway = gateway;
    }

    void publish(long orderId) {
        queue.execute(() -> onMessage(orderId));
    }

    private void onMessage(long orderId) {
        MDC.put("flow", "payment");
        BusinessTx.setIfAbsent(BusinessTx.orderNo(orderId));
        EntryPointFields.messaging(SYSTEM, DESTINATION);
        try {
            gateway.sendReceipt(orderId);
            log.info("Receipt for order {} sent", orderId);
        } catch (PaymentProviderTimeoutException e) {
            log.error("Receipt for order {} was not sent", orderId, new ReceiptDeliveryException(e));
        } finally {
            MDC.clear();
        }
    }

    @PreDestroy
    void stop() {
        queue.shutdownNow();
    }
}
