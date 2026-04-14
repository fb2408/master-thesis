package org.example.diplomskirad.entsoe.api;
import lombok.extern.slf4j.Slf4j;
import org.example.diplomskirad.entsoe.api.models.BiddingZone;
import org.example.diplomskirad.entsoe.api.models.DataResolution;
import org.example.diplomskirad.entsoe.api.models.DayAheadPricePoint;
import org.example.diplomskirad.entsoe.api.models.MarketProvider;
import org.example.diplomskirad.entsoe.api.models.PublicationMarketDocument;
import org.example.diplomskirad.exceptions.EntsoeApiFetchingDataException;
import org.example.diplomskirad.properties.EntsoeApiProperties;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.converter.xml.MappingJackson2XmlHttpMessageConverter;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Slf4j
@Component
public class EntsoeApiClient implements MarketClient{

    private static final DateTimeFormatter ENTSOE_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmm");
    private static final String DOCUMENT_TYPE = "A44";
    private static final String CONTRACT_TYPE = "A01";

    private final RestClient restClient;
    private final EntsoeApiProperties properties;

    public EntsoeApiClient(final EntsoeApiProperties properties) {
        this.properties = properties;
        this.restClient = RestClient.builder()
                .baseUrl(properties.getBaseUrl())
                .messageConverters(converters -> converters.add(0, new MappingJackson2XmlHttpMessageConverter()))
                .build();
    }

    @Override
    public MarketProvider getProvider() {
        return MarketProvider.ENTSOE;
    }

    @Cacheable(value = "dayAheadPrices", key = "#biddingZone + '_' + #from + '_' + #to")
    @Override
    public List<DayAheadPricePoint> fetchDayAheadPrices(final BiddingZone biddingZone, final LocalDateTime from, final LocalDateTime to) {
        final String eicCode = biddingZone.getEicCode();
        final String periodStartStr = from.format(ENTSOE_DATE_FORMAT);
        final String periodEndStr = to.format(ENTSOE_DATE_FORMAT);

        log.debug("Fetching ENTSOE day-ahead prices for zone={} period={}/{}", eicCode, periodStartStr, periodEndStr);

        final PublicationMarketDocument document = restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/api")
                        .queryParam("documentType", DOCUMENT_TYPE)
                        .queryParam("contract_MarketAgreement.type", CONTRACT_TYPE)
                        .queryParam("in_Domain", eicCode)
                        .queryParam("out_Domain", eicCode)
                        .queryParam("periodStart", periodStartStr)
                        .queryParam("periodEnd", periodEndStr)
                        .queryParam("securityToken", properties.getSecurityToken())
                        .build())
                .retrieve()
                .onStatus(HttpStatusCode::isError, (request, response) -> {
                    throw new EntsoeApiFetchingDataException(
                            "ENTSOE API error: HTTP %d for zone=%s".formatted(response.getStatusCode().value(), eicCode));
                })
                .body(PublicationMarketDocument.class);

        if (document == null) {
            throw new EntsoeApiFetchingDataException("ENTSOE API error: No response for zone=" + eicCode);
        }
        return parseResponse(document);
    }

    private List<DayAheadPricePoint> parseResponse(final PublicationMarketDocument document) {
        if (document.getTimeSeries() == null) {
            return List.of();
        }
        return document.getTimeSeries().stream()
                .flatMap(ts -> ts.getPeriods().stream()
                        .flatMap(period -> period.getPoints().stream()
                                .map(point -> new DayAheadPricePoint(
                                        parseTimestamp(period.getTimeInterval().getStart(), period.getResolution(), point.getPosition()),
                                        point.getPriceAmount(),
                                        ts.getCurrencyUnitName(),
                                        period.getResolution()))))
                .toList();
    }

    private LocalDateTime parseTimestamp(final LocalDateTime periodStart, final DataResolution resolution, final Long position) {
        return periodStart.plusSeconds((position - 1) * resolution.getDuration().getSeconds());
    }
}

