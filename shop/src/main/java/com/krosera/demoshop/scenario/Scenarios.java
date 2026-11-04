package com.krosera.demoshop.scenario;

import java.util.List;

/** The eight-bug catalog (book 03d REQ-DMO-001). Class names follow the ten root-cause classes. */
public final class Scenarios {

    public record Bug(int id, String title, String rootCause, String expectedBehavior, String exception) {
    }

    public static final List<Bug> CATALOG = List.of(
            new Bug(1, "NullPointerException on empty address", "input", "basic fix + PR", "NullPointerException"),
            new Bug(2, "Delivery date parse error (dd/MM vs MM/dd)", "input", "fix with added test",
                    "DateTimeParseException"),
            new Bug(3, "Pagination off-by-one drops the last record", "code-logic", "logic fix",
                    "ResultCountMismatchException"),
            new Bug(4, "Wrong config key, search cache disabled", "configuration", "config PR instead of code",
                    "CatalogStoreOverloadException"),
            new Bug(5, "Stock decrement race condition", "concurrency", "deep-effort fix", "OversoldException"),
            new Bug(6, "Payment provider timeout", "external-service", "RCA only, no PR",
                    "PaymentProviderTimeoutException"),
            new Bug(7, "Birth date above 100 years rejected", "business-rule", "decision-record flow",
                    "BusinessRuleViolationException"),
            new Bug(8, "500 on payment endpoint (zero installments)", "code-logic", "escalation, top of the list",
                    "ArithmeticException"));

    private Scenarios() {
    }
}
