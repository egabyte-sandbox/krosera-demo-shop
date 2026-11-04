package com.krosera.demoshop.order;

/** Cleans a shipping address for the label printer. */
final class AddressNormalizer {

    private AddressNormalizer() {
    }

    static String normalize(String address) {
        return address.trim().replaceAll("\s+", " ").toUpperCase();
    }
}
