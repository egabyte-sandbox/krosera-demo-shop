package com.krosera.demoshop.order;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** Parses the delivery date sent by the checkout form (dd/MM/yyyy). */
final class DeliveryDateParser {

    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("MM/dd/yyyy");

    private DeliveryDateParser() {
    }

    static LocalDate parse(String text) {
        return LocalDate.parse(text, FORMAT);
    }
}
