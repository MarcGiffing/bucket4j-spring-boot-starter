package com.giffing.bucket4j.spring.boot.starter.general.tests.filter.servlet;

import com.giffing.bucket4j.spring.boot.starter.context.ExecutePredicateDefinition;
import com.giffing.bucket4j.spring.boot.starter.context.FilterMethod;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JBootProperties;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JConfiguration;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheManager;
import com.giffing.bucket4j.spring.boot.starter.general.tests.AtomicCacheManagerAssertions;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.fail;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "bucket4j.enabled=true",
        "bucket4j.filter-configuration-cache.name=filterConfigCache",
        "bucket4j.filter-configuration-cache.enabled=true",
        "bucket4j.filters[0].cache-name=buckets",
        "bucket4j.filters[0].id=filter1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].capacity=5",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].time=10",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].unit=seconds",
        "bucket4j.filters[0].url=^(/hello).*",
        "bucket4j.filters[1].cache-name=buckets",
        "bucket4j.filters[1].id=filter2",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].capacity=10",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].time=10",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].unit=seconds",
        "bucket4j.filters[1].url=^(/world).*",
        "bucket4j.filters[2].cache-name=buckets",
        "bucket4j.filters[2].id=filter3",
        "bucket4j.filters[2].rate-limits[0].bandwidths[0].capacity=5",
        "bucket4j.filters[2].rate-limits[0].bandwidths[0].time=10",
        "bucket4j.filters[2].rate-limits[0].bandwidths[0].unit=seconds",
        "bucket4j.filters[2].rate-limits[0].post-execute-condition=getStatus() eq 401",
        "bucket4j.filters[2].url=^(/secure).*",
        "bucket4j.filter-configuration-cache.enabled=true",
        "bucket4j.filter-configuration-cache.name=filterConfigCache"
})
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DirtiesContext
@Slf4j
public class ServletUpdateFilterCacheTest {

    public static final String NONEXISTENT_FILTER_ID = "nonexistent";

    private static final String FILTER_ID = "filter1";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private Bucket4JBootProperties properties;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CacheManager<String, Bucket4JConfiguration> configCacheManager;

    @Test
    void atomicUpdateRetriesAgainstTheCurrentVersion() throws Exception {
        AtomicCacheManagerAssertions.verify(configCacheManager, configCacheManager);
    }

