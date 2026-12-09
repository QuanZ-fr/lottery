package com.lottery.application.messaging;

import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** JSON format of the Kafka messages (records, written and read by Jackson). */
@Component
public class EventSerializer {

    private final JsonMapper json;

    public EventSerializer(JsonMapper json) {
        this.json = json;
    }

    public String write(Object event) {
        return json.writeValueAsString(event);
    }

    /** @throws IllegalArgumentException for a malformed payload, which is not worth retrying */
    public <T> T read(String payload, Class<T> type) {
        try {
            return json.readValue(payload, type);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("Malformed " + type.getSimpleName() + " message", e);
        }
    }
}
