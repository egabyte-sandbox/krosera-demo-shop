package com.krosera.demoshop.catalog;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import org.springframework.stereotype.Component;

/** Stand-in for the catalog database: fixed data, a per-second query budget like a small connection pool. */
@Component
public class CatalogStore {

    static final int QUERIES_PER_SECOND = 20;
    private static final String[] NOUNS = {"Mug", "Lamp", "Chair", "Notebook", "Backpack", "Bottle", "Headphones",
            "Keyboard", "Poster", "Blanket", "Candle", "Clock", "Mirror", "Plant Pot", "Rug"};
    private static final String[] COLORS = {"Red", "Blue", "Green"};

    private final List<Product> products = IntStream.range(0, 45)
            .mapToObj(i -> new Product(String.format("SKU-%03d", i + 1),
                    COLORS[i % COLORS.length] + " " + NOUNS[i % NOUNS.length], 1_000 + i * 150))
            .toList();
    private final AtomicLong windowStart = new AtomicLong();
    private final AtomicInteger inWindow = new AtomicInteger();

    public List<Product> all() {
        return products;
    }

    public List<Product> query(String term) {
        long second = System.currentTimeMillis() / 1000;
        if (windowStart.getAndSet(second) != second) {
            inWindow.set(0);
        }
        if (inWindow.incrementAndGet() > QUERIES_PER_SECOND) {
            throw new CatalogStoreOverloadException(QUERIES_PER_SECOND);
        }
        String needle = term.toLowerCase(Locale.ROOT);
        return new ArrayList<>(products.stream()
                .filter(p -> p.name().toLowerCase(Locale.ROOT).contains(needle))
                .toList());
    }
}
