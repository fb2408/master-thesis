package org.example.diplomskirad.battery;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.example.diplomskirad.entsoe.api.models.DataResolution;
import org.example.diplomskirad.entsoe.api.models.DayAheadPricePoint;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class BatteryOptimizationService {

    @Value("${solar.forecast.python.executable:python3}")
    private String pythonExecutable;

    @Value("${battery.optimization.script.path:scripts/da_battery_optimization.py}")
    private String scriptPath;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Cacheable("batteryOptimization")
    public BatteryOptimizationResult optimize(final BatteryOptimizationRequest request) {
        final Map<String, Object> input = buildPythonInput(request);

        try {
            final String inputJson = objectMapper.writeValueAsString(input);
            log.debug("Running battery optimization, input size={} chars", inputJson.length());

            final ProcessBuilder pb = new ProcessBuilder(pythonExecutable, scriptPath);
            pb.redirectErrorStream(false);

            final Process process = pb.start();

            try (OutputStream stdin = process.getOutputStream()) {
                stdin.write(inputJson.getBytes(StandardCharsets.UTF_8));
            }

            final String stdout = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            final String stderr = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
            final int exitCode = process.waitFor();

            if (exitCode != 0) {
                log.error("Battery optimization script exited {}: {}", exitCode, stderr);
                throw new BatteryOptimizationException("Battery optimization failed (exit %d): %s".formatted(exitCode, stderr));
            }

            return objectMapper.readValue(stdout, BatteryOptimizationResult.class);

        } catch (IOException | InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BatteryOptimizationException("Failed to execute battery optimization script", e);
        }
    }

    private Map<String, Object> buildPythonInput(final BatteryOptimizationRequest req) {
        final Map<String, Object> input = new LinkedHashMap<>();

        input.put("tariff_model", req.tariffModel());

        input.put("battery", Map.of(
                "power_kw",        req.battery().powerKw(),
                "capacity_kwh",    req.battery().capacityKwh(),
                "initial_soc_kwh", req.battery().initialSocKwh()
        ));

        input.put("grid_connection", Map.of(
                "import_kw", req.gridConnection().importKw(),
                "export_kw", req.gridConnection().exportKw()
        ));

        // Solar: ts ms → s, kW → W
        final List<Map<String, Object>> solarList = req.solarForecast().stream()
                .map(p -> Map.<String, Object>of(
                        "ts",     p.ts() / 1000L,
                        "values", Map.of("inverterAcPower", p.inverterAcPower() * 1000.0)
                ))
                .toList();
        input.put("solar_forecast", solarList);

        // Prices: expand hourly (PT60M) to 4 × 15-min intervals; ts from LocalDateTime UTC → epoch s
        final List<Map<String, Object>> priceList = new ArrayList<>();
        for (final DayAheadPricePoint p : req.prices()) {
            final long baseSeconds = p.timeStart().toEpochSecond(ZoneOffset.UTC);
            final int slots = p.resolution() == DataResolution.PT60M ? 4 : 1;
            for (int i = 0; i < slots; i++) {
                priceList.add(Map.of(
                        "ts_start",      baseSeconds + (long) i * 900,
                        "price_eur_mwh", p.price()
                ));
            }
        }
        input.put("cropex_prices", priceList);

        return input;
    }
}
