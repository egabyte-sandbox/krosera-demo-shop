package com.krosera.demoshop.control.recon;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Append-only approval records of one run. An approval for a transaction is written once; a second write for the
 * same transaction is refused, so the record the driver deviates from later stays as it was. Only the driver and
 * the export hold this ledger: the invoice desk is never given it.
 */
final class ApprovalLedger {

    private final Map<String, Approval> byTx = new LinkedHashMap<>();

    synchronized void record(Approval approval) {
        if (byTx.putIfAbsent(approval.txId(), approval) != null) {
            throw new IllegalStateException("approval for " + approval.txId() + " already recorded");
        }
    }

    synchronized List<Approval> all() {
        return List.copyOf(new ArrayList<>(byTx.values()));
    }
}
