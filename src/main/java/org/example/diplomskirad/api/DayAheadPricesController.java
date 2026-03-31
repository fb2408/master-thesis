package org.example.diplomskirad.api;

import org.example.diplomskirad.entsoe.api.EntsoeApiClient;
import org.example.diplomskirad.entsoe.api.models.BiddingZone;
import org.example.diplomskirad.entsoe.api.models.DayAheadPricePoint;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/day-ahead-prices")
public class DayAheadPricesController {

    private final EntsoeApiClient entsoeApiClient;

    public DayAheadPricesController(final EntsoeApiClient entsoeApiClient) {
        this.entsoeApiClient = entsoeApiClient;
    }

    @GetMapping
    public List<DayAheadPricePoint> getDayAheadPrices(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) final LocalDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) final LocalDateTime to,
            @RequestParam(defaultValue = "CROATIA") final BiddingZone zone) {
        return entsoeApiClient.fetchDayAheadPrices(zone, from, to);
    }
}
