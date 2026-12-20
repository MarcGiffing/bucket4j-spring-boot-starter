package com.giffing.bucket4j.spring.boot.starter.context.properties;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * Configuration for caching filter configurations.
 */
@Data
public class FilterConfigurationCacheProperties {

    /**
     * Enables caching for filter configurations.
     */
    private boolean enabled = false;

    /**
     * Name of the cache used for filter configurations.
     */
    @NotBlank
    private String name = "filterConfigCache";
}
