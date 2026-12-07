package concurrent_reservation_service.notification;
import concurrent_reservation_service.model.Reservation;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
@Service
public class PromotionNotificationService {
    private final Deque<Notice> notices = new ArrayDeque<>();
    public record Notice(String reservationId, String slotId, String type, String thread, LocalDateTime processedAt) {}
    @Async("taskExecutor")
    public CompletableFuture<Notice> notifyPromotion(Reservation reservation) {
        var notice = new Notice(reservation.id(), reservation.appointmentSlotId(),
                "SIMULATED_PROMOTION_NOTICE", Thread.currentThread().getName(), LocalDateTime.now());
        synchronized (notices) {
            if (notices.size() == 100) notices.removeFirst();
            notices.addLast(notice);
        }
        System.out.println("[PROMOTION NOTICE] reservation=" + notice.reservationId() + " thread=" + notice.thread());
        return CompletableFuture.completedFuture(notice);
    }
    public List<Notice> recent() { synchronized (notices) { return List.copyOf(notices); } }
}
