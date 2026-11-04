package com.krosera.demoshop.scenario;

import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Which bug scenarios are active. An active scenario makes the traffic generator send inputs that hit the bug. */
@Component
public class ScenarioFlags {

    private final Set<Integer> active = ConcurrentHashMap.newKeySet();

    public ScenarioFlags(@Value("${demo.scenarios:}") String initial) {
        for (String part : initial.split(",")) {
            if (!part.isBlank()) {
                active.add(Integer.parseInt(part.trim()));
            }
        }
    }

    public boolean isActive(int bug) {
        return active.contains(bug);
    }

    public void set(int bug, boolean on) {
        if (bug < 1 || bug > Scenarios.CATALOG.size()) {
            throw new IllegalArgumentException("Unknown bug " + bug);
        }
        if (on) {
            active.add(bug);
        } else {
            active.remove(bug);
        }
    }

    public void clear() {
        active.clear();
    }

    public Set<Integer> activeBugs() {
        return new TreeSet<>(active);
    }
}
