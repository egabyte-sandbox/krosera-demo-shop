package com.krosera.demoshop.logging;

/** Business flow label per URI; the workflow map of the product groups problems by it. */
final class FlowNames {

    private FlowNames() {
    }

    static String of(String uri) {
        if (uri.startsWith("/api/login") || uri.startsWith("/api/users")) {
            return "login";
        }
        if (uri.startsWith("/api/checkout") || uri.startsWith("/provider")) {
            return "payment";
        }
        if (uri.startsWith("/api/orders") || uri.startsWith("/api/stock")) {
            return "order";
        }
        return "catalog";
    }
}
