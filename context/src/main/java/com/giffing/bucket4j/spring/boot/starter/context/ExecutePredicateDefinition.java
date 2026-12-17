package com.giffing.bucket4j.spring.boot.starter.context;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonSetter;
import jakarta.validation.ValidationException;
import jakarta.validation.constraints.NotNull;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;

import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

@Validated
@Getter
@Setter
@EqualsAndHashCode
@Slf4j
public class ExecutePredicateDefinition implements Serializable {

    public static final String SIMPLE_CONFIG_KEY = "_simple_config_";

    @NotNull
    private String name;

    private final Map<String, String> args = new LinkedHashMap<>();

    @JsonSetter("args")
    public void setArgs(Map<String, String> args) {
        Map<String, String> copy = new LinkedHashMap<>(Objects.requireNonNull(args, "args"));
        this.args.clear();
        this.args.putAll(copy);
    }

    /**
     * Private no arg constructor to enable deserializing serialized predicates with Jacksons ObjectMapper,
     * but still let Spring at initialization create the beans through the parameterized constructor.
     */
    private ExecutePredicateDefinition() {
    }

    public ExecutePredicateDefinition copy() {
        var copy = new ExecutePredicateDefinition();
        copy.name = name;
        copy.args.putAll(args);
        return copy;
    }

    @JsonCreator(mode = JsonCreator.Mode.DISABLED)
    public ExecutePredicateDefinition(String name) {
        int eqIdx = name.indexOf('=');
        if (eqIdx <= 0) {
            throw new ValidationException(
                    "Unable to parse ExecutePredicateDefinition text '" + name + "'" + ", must be of the form name=value");
        }
        this.name = name.substring(0, eqIdx);
        var result = name.substring(eqIdx + 1);
        this.args.put(SIMPLE_CONFIG_KEY, result);
        log.debug("execute-predicate-simple-config;name:{};value:{}", this.name, result);
    }
}
