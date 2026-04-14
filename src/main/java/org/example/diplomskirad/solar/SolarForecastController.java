package org.example.diplomskirad.solar;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/solar-forecast")
public class SolarForecastController {

    private final SolarForecastService solarForecastService;

    public SolarForecastController(final SolarForecastService solarForecastService) {
        this.solarForecastService = solarForecastService;
    }

    @PostMapping
    public List<SolarForecastPoint> getSolarForecast(@RequestBody final SolarForecastRequest request) {
        return solarForecastService.getForecast(request);
    }

    @ExceptionHandler(SolarForecastException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public String handleForecastException(final SolarForecastException ex) {
        return ex.getMessage();
    }
}
