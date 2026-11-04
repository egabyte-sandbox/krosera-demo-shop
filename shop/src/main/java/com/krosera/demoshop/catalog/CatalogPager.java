package com.krosera.demoshop.catalog;

import java.util.List;

/** Slices the product list into pages. */
final class CatalogPager {

    private CatalogPager() {
    }

    static <T> List<T> slice(List<T> all, int page, int size) {
        int from = page * size;
        if (from >= all.size()) {
            return List.of();
        }
        int to = from + size > all.size() ? all.size() - 1 : from + size;
        return all.subList(from, to);
    }
}
