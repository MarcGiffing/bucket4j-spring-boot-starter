package com.giffing.bucket4j.spring.boot.starter.context;

public enum RefillSpeed {

    /**
     * Greedily regenerates tokens.
     * <p>
     * The tokens are refilled as soon as possible.
     */
    GREEDY,

    /**
     * Regenerates tokens in an interval manner.
     * <p>
     * The tokens refilled on the specific defined interval.
     */
    INTERVAL,

    /**
     * Regenerates tokens in an interval manner aligned to a fixed time of day (e.g. daily at 00:00).
     * <p>
     * The first refill is aligned to {@code timeOfFirstRefill} in {@code zone} of the bandwidth.
     */
    INTERVAL_ALIGNED,

}
