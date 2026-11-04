package com.krosera.demoshop.catalog;

public class CatalogStoreOverloadException extends RuntimeException {

    CatalogStoreOverloadException(int budget) {
        super("Catalog store query budget of " + budget + "/s exceeded; search results are not cached");
    }
}
