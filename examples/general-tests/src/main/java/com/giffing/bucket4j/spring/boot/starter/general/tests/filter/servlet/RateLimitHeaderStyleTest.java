package com.giffing.bucket4j.spring.boot.starter.general.tests.filter.servlet;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "bucket4j.header-style=ietf",
        "bucket4j.filters[0].cache-name=buckets",
        "bucket4j.filters[0].url=^(/hello).*",
        "bucket4j.filters[0].header-style=legacy",
        "bucket4j.filters[0].rate-limits[0].cache-key='servlet-header-style-hello'",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].capacity=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].time=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].unit=minutes",
        "bucket4j.filters[1].cache-name=buckets",
        "bucket4j.filters[1].url=^(/world).*",
        "bucket4j.filters[1].rate-limits[0].cache-key='servlet-header-style-world'",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].id=per-minute",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].capacity=2",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].time=1",
        "bucket4j.filters[1].rate-limits[0].bandwidths[0].unit=minutes",
})
@AutoConfigureMockMvc
@DirtiesContext
public class RateLimitHeaderStyleTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void should_set_legacy_headers_and_retry_after_when_filter_overrides_style() throws Exception {
        mockMvc.perform(get("/hello"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Rate-Limit-Remaining", "0"))
                .andExpect(header().doesNotExist("RateLimit"));

        mockMvc.perform(get("/hello"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("X-Rate-Limit-Retry-After-Seconds", matchesPattern("\\d+")))
                .andExpect(header().string("Retry-After", matchesPattern("[1-9]\\d*")))
                .andExpect(header().doesNotExist("RateLimit-Policy"));
    }

    @Test
    void should_set_ietf_headers_from_global_style() throws Exception {
        mockMvc.perform(get("/world"))
                .andExpect(status().isOk())
                .andExpect(header().string("RateLimit-Policy", "\"per-minute\";q=2;w=60"))
                .andExpect(header().string("RateLimit", matchesPattern("\"per-minute\";a=1;w=\\d+")))
                .andExpect(header().doesNotExist("X-Rate-Limit-Remaining"));
        mockMvc.perform(get("/world"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/world"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("RateLimit", matchesPattern("\"per-minute\";a=0;w=\\d+")))
                .andExpect(header().string("Retry-After", matchesPattern("[1-9]\\d*")))
                .andExpect(header().doesNotExist("X-Rate-Limit-Retry-After-Seconds"));
    }
}
