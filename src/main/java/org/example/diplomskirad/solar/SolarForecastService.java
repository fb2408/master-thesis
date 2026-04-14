package org.example.diplomskirad.solar;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Slf4j
@Service
public class SolarForecastService {

    @Value("${solar.forecast.python.executable:python3}")
    private String pythonExecutable;

    @Value("${solar.forecast.script.path:scripts/solar_forecast.py}")
    private String scriptPath;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Cacheable("solarForecast")
    public List<SolarForecastPoint> getForecast(final SolarForecastRequest request) {
        final List<String> command = List.of(
                pythonExecutable, scriptPath,
                "--lat",         String.valueOf(request.lat()),
                "--lon",         String.valueOf(request.lon()),
                "--capacity-kw", String.valueOf(request.capacityKw()),
                "--tilt",        String.valueOf(request.tilt()),
                "--azimuth",     String.valueOf(request.azimuth()),
                "--efficiency",  String.valueOf(request.efficiency()),
                "--losses",      String.valueOf(request.losses())
        );

        log.debug("Running solar forecast script: {}", command);

        final ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(false);

        try {
            final Process process = pb.start();
            final String stdout = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            final String stderr = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
            final int exitCode  = process.waitFor();

            if (exitCode != 0) {
                log.error("Solar forecast script exited with code {}: {}", exitCode, stderr);
                throw new SolarForecastException("Solar forecast script failed (exit %d): %s".formatted(exitCode, stderr));
            }

            return objectMapper.readValue(stdout, new TypeReference<>() {});

        } catch (IOException | InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SolarForecastException("Failed to execute solar forecast script", e);
        }
    }
}
