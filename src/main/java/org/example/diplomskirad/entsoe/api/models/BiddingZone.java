package org.example.diplomskirad.entsoe.api.models;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.time.ZoneId;

@Getter
@RequiredArgsConstructor
public enum BiddingZone {

    CROATIA("10YHR-HEP------M", ZoneId.of("Europe/Zagreb"));

    private final String eicCode;
    private final ZoneId zoneId;
}
