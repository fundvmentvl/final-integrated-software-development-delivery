package concurrent_reservation_service.controller;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ReleaseController {
    private final String release;
    public ReleaseController(@Value("${app.release}") String release) {
        this.release = release;
    }
    @GetMapping("/api/release")
    public Map<String, String> release() {
        return Map.of("application", "reservation-service", "release", release);
    }
}
