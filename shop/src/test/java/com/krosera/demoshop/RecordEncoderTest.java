package com.krosera.demoshop;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import com.krosera.demoshop.logging.RecordEncoder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** EGMS-3195: the shipped record keeps its fields; profile "noversion" drops version and commit only. */
class RecordEncoderTest {

    private static String encode(boolean versionFields) {
        LoggerContext context = new LoggerContext();
        context.putProperty("DEMO_ENV", "demo");
        context.putProperty("DEMO_VERSION", "1.2.3");
        context.putProperty("DEMO_COMMIT", "abc123");
        RecordEncoder encoder = new RecordEncoder();
        encoder.setContext(context);
        encoder.setOriginHost("krosera-demo-shop");
        encoder.setVersionFields(versionFields);
        encoder.start();
        LoggingEvent event = new LoggingEvent();
        event.setLoggerContext(context);
        event.setLoggerName("t");
        event.setLevel(Level.INFO);
        event.setMessage("hello");
        return new String(encoder.encode(event), StandardCharsets.UTF_8);
    }

    @Test
    void carriesServiceEnvVersionAndCommit() {
        assertThat(encode(true)).contains("\"_service\":\"krosera-demo-shop\"", "\"_env\":\"demo\"", "\"_version\":\"1.2.3\"", "\"_commit\":\"abc123\"");
    }

    @Test
    void canLeaveVersionAndCommitOut() {
        assertThat(encode(false)).contains("\"_service\":\"krosera-demo-shop\"").doesNotContain("\"_version\"", "\"_commit\"");
    }
}
