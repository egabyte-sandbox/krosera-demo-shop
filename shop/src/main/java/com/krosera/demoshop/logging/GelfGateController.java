package com.krosera.demoshop.logging;

import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Demo-only switch of the GELF shipping ({@link GelfGate}), on the same loopback port as the scenario panel.
 * {@code GET /demo/api/gelf} reads the state, {@code PUT /demo/api/gelf/cut?mode=loss|buffer} cuts,
 * {@code PUT /demo/api/gelf/open} resumes (a buffered cut is flushed before the call returns).
 */
@RestController
@RequestMapping("/demo/api/gelf")
public class GelfGateController {

    @GetMapping
    public Map<String, Object> status() {
        return gate().status();
    }

    @PutMapping("/cut")
    public Map<String, Object> cut(@RequestParam(defaultValue = "loss") String mode) {
        GelfGate gate = gate();
        try {
            gate.cut(parse(mode));
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        }
        return gate.status();
    }

    @PutMapping("/open")
    public Map<String, Object> open() {
        GelfGate gate = gate();
        long sent = gate.open();
        Map<String, Object> status = new java.util.LinkedHashMap<>(gate.status());
        status.put("sentNow", sent);
        return status;
    }

    private static GelfGate.Mode parse(String mode) {
        return switch (mode.toLowerCase(Locale.ROOT)) {
            case "loss", "kayip" -> GelfGate.Mode.LOSS;
            case "buffer", "tampon" -> GelfGate.Mode.BUFFER;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "mode must be loss or buffer");
        };
    }

    private static GelfGate gate() {
        GelfGate gate = GelfGate.current();
        if (gate == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "GELF shipping is off (profile gelf not active)");
        }
        return gate;
    }
}
