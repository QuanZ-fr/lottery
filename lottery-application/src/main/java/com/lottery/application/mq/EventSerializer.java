package com.lottery.application.mq;

import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * JSON format of Kafka messages. Reads and writes fields directly, so the payload does not depend on
 * getter naming (the domain objects use accessors such as {@code getuId()}).
 */
@Component
public class EventSerializer {

    private final JsonMapper json = JsonMapper.builder()
            .changeDefaultVisibility(visibility -> visibility
                    .withVisibility(PropertyAccessor.FIELD, Visibility.ANY)
                    .withVisibility(PropertyAccessor.GETTER, Visibility.NONE)
                    .withVisibility(PropertyAccessor.IS_GETTER, Visibility.NONE)
                    .withVisibility(PropertyAccessor.SETTER, Visibility.NONE))
            .build();

    public String write(Object event) {
        return json.writeValueAsString(event);
    }

    /**
     * @throws IllegalArgumentException for a malformed payload, which is not worth retrying
     */
    public <T> T read(String payload, Class<T> type) {
        try {
            return json.readValue(payload, type);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("Malformed " + type.getSimpleName() + " message", e);
        }
    }
}
