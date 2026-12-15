package com.boot.agent.logging.api;

/**
 * Strategy SPI for persisting or publishing completed {@link Trace} records
 * (e.g., local per-conversation JSON files, Kafka analytics producer).
 */
public interface TraceSink {

    void write(Trace trace);
}
