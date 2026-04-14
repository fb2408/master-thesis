package org.example.diplomskirad.battery;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/battery-optimization")
public class BatteryOptimizationController {

    private final BatteryOptimizationService service;

    public BatteryOptimizationController(final BatteryOptimizationService service) {
        this.service = service;
    }

    @PostMapping
    public BatteryOptimizationResult optimize(@RequestBody final BatteryOptimizationRequest request) {
        final var result =  service.optimize(request);
        System.out.println(result);
        return result;
    }

    @ExceptionHandler(BatteryOptimizationException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public String handleException(final BatteryOptimizationException ex) {
        return ex.getMessage();
    }
}
