package org.example.diplomskirad.properties;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.example.diplomskirad.entsoe.api.models.BiddingZone;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
@ConfigurationProperties("entsoe-api")
@Getter
@Setter
@ToString(exclude = "securityToken")
public class EntsoeApiProperties {

    private String baseUrl;
    private String securityToken;
    private List<BiddingZone> biddingZones;
}
