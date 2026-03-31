package org.example.diplomskirad.entsoe.api.models;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlElementWrapper;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class EntsoeTimeSeries {

    @JacksonXmlProperty(localName = "currency_Unit.name")
    private String currencyUnitName;

    @JacksonXmlProperty(localName = "Period")
    @JacksonXmlElementWrapper(useWrapping = false)
    private List<EntsoePeriod> periods;
}
