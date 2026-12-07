package concurrent_reservation_service.controller;

import concurrent_reservation_service.model.AppointmentSlot;
import concurrent_reservation_service.service.ReservationService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AvailabilityController {
    private final ReservationService service;
    public AvailabilityController(ReservationService service) { this.service = service; }
    @GetMapping("/api/availability")
    public Map<String, Object> availability() {
        var slots = service.getAvailableSlots();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("availableCount", slots.size());
        result.put("nextAvailable", slots.isEmpty() ? null : slots.getFirst());
        return result;
    }
}
