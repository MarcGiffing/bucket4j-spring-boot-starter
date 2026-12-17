package com.giffing.bucket4j.spring.boot.starter.context.converter;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.BeanProperty;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ValueDeserializer;

public class JacksonEnumDeserializer extends ValueDeserializer<Enum<?>> {

    private final Class<?> enumType;

    public JacksonEnumDeserializer() {
        this.enumType = null;
    }

    private JacksonEnumDeserializer(Class<?> enumType) {
        this.enumType = enumType;
    }

    @Override
    public ValueDeserializer<?> createContextual(DeserializationContext context, BeanProperty property) {
        JavaType type = property == null ? context.getContextualType() : property.getType();
        if (type == null || !type.getRawClass().isEnum()) {
            return context.reportBadDefinition(type, "EnumValue requires an enum type");
        }
        return new JacksonEnumDeserializer(type.getRawClass());
    }

    @Override
    public Enum<?> deserialize(JsonParser p, DeserializationContext ctxt) {
        if (enumType == null) {
            return ctxt.reportBadDefinition(ctxt.getContextualType(), "Enum type has not been resolved");
        }
        if (!p.hasToken(JsonToken.VALUE_STRING)) {
            return (Enum<?>) ctxt.handleUnexpectedToken(enumType, p);
        }
        String value = p.getString();
        for (Object constant : enumType.getEnumConstants()) {
            Enum<?> enumValue = (Enum<?>) constant;
            if (enumValue.name().equals(value)) {
                return enumValue;
            }
        }
        return (Enum<?>) ctxt.handleWeirdStringValue(enumType, value, "Unknown enum value");
    }
}
