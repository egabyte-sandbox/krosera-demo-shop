package com.krosera.demoshop;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.krosera.demoshop.logging.GelfGate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** EGMS-1954: the GELF gate drops (loss) or holds and later sends in order (buffer) the records of a cut. */
class GelfGateTest {

    private final LoggerContext context = new LoggerContext();
    private final ListAppender<ILoggingEvent> sink = new ListAppender<>();
    private final GelfGate gate = new GelfGate();
    private long clock = 1_000_000;

    @BeforeEach
    void wire() {
        sink.setContext(context);
        sink.start();
        gate.setContext(context);
        gate.addAppender(sink);
        gate.start();
    }

    private void log(String message) {
        LoggingEvent event = new LoggingEvent();
        event.setLoggerContext(context);
        event.setLoggerName("t");
        event.setLevel(Level.INFO);
        event.setMessage(message);
        event.setTimeStamp(clock++);
        gate.doAppend(event);
    }

    private java.util.List<String> sent() {
        return sink.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }

    @Test
    void lossCutDropsTheRecords() {
        log("a");
        gate.cut(GelfGate.Mode.LOSS);
        log("b");
        log("c");
        assertThat(gate.status()).containsEntry("state", "cut").containsEntry("mode", "loss").containsEntry("dropped", 2L);
        assertThat(gate.open()).isZero();
        log("d");
        assertThat(sent()).containsExactly("a", "d");
        assertThat(gate.status()).containsEntry("state", "open").containsEntry("buffered", 0);
    }

    @Test
    void bufferCutSendsTheHeldRecordsInOrderWithTheirTimestamps() {
        log("a");
        gate.cut(GelfGate.Mode.BUFFER);
        log("b");
        log("c");
        assertThat(gate.status()).containsEntry("buffered", 2).containsEntry("dropped", 0L);
        assertThat(sent()).containsExactly("a");
        assertThat(gate.open()).isEqualTo(2);
        log("d");
        assertThat(sent()).containsExactly("a", "b", "c", "d");
        assertThat(sink.list.stream().map(ILoggingEvent::getTimeStamp)).isSorted();
        assertThat(gate.status()).containsEntry("flushed", 2L).containsEntry("cuts", 1L);
    }

    @Test
    void bufferOverflowIsCounted() {
        gate.setBufferLimit(1);
        gate.cut(GelfGate.Mode.BUFFER);
        log("a");
        log("b");
        assertThat(gate.status()).containsEntry("buffered", 1).containsEntry("overflow", 1L);
        gate.open();
        assertThat(sent()).containsExactly("a");
    }

    @Test
    void gateIsTheCurrentOneOnceStarted() {
        assertThat(GelfGate.current()).isSameAs(gate);
    }
}
