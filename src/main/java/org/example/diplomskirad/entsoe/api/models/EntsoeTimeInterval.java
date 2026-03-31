package org.example.diplomskirad.entsoe.api.models;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class EntsoeTimeInterval {

    @JacksonXmlProperty(localName = "start")
    private LocalDateTime start;

    @JacksonXmlProperty(localName = "end")
    private LocalDateTime end;
}
