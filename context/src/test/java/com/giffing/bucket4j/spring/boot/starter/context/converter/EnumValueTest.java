package com.giffing.bucket4j.spring.boot.starter.context.converter;

import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EnumValueTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void serializesAndDeserializesDifferentEnumTypesByName() {
        EnumHolder original = new EnumHolder();
        original.first = First.SECOND;
        original.second = Second.ALPHA;

        String json = mapper.writeValueAsString(original);
        EnumHolder restored = mapper.readValue(json, EnumHolder.class);

        assertThat(json).contains("\"first\":\"SECOND\"", "\"second\":\"ALPHA\"");
        assertThat(restored.first).isEqualTo(First.SECOND);
        assertThat(restored.second).isEqualTo(Second.ALPHA);
    }

    @Test
    void rejectsNameOfDifferentEnum() {
        assertThatThrownBy(() -> mapper.readValue("{\"first\":\"ALPHA\"}", EnumHolder.class))
                .isInstanceOf(JacksonException.class)
                .hasMessageContaining("ALPHA");
    }

    enum First { FIRST, SECOND }

    enum Second { ALPHA, BETA }

    static class EnumHolder {
        @EnumValue
        public First first;

        @EnumValue
        public Second second;
    }
}
