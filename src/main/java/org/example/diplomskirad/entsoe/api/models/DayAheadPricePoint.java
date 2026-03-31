package org.example.diplomskirad.entsoe.api.models;

import java.time.LocalDateTime;

public record DayAheadPricePoint(LocalDateTime timeStart, double price, String currency, DataResolution resolution) {
}
