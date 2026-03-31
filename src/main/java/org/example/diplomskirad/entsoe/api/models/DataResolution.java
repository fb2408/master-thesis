package org.example.diplomskirad.entsoe.api.models;

import lombok.Getter;

import java.time.Duration;

@Getter
public enum DataResolution {
    PT15M(Duration.ofMinutes(15)),
    PT60M(Duration.ofMinutes(60));
    private final Duration duration;

    DataResolution(Duration duration) {
        this.duration = duration;
    }

}
