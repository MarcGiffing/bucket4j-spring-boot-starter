package com.giffing.bucket4j.spring.boot.starter.context.properties;

import com.giffing.bucket4j.spring.boot.starter.context.RefillSpeed;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BandWidthBindingTest {

    @Test
    void should_bind_aligned_refill_properties() {
        var source = new MapConfigurationPropertySource(Map.of(
                "bandwidth.refill-speed", "interval_aligned",
                "bandwidth.time-of-first-refill", "06:30",
                "bandwidth.zone", "Europe/Berlin",
                "bandwidth.adaptive-initial-tokens", "true"));

        var bandWidth = new Binder(source).bind("bandwidth", BandWidth.class).get();

        assertThat(bandWidth.getRefillSpeed()).isEqualTo(RefillSpeed.INTERVAL_ALIGNED);
        assertThat(bandWidth.getTimeOfFirstRefill()).isEqualTo(LocalTime.of(6, 30));
        assertThat(bandWidth.getZone()).isEqualTo(ZoneId.of("Europe/Berlin"));
        assertThat(bandWidth.isAdaptiveInitialTokens()).isTrue();
    }
}
