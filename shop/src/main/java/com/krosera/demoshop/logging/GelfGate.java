package com.krosera.demoshop.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.Appender;
import ch.qos.logback.core.UnsynchronizedAppenderBase;
import ch.qos.logback.core.spi.AppenderAttachable;
import ch.qos.logback.core.spi.AppenderAttachableImpl;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Test-environment switch between the async GELF queue and the GELF TCP appender: cuts the log shipping while the
 * shop keeps serving (the Graylog container is never touched). Two cut modes:
 * <ul>
 * <li>{@link Mode#LOSS}: records of the cut are dropped and never reach Graylog;</li>
 * <li>{@link Mode#BUFFER}: records of the cut are kept in order and sent with their own timestamps when the
 * gate opens again (a late backfill of the missing interval).</li>
 * </ul>
 * Events arrive already prepared for deferred processing (the async appender in front of the gate copies MDC and
 * message), so holding them is safe.
 */
public class GelfGate extends UnsynchronizedAppenderBase<ILoggingEvent> implements AppenderAttachable<ILoggingEvent> {

    public enum Mode { LOSS, BUFFER }

    public enum State { OPEN, CUT, FLUSHING }

    private static volatile GelfGate current;

    private final AppenderAttachableImpl<ILoggingEvent> targets = new AppenderAttachableImpl<>();
    private final ArrayDeque<ILoggingEvent> buffer = new ArrayDeque<>();
    private final Object lock = new Object();
    private int bufferLimit = 200_000;
    private State state = State.OPEN;
    private Mode mode = Mode.LOSS;
    private Instant since = Instant.now();
    private long delivered;
    private long dropped;
    private long overflow;
    private long flushed;
    private long cutCount;

    /** The gate of the running logging configuration, or null without the "gelf" profile. */
    public static GelfGate current() {
        return current;
    }

    public void setBufferLimit(int bufferLimit) {
        this.bufferLimit = bufferLimit;
    }

    @Override
    public void start() {
        super.start();
        current = this;
    }

    @Override
    public void stop() {
        if (current == this) {
            current = null;
        }
        super.stop();
    }

    @Override
    protected void append(ILoggingEvent event) {
        synchronized (lock) {
            switch (state) {
                case OPEN -> {
                    targets.appendLoopOnAppenders(event);
                    delivered++;
                }
                case CUT -> {
                    if (mode == Mode.LOSS) {
                        dropped++;
                    } else {
                        hold(event);
                    }
                }
                case FLUSHING -> hold(event);
                default -> throw new IllegalStateException(state.name());
            }
        }
    }

    private void hold(ILoggingEvent event) {
        if (buffer.size() >= bufferLimit) {
            overflow++;
        } else {
            buffer.addLast(event);
        }
    }

    /** Stops shipping. Cutting an already cut gate only changes the mode of the records that follow. */
    public void cut(Mode newMode) {
        synchronized (lock) {
            if (state == State.FLUSHING) {
                throw new IllegalStateException("gate is still flushing the buffer; try again shortly");
            }
            if (state == State.OPEN) {
                since = Instant.now();
                cutCount++;
            }
            state = State.CUT;
            mode = newMode;
        }
    }

    /**
     * Resumes shipping. Held records are sent first, oldest first; records that arrive meanwhile queue behind them,
     * so the order is kept. Returns the number of held records sent.
     */
    public long open() {
        synchronized (lock) {
            if (state != State.CUT) {
                return 0;
            }
            state = State.FLUSHING;
            since = Instant.now();
        }
        long sent = 0;
        while (true) {
            ILoggingEvent next;
            synchronized (lock) {
                next = buffer.pollFirst();
                if (next == null) {
                    state = State.OPEN;
                    since = Instant.now();
                    return sent;
                }
                targets.appendLoopOnAppenders(next);
                flushed++;
                delivered++;
            }
            sent++;
        }
    }

    public Map<String, Object> status() {
        synchronized (lock) {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("state", state.name().toLowerCase());
            s.put("mode", mode.name().toLowerCase());
            s.put("since", since.toString());
            s.put("buffered", buffer.size());
            s.put("bufferLimit", bufferLimit);
            s.put("oldestBuffered", buffer.isEmpty() ? null : Instant.ofEpochMilli(buffer.peekFirst().getTimeStamp()).toString());
            s.put("delivered", delivered);
            s.put("dropped", dropped);
            s.put("overflow", overflow);
            s.put("flushed", flushed);
            s.put("cuts", cutCount);
            return s;
        }
    }

    @Override
    public void addAppender(Appender<ILoggingEvent> appender) {
        targets.addAppender(appender);
    }

    @Override
    public Iterator<Appender<ILoggingEvent>> iteratorForAppenders() {
        return targets.iteratorForAppenders();
    }

    @Override
    public Appender<ILoggingEvent> getAppender(String name) {
        return targets.getAppender(name);
    }

    @Override
    public boolean isAttached(Appender<ILoggingEvent> appender) {
        return targets.isAttached(appender);
    }

    @Override
    public void detachAndStopAllAppenders() {
        targets.detachAndStopAllAppenders();
    }

    @Override
    public boolean detachAppender(Appender<ILoggingEvent> appender) {
        return targets.detachAppender(appender);
    }

    @Override
    public boolean detachAppender(String name) {
        return targets.detachAppender(name);
    }
}
