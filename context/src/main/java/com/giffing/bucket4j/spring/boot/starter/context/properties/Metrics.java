package com.giffing.bucket4j.spring.boot.starter.context.properties;

import com.giffing.bucket4j.spring.boot.starter.context.metrics.MetricType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

@Data
@NoArgsConstructor
public class Metrics implements Serializable {

    private boolean enabled = true;

    @NotNull
    private List<@NotNull MetricType> types = Arrays.asList(MetricType.values());

    @NotNull
    private List<@NotNull @Valid MetricTag> tags = new ArrayList<>();

    public Metrics(List<MetricTag> metricTags) {
        Optional.ofNullable(metricTags).ifPresent(t -> t.forEach(tag -> {
            this.tags.add(tag);
            tag.getTypes().forEach(type -> {
                if (!types.contains(type)) {
                    types.add(type);
                }
            });
        }));
    }
}
