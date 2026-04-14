package org.example.diplomskirad.battery;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

public record BatteryOptimizationResult(
        List<SchedulePoint> schedule
) {
    public record SchedulePoint(
            long ts,
            Map<String, Double> values
    ) {}
}
