package com.giffing.bucket4j.spring.boot.starter.context;

import org.springframework.http.ProblemDetail;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

public final class RateLimitResponseBody {

    private RateLimitResponseBody() {
    }

    public static byte[] serialize(RateLimitResponse response, ObjectMapper mapper) {
        Object body = response.getBody();
        if (body instanceof String text) {
            return text.getBytes(StandardCharsets.UTF_8);
        }
        if (body instanceof ProblemDetail problem) {
            problem.setStatus(response.getStatus().value());
            Map<String, Object> fields = new LinkedHashMap<>();
            if (problem.getProperties() != null) {
                problem.getProperties().forEach((name, value) -> {
                    if (!name.equals("type") && !name.equals("title") && !name.equals("status")
                            && !name.equals("detail") && !name.equals("instance")) {
                        fields.put(name, value);
                    }
                });
            }
            fields.put("type", problem.getType() != null ? problem.getType() : "about:blank");
            if (problem.getTitle() != null) {
                fields.put("title", problem.getTitle());
            }
            fields.put("status", problem.getStatus());
            if (problem.getDetail() != null) {
                fields.put("detail", problem.getDetail());
            }
            if (problem.getInstance() != null) {
                fields.put("instance", problem.getInstance());
            }
            body = fields;
        }
        return mapper.writeValueAsBytes(body);
    }
}
