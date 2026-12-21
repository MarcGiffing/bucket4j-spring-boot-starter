package com.giffing.bucket4j.spring.boot.starter.context.properties;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Min;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class NamedPolicy {

    /**
     * Increment when changing a policy to create new buckets with the updated limits.
     */
    @Min(1)
    private long version = 1;

    @NotEmpty
    private List<@NotNull @Valid BandWidth> bandwidths = new ArrayList<>();
}
