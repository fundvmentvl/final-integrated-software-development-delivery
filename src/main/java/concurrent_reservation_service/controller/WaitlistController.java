package concurrent_reservation_service.controller;
import concurrent_reservation_service.model.*;
import concurrent_reservation_service.service.ReservationService;
import concurrent_reservation_service.notification.PromotionNotificationService;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import java.util.List;
@RestController
@RequestMapping("/api")
public class WaitlistController {
    private final ReservationService service;
    private final PromotionNotificationService notices;
    public WaitlistController(ReservationService service, PromotionNotificationService notices) { this.service=service; this.notices=notices; }
    public record WaitRequest(String slotId, String customerName) {}
    @PostMapping("/waitlist") @ResponseStatus(HttpStatus.CREATED)
    public WaitlistEntry join(@RequestBody WaitRequest request) { return service.joinWaitlist(request.slotId(), request.customerName()); }
    @GetMapping("/waitlist") public List<WaitlistEntry> list(@RequestParam String slotId) { return service.getWaitlist(slotId); }
    public record QueueSummary(String slotId, int queuedCount, String nextWaiterId) {}
    @GetMapping("/waitlist/summary")
    public QueueSummary summary(@RequestParam String slotId) {
        var entries=service.getWaitlist(slotId);
        return new QueueSummary(slotId, entries.size(), entries.isEmpty() ? null : entries.getFirst().id());
    }
    @DeleteMapping("/waitlist/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@PathVariable String id) { service.leaveWaitlist(id); }
    @GetMapping("/reservations") public List<Reservation> reservations() { return service.getAllReservations(); }
    @GetMapping("/notifications") public List<PromotionNotificationService.Notice> notifications() { return notices.recent(); }
}
