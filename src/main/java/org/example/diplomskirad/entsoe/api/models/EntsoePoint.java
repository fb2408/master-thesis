package org.example.diplomskirad.entsoe.api.models;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class EntsoePoint {

    @JacksonXmlProperty(localName = "position")
    private Long position;

    @JacksonXmlProperty(localName = "price.amount")
    private Double priceAmount;
}
