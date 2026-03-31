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
public class EntsoePeriod {

    @JacksonXmlProperty(localName = "timeInterval")
    private EntsoeTimeInterval timeInterval;

    @JacksonXmlProperty(localName = "resolution")
    private DataResolution resolution;

    @JacksonXmlProperty(localName = "Point")
    @JacksonXmlElementWrapper(useWrapping = false)
    private List<EntsoePoint> points;
}
