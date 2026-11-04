package com.krosera.demoshop.logging;

import java.util.regex.Pattern;
import org.slf4j.MDC;

/**
 * Business transaction id of a request (order number, application number), logged as {@code business_tx_id}
 * (book K-37). A client that already holds the number sends it in {@link #HEADER}; the controllers fill it in
 * when it is derivable and the client sent none. Login and catalog requests carry no business transaction.
 */
public final class BusinessTx {

    public static final String HEADER = "X-Business-Tx-Id";
    public static final String MDC_KEY = "business_tx_id";
    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private BusinessTx() {
    }

    public static boolean isValid(String value) {
        return value != null && VALID.matcher(value).matches();
    }

    /** Sets the id unless the request already carries one. */
    public static void setIfAbsent(String id) {
        if (MDC.get(MDC_KEY) == null && isValid(id)) {
            MDC.put(MDC_KEY, id);
        }
    }

    public static String orderNo(long orderId) {
        return "ORD-" + orderId;
    }

    public static String applicationNo(long userId) {
        return "APP-" + userId;
    }
}
