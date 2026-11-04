package com.krosera.demoshop.scenario;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StreamUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Sector label sets (insurance, banking, industry; book 03d REQ-DMO-004): flow names a demo screen can show instead of the raw ones. */
@RestController
@RequestMapping("/demo/api/sector-labels")
public class SectorLabelsController {

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> labels() throws IOException {
        try (InputStream in = new ClassPathResource("demo/sector-labels.json").getInputStream()) {
            return ResponseEntity.ok(StreamUtils.copyToString(in, StandardCharsets.UTF_8));
        }
    }
}
