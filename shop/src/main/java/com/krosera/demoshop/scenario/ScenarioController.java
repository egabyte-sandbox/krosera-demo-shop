package com.krosera.demoshop.scenario;

import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Scenario panel API. Demo-only surface of the customer app; it is not exposed on a host port by default. */
@RestController
@RequestMapping("/demo/api/scenarios")
public class ScenarioController {

    private final ScenarioFlags flags;
    private final String version;
    private final String commit;

    public ScenarioController(ScenarioFlags flags, @Value("${demo.version}") String version,
            @Value("${demo.commit}") String commit) {
        this.flags = flags;
        this.version = version;
        this.commit = commit;
    }

    @GetMapping
    public Map<String, Object> state() {
        return Map.of("version", version, "commit", commit, "active", flags.activeBugs(), "catalog",
                List.copyOf(Scenarios.CATALOG));
    }

    @PutMapping("/{bug}")
    public Map<String, Object> set(@PathVariable int bug, @RequestParam boolean active) {
        flags.set(bug, active);
        return Map.of("active", flags.activeBugs());
    }

    @DeleteMapping
    public Map<String, Object> clear() {
        flags.clear();
        return Map.of("active", flags.activeBugs());
    }
}
