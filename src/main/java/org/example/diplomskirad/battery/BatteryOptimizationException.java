package org.example.diplomskirad.battery;

public class BatteryOptimizationException extends RuntimeException {
    public BatteryOptimizationException(final String message) {
        super(message);
    }
    public BatteryOptimizationException(final String message, final Throwable cause) {
        super(message, cause);
    }
}
