package com.jobscheduler.common;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/** All timestamps in this system are stored and compared in UTC. */
public final class TimeUtil {
    private TimeUtil() {}

    public static LocalDateTime nowUtc() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    public static Instant toInstant(LocalDateTime t) {
        return t == null ? null : t.toInstant(ZoneOffset.UTC);
    }

    public static LocalDateTime fromInstant(Instant i) {
        return LocalDateTime.ofInstant(i, ZoneOffset.UTC);
    }
}
