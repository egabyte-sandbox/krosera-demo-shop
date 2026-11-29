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
        // The last page may hold fewer than size items because the list runs out before the page is full,
        // so it ends at all.size() (subList's end index is exclusive).
        int to = from + size > all.size() ? all.size() : from + size;
        return all.subList(from, to);
    }
}
