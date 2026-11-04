package com.krosera.demoshop.catalog;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.stereotype.Service;

@Service
public class CatalogService {

    private final CatalogStore store;
    private final CatalogCacheProperties cacheProperties;
    private final ConcurrentMap<String, List<Product>> searchCache = new ConcurrentHashMap<>();

    public CatalogService(CatalogStore store, CatalogCacheProperties cacheProperties) {
        this.store = store;
        this.cacheProperties = cacheProperties;
    }

    public List<Product> page(int page, int size) {
        List<Product> items = CatalogPager.slice(store.all(), page, size);
        int expected = Math.max(0, Math.min(size, store.all().size() - page * size));
        if (items.size() != expected) {
            throw new ResultCountMismatchException(page, expected, items.size());
        }
        return items;
    }

    public List<Product> search(String term) {
        String key = term.toLowerCase(Locale.ROOT);
        if (cacheProperties.enabled()) {
            return searchCache.computeIfAbsent(key, store::query);
        }
        return store.query(key);
    }
}
