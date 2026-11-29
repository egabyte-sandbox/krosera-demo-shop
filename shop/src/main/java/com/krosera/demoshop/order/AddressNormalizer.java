package com.krosera.demoshop.order;

/** Cleans a shipping address for the label printer. */
final class AddressNormalizer {

    private AddressNormalizer() {
    }

    static String normalize(String address) {
        if (address == null) {
            return "";
        }
        return address.trim().replaceAll("\s+", " ").toUpperCase();
    }
}
