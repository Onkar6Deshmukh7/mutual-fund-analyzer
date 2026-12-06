package dev.mfanalyzer.api;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
public class AppConfigController {
    @Value("${app.sample-only:false}") private boolean sampleOnly;
    @Value("${app.ephemeral:false}") private boolean ephemeral;
    @GetMapping("/api/config")
    public Map<String,Boolean> config() { return Map.of("sampleOnly", sampleOnly, "ephemeral", ephemeral); }
}
