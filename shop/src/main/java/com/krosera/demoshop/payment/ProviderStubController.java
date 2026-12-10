package com.krosera.demoshop.payment;

import com.krosera.demoshop.scenario.ScenarioFlags;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Stand-in for the external card provider (scenario 6 makes it stall like a real outage). */
@RestController
@RequestMapping("/provider")
public class ProviderStubController {

    private static final Logger log = LoggerFactory.getLogger(ProviderStubController.class);
    private static final double STALL_RATIO = 0.4;
    private static final long STALL_MILLIS = 3_000;
    private final ScenarioFlags flags;

    public ProviderStubController(ScenarioFlags flags) {
        this.flags = flags;
    }

    @PostMapping("/authorize")
    public String authorize(@RequestParam int amount) throws InterruptedException {
        stallDuringOutage();
        return "AUTH-" + ThreadLocalRandom.current().nextInt(100_000, 999_999);
    }

    @PostMapping("/receipt")
    public void receipt(@RequestParam long orderId) throws InterruptedException {
        stallDuringOutage();
    }

    private void stallDuringOutage() throws InterruptedException {
        if (flags.isActive(6) && ThreadLocalRandom.current().nextDouble() < STALL_RATIO) {
            log.debug("Provider stub stalls for {} ms", STALL_MILLIS);
            Thread.sleep(STALL_MILLIS);
        }
    }
}