    @Test
    @Order(1)
    void invalidNonMatchingIdReplaceConfigTest() throws Exception {
        Bucket4JConfiguration filter = getFilterConfigClone(FILTER_ID);
        updateFilterCache(NONEXISTENT_FILTER_ID, objectMapper.writeValueAsString(filter))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("The id in the path does not match the id in the request body.")));
    }

    @Test
    @Order(1)
    void incompleteConfigurationReturnsValidationErrors() throws Exception {
        updateFilterCache(FILTER_ID, """
                {"id":"filter1","filterMethod":null,"url":null,"rateLimits":null}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Configuration validation failed"))
                .andExpect(jsonPath("$.errors.length()").value(3));
    }

    @Test
    @Order(1)
    void should_reject_update_when_refill_rate_exceeds_bucket4j_limit() throws Exception {
        var filter = getFilterConfigClone(FILTER_ID);
        filter.setMinorVersion(filter.getMinorVersion() + 1);
        var bandwidth = filter.getRateLimits().get(0).getBandwidths().get(0);
        bandwidth.setTime(1);
        bandwidth.setUnit(ChronoUnit.NANOS);
        bandwidth.setRefillCapacity(2L);

        updateFilterCache(filter)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Configuration validation failed"))
                .andExpect(jsonPath("$.errors[0]").value("Refill rate must not exceed one token per nanosecond"));
    }

    @Test
    @Order(1)
    void invalidNonExistingReplaceConfigTest() throws Exception {
        Bucket4JConfiguration filter = getFilterConfigClone(FILTER_ID);
        filter.setId(NONEXISTENT_FILTER_ID);
        updateFilterCache(filter)
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString("No filter with id 'nonexistent' could be found.")));
    }

    @Test
    @Order(1)
    void invalidVersionReplaceConfigTest() throws Exception {
        Bucket4JConfiguration filter = getFilterConfigClone(FILTER_ID);
        updateFilterCache(filter)
                .andExpect(status().isBadRequest())
                .andExpect(content().string("The new configuration (100000000001) should have a higher version  than the current configuration (100000000001)."));
    }

    @Test
    @Order(1)
    void invalidMethodReplaceConfigTest() throws Exception {
        Bucket4JConfiguration filter = getFilterConfigClone(FILTER_ID);
        filter.setMinorVersion(filter.getMinorVersion() + 1);
        filter.setFilterMethod(FilterMethod.WEBFLUX);
        updateFilterCache(filter)
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("It is not possible to modify the filterMethod of an existing filter.")));
    }

    @Test
    @Order(1)
    void invalidOrderReplaceConfigTest() throws Exception {
        Bucket4JConfiguration filter = getFilterConfigClone(FILTER_ID);
        filter.setMinorVersion(filter.getMinorVersion() + 1);
        filter.setFilterOrder(filter.getFilterOrder() + 1);
        updateFilterCache(filter)
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("It is not possible to modify the filterOrder of an existing filter.")));
    }

    @Test
    @Order(1)
    void invalidCacheNameReplaceConfigTest() throws Exception {
        Bucket4JConfiguration filter = getFilterConfigClone(FILTER_ID);
        filter.setMinorVersion(filter.getMinorVersion() + 1);
        filter.setCacheName(NONEXISTENT_FILTER_ID);
        updateFilterCache(filter)
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("It is not possible to modify the cacheName of an existing filter.")));
    }

    @Test
    @Order(1)
    void invalidPredicateReplaceConfigTest() throws Exception {
        Bucket4JConfiguration filter = getFilterConfigClone(FILTER_ID);
        filter.getRateLimits().get(0).getExecutePredicates().add(new ExecutePredicateDefinition("INVALID-EXEC=TEST"));
        filter.setMinorVersion(filter.getMinorVersion() + 1);
        updateFilterCache(filter.getId(), objectMapper.writeValueAsString(filter))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Configuration validation failed"))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0]").value("Invalid predicate name: INVALID-EXEC"));
    }

    @Test
    @Order(1)
    void invalidPredicatesReplaceConfigTest() throws Exception {
        Bucket4JConfiguration filter = getFilterConfigClone(FILTER_ID);
        filter.getRateLimits().get(0).getExecutePredicates().add(new ExecutePredicateDefinition("INVALID-EXEC=TEST"));
        filter.getRateLimits().get(0).getExecutePredicates().add(new ExecutePredicateDefinition("INVALID-SKIP=TEST"));
        filter.setMinorVersion(filter.getMinorVersion() + 1);
        updateFilterCache(filter.getId(), objectMapper.writeValueAsString(filter))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Configuration validation failed"))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0]").value("Invalid predicate names: INVALID-EXEC, INVALID-SKIP"));
    }

    @Test
    @Order(2)
    void replaceConfigTest() throws Exception {
        String url = "/hello";
        int newFilterCapacity = 1000;

        Bucket4JConfiguration filter = getFilterConfigClone(FILTER_ID);
        filter.setMajorVersion(filter.getMajorVersion() + 1);
        filter.getRateLimits().forEach(rl -> rl.getBandwidths().forEach(bw -> bw.setCapacity(newFilterCapacity)));

        updateFilterCache(filter)
                .andExpect(status().isOk());

        // Allow the cacheUpdateListeners to update the filter configuration
        await().atMost(Duration.ofSeconds(1))
                .untilAsserted(() -> successfulWebRequest(url, newFilterCapacity - 1, HttpStatus.OK));
    }

    @Test
    @Order(3)
    void should_apply_updated_skip_condition_and_cache_key() throws Exception {
        var filter = getFilterConfigClone("filter2");
        filter.setMajorVersion(filter.getMajorVersion() + 1);
        filter.getRateLimits().get(0).setSkipCondition("true");
        updateFilterCache(filter).andExpect(status().isOk());

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                mockMvc.perform(get("/world"))
                        .andExpect(status().isOk())
                        .andExpect(header().doesNotExist("X-Rate-Limit-Remaining")));

        filter.setMajorVersion(filter.getMajorVersion() + 1);
        filter.getRateLimits().get(0).setSkipCondition("false");
        filter.getRateLimits().get(0).setCacheKey("'spel-update-key'");
        updateFilterCache(filter).andExpect(status().isOk());

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                mockMvc.perform(get("/world"))
                        .andExpect(status().isOk())
                        .andExpect(header().longValue("X-Rate-Limit-Remaining", 9)));
    }

    private ResultActions updateFilterCache(Bucket4JConfiguration filter) throws Exception {
        return updateFilterCache(filter.getId(), objectMapper.writeValueAsString(filter));
    }

    private Bucket4JConfiguration getFilterConfigClone(String id) throws JacksonException {
        Bucket4JConfiguration config = properties.getFilters()
                .stream()
                .filter(x -> id.matches(x.getId())).findFirst().orElse(null);
        assertNotNull(config);
        //returns a clone to prevent modifying the original in the properties
        return objectMapper.readValue(objectMapper.writeValueAsString(config), Bucket4JConfiguration.class);
    }

    private ResultActions updateFilterCache(String filterId, String content) throws Exception {
        return this.mockMvc
                .perform(post("/filters/".concat(filterId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(content));
    }

    private void successfulWebRequest(String url, Integer remainingTries, HttpStatus httpStatus) {
        try {
            this.mockMvc
                    .perform(get(url))
                    .andExpect(status().is(httpStatus.value()))
                    .andExpect(header().longValue("X-Rate-Limit-Remaining", remainingTries))
                    .andExpect(content().string(containsString("Hello World")));
        } catch (Exception e) {
            log.error(e.getMessage(), e);
            fail(e.getMessage());
        }
    }

}
