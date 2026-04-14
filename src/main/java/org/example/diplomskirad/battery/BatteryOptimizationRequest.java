package org.example.diplomskirad.battery;

import org.example.diplomskirad.entsoe.api.models.DayAheadPricePoint;
import org.example.diplomskirad.solar.SolarForecastPoint;

import java.util.List;

public record BatteryOptimizationRequest(
        String tariffModel,
        BatterySpec battery,
        GridSpec gridConnection,
        List<SolarForecastPoint> solarForecast,
        List<DayAheadPricePoint> prices
) {
    public record BatterySpec(double powerKw, double capacityKwh, double initialSocKwh) {}
    public record GridSpec(double importKw, double exportKw) {}
}
