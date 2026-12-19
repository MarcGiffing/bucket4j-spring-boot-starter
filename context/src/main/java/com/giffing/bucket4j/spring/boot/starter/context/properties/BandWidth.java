package com.giffing.bucket4j.spring.boot.starter.context.properties;

import com.giffing.bucket4j.spring.boot.starter.context.RefillSpeed;
import com.giffing.bucket4j.spring.boot.starter.context.constraintvalidations.ValidBandWidthRefill;
import com.giffing.bucket4j.spring.boot.starter.context.constraintvalidations.ValidDurationChronoUnit;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.*;
import org.springframework.util.StringUtils;

import java.io.Serializable;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/**
 * Configures the rate of data which should be transferred.
 *
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PACKAGE)
@ValidBandWidthRefill
public class BandWidth implements Serializable {

    private String id;

    public void setId(String id) {
        if (StringUtils.hasText(id)) {
            this.id = id.trim();
        }
    }

    @Positive
    private long capacity;

    @Min(1)
    private Long refillCapacity;

    @Positive
    private long time;

    @NotNull
    @ValidDurationChronoUnit
    private ChronoUnit unit;

    @PositiveOrZero
    private Long initialCapacity;

    @NotNull
    @Builder.Default
    private RefillSpeed refillSpeed = RefillSpeed.GREEDY;

    /**
     * Only for {@link RefillSpeed#INTERVAL_ALIGNED}: the time of day to which the refills are aligned (default 00:00).
     */
    private LocalTime timeOfFirstRefill;

    /**
     * Only for {@link RefillSpeed#INTERVAL_ALIGNED}: the time zone of {@link #timeOfFirstRefill} (default UTC).
     */
    private ZoneId zone;

    /**
     * Only for {@link RefillSpeed#INTERVAL_ALIGNED}: a new bucket gets only the proportional amount of tokens
     * for the remaining time until the next refill. Can't be combined with {@link #initialCapacity}.
     */
    private boolean adaptiveInitialTokens;

    public static class BandWidthBuilder {
        public BandWidthBuilder id(String id) {
            if (StringUtils.hasText(id)) {
                this.id = id.trim();
            }
            return this;
        }
    }
}
