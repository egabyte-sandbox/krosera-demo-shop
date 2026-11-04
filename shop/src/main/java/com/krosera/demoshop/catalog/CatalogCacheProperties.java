package com.krosera.demoshop.catalog;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Catalog search cache settings, loaded from catalog-cache.yml. */
@ConfigurationProperties("shop.catalog.cache")
public record CatalogCacheProperties(boolean enabled) {
}
