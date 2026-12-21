package com.giffing.bucket4j.spring.boot.starter.general.tests.filter.servlet;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes = ServletTestApplication.class, properties = {
        "bucket4j.filters[0].cache-name=buckets",
        "bucket4j.filters[0].url=^(/hello)$",
        "bucket4j.filters[0].dry-run=true",
        "bucket4j.filters[0].rate-limits[0].cache-key='dry-run'",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].capacity=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].time=1",
        "bucket4j.filters[0].rate-limits[0].bandwidths[0].unit=hours"
})
@AutoConfigureMockMvc
@DirtiesContext
class ServletDryRunTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void should_allow_rejected_requests_and_log_dry_run(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/hello")).andExpect(status().isOk());
        mockMvc.perform(get("/hello")).andExpect(status().isOk());

        assertThat(output).contains("dry-run; rate limit would reject request; filter:^(/hello)$");
    }
}
