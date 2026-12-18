package com.krosera.demoshop.traffic;

import com.krosera.demoshop.logging.BusinessTx;
import com.krosera.demoshop.scenario.RefundScenario;
import com.krosera.demoshop.scenario.ScenarioFlags;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Keeps the logs alive with ordinary traffic. Active bug scenarios add requests that hit the bug on top of it,
 * at a realistic share, so clustering and noise filtering stay visible.
 */
@Component
@ConditionalOnProperty(name = "demo.traffic.enabled", havingValue = "true", matchIfMissing = true)
public class TrafficGenerator {

    private static final Logger log = LoggerFactory.getLogger(TrafficGenerator.class);
    private static final List<String> TERMS = List.of("lamp", "chair", "notebook", "bottle", "poster", "rug", "clock");
    private static final String GOOD_ADDRESS = "12 Market Street, Springfield";

    private final ScenarioFlags flags;
    private final RefundScenario refunds;
    private final ShopClient shop;
    private final double ratePerSecond;
    private final double errorShare;
    private final AtomicLong txSeq = new AtomicLong(100_000);
    private final Map<Integer, Deque<Long>> failedTx = new ConcurrentHashMap<>();
    private final ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor();
    private final ExecutorService workers = Executors.newFixedThreadPool(48);

    public TrafficGenerator(ScenarioFlags flags, RefundScenario refunds, @Value("${demo.traffic.base-url}") String baseUrl,
            @Value("${demo.traffic.rate-per-second:4}") double ratePerSecond,
            @Value("${demo.traffic.error-share:0.06}") double errorShare) {
        this.flags = flags;
        this.refunds = refunds;
        this.shop = new ShopClient(baseUrl);
        this.ratePerSecond = ratePerSecond;
        this.errorShare = errorShare;
    }

    @EventListener(ApplicationReadyEvent.class)
    void start() {
        log.info("Traffic generator started: {} normal requests/s, bug share {}", ratePerSecond, errorShare);
        if (ratePerSecond <= 0) {
            return;
        }
        long periodMs = Math.max(1L, Math.round(1_000d / ratePerSecond));
        ticker.scheduleAtFixedRate(this::tick, 2_000, periodMs, TimeUnit.MILLISECONDS);
        ticker.scheduleAtFixedRate(this::bursts, 5_000, 10_000, TimeUnit.MILLISECONDS);
    }

    @jakarta.annotation.PreDestroy
    void stop() {
        ticker.shutdownNow();
        workers.shutdownNow();
    }

    private void tick() {
        try {
            workers.submit(this::normalRequest);
            if (refunds.isActive() && ThreadLocalRandom.current().nextDouble() < REFUND_SHARE) {
                workers.submit(this::refundRequest);
            }
            for (int bug : flags.activeBugs()) {
                if (ThreadLocalRandom.current().nextDouble() < errorShare) {
                    workers.submit(() -> triggerRequest(bug));
                }
            }
        } catch (RuntimeException e) {
            // generator is shutting down
        }
    }

    private void bursts() {
        try {
            if (flags.isActive(4)) {
                for (int i = 0; i < 26; i++) {
                    workers.submit(() -> shop.search("mug"));
                }
            }
            if (flags.isActive(5)) {
                workers.submit(() -> {
                    shop.restock("SKU-LTD", 5);
                    for (int i = 0; i < 8; i++) {
                        workers.submit(() -> shop.reserve("SKU-LTD", 1));
                    }
                });
            }
        } catch (RuntimeException e) {
            // generator is shutting down
        }
    }

    private void normalRequest() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int roll = random.nextInt(100);
        if (roll < 30) {
            shop.listProducts(random.nextInt(3), 15);
        } else if (roll < 45) {
            shop.search(TERMS.get(random.nextInt(TERMS.size())));
        } else if (roll < 60) {
            shop.login("user-" + random.nextInt(500));
        } else if (roll < 75) {
            shop.order(BusinessTx.orderNo(txSeq.incrementAndGet()), GOOD_ADDRESS, "%02d/%02d/2026".formatted(random.nextInt(1, 13), random.nextInt(1, 13)),
                    "SKU-%03d".formatted(random.nextInt(1, 46)));
        } else if (roll < 85) {
            shop.checkout(txSeq.incrementAndGet(), random.nextInt(1_500, 40_000), random.nextInt(1, 7));
        } else if (roll < 90) {
            shop.register("APP-" + txSeq.incrementAndGet(), "new-user-" + random.nextInt(10_000), LocalDate.now().minusYears(random.nextInt(18, 80)));
        } else {
            shop.reserve("SKU-%03d".formatted(random.nextInt(1, 46)), 1);
        }
    }

    /**
     * One request that hits the given bug. Scenarios 4 and 5 are driven by {@link #bursts()}. Bugs that fail a
     * business transaction (1, 2, 6, 7, 8) work on a transaction number: a failed one is retried later with the
     * same number (repeated errors, one business transaction), and some retries send corrected input and succeed.
     */
    private void triggerRequest(int bug) {
        switch (bug) {
            case 1 -> withRetry(bug, (n, fixed) ->
                    shop.order(BusinessTx.orderNo(n), fixed ? GOOD_ADDRESS : null, "05/11/2026", "SKU-007"));
            case 2 -> withRetry(bug, (n, fixed) ->
                    shop.order(BusinessTx.orderNo(n), GOOD_ADDRESS, fixed ? "12/05/2026" : "25/12/2026", "SKU-008"));
            case 3 -> shop.listProducts(4, 10);
            case 6 -> withRetry(bug, (n, fixed) -> {
                for (int i = 0; i < 3; i++) {
                    shop.checkout(n, 12_900, 3);
                }
            });
            case 7 -> withRetry(bug, (n, fixed) -> shop.register("APP-" + n, "senior-user",
                    LocalDate.now().minusYears(fixed ? 80 : 104)));
            case 8 -> withRetry(bug, (n, fixed) -> shop.checkout(n, 24_900, fixed ? 3 : 0));
            default -> {
            }
        }
    }

    private static final double REFUND_SHARE = 0.25;

    /**
     * Refund scenario traffic: three of four are partial. Paid in 1..6 installments, so a partial refund whose amount
     * does not divide evenly by 3 or 6 installments hits the error path; full refunds never do.
     */
    private void refundRequest() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        String type = random.nextInt(4) < 3 ? "partial" : "full";
        String amount = "%d.%02d".formatted(random.nextInt(10, 500), random.nextInt(100));
        shop.refund(txSeq.incrementAndGet(), null, type, amount, random.nextInt(1, 7));
    }

    private static final int RETRY_POOL = 40;

    /** Picks a new transaction number or (40 %) a failed one to retry; half of the retries send corrected input. */
    private void withRetry(int bug, java.util.function.BiConsumer<Long, Boolean> call) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Deque<Long> pool = failedTx.computeIfAbsent(bug, key -> new ArrayDeque<>());
        Long n = null;
        boolean fixed = false;
        synchronized (pool) {
            if (random.nextDouble() < 0.4) {
                n = pool.pollFirst();
            }
            if (n != null) {
                fixed = random.nextBoolean();
                if (!fixed) {
                    pool.addLast(n);
                }
            } else {
                n = txSeq.incrementAndGet();
                pool.addLast(n);
                while (pool.size() > RETRY_POOL) {
                    pool.pollFirst();
                }
            }
        }
        call.accept(n, fixed);
    }
}
