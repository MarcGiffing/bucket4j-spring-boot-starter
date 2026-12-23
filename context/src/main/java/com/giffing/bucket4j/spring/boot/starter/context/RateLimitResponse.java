package com.giffing.bucket4j.spring.boot.starter.context;

import lombok.Data;
import com.giffing.bucket4j.spring.boot.starter.context.properties.FilterConfiguration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;

@Data
public class RateLimitResponse {

    private HttpStatusCode status;
    private final HttpHeaders headers = new HttpHeaders();
    private Object body;

    public static RateLimitResponse from(FilterConfiguration<?, ?> config) {
        var response = new RateLimitResponse();
        response.setStatus(config.getHttpStatusCode());
        if (config.isProblemDetail()) {
            response.setBody(ProblemDetail.forStatus(config.getHttpStatusCode()));
            response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        } else {
            response.setBody(config.getHttpResponseBody());
            if (config.getHttpResponseBody() != null) {
                response.getHeaders().set(HttpHeaders.CONTENT_TYPE, config.getHttpContentType());
            }
        }
        return response;
    }
}
