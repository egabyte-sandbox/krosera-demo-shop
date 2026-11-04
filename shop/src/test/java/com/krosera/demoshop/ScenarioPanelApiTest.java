package com.krosera.demoshop;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ScenarioPanelApiTest extends ShopHarness {

    @Test
    void listsEightBugsAndTogglesFlags() {
        assertThat(get("/demo/api/scenarios").getBody()).contains("\"id\":8").contains("\"commit\"");
        http.put().uri("/demo/api/scenarios/3?active=true").retrieve().toBodilessEntity();
        assertThat(get("/demo/api/scenarios").getBody()).contains("\"active\":[3]");
        http.delete().uri("/demo/api/scenarios").retrieve().toBodilessEntity();
        assertThat(get("/demo/api/scenarios").getBody()).contains("\"active\":[]");
    }
}
