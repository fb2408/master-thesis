package org.example.diplomskirad.entsoe.api;

import org.example.diplomskirad.entsoe.api.models.BiddingZone;
import org.example.diplomskirad.entsoe.api.models.DayAheadPricePoint;
import org.example.diplomskirad.entsoe.api.models.MarketProvider;

import java.time.LocalDateTime;
import java.util.List;

public interface MarketClient {

    MarketProvider getProvider();

    /**
     * Fetches day-ahead prices from the market for the given bidding zone and UTC time window.
     *
     * @param biddingZone the bidding zone
     * @param from        period start in UTC
     * @param to          period end in UTC
     * @return list of price points with UTC timestamps
     */
    List<DayAheadPricePoint> fetchDayAheadPrices(BiddingZone biddingZone, LocalDateTime from, LocalDateTime to);
}

