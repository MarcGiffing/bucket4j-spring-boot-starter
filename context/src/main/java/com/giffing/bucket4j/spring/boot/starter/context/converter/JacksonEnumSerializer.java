package com.giffing.bucket4j.spring.boot.starter.context.converter;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.SerializationContext;

public class JacksonEnumSerializer extends ValueSerializer<Enum<?>> {
    @Override
    public void serialize(Enum<?> value, JsonGenerator gen, SerializationContext context) {
        gen.writeString(value.name());
    }
}