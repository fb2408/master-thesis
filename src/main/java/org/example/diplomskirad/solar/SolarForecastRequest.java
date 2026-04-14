package org.example.diplomskirad.solar;

public record SolarForecastRequest(
        double lat,
        double lon,
        double capacityKw,
        double tilt,
        double azimuth,
        double efficiency,
        double losses
) {
    public SolarForecastRequest {
        if (efficiency == 0) efficiency = 0.20;
        if (losses == 0)     losses     = 0.14;
    }
}
