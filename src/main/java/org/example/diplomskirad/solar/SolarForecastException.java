package org.example.diplomskirad.solar;

public class SolarForecastException extends RuntimeException {
    public SolarForecastException(String message) {
        super(message);
    }
    public SolarForecastException(String message, Throwable cause) {
        super(message, cause);
    }
}
