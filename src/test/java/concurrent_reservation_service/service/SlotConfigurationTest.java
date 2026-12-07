package concurrent_reservation_service.service;
import concurrent_reservation_service.audit.AsyncAuditService;
import concurrent_reservation_service.model.ReservationState;
import concurrent_reservation_service.notification.PromotionNotificationService;
import concurrent_reservation_service.persistence.ReservationStore;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class SlotConfigurationTest {
    ReservationService service(int count) {
        var store=mock(ReservationStore.class);when(store.loadState()).thenReturn(ReservationState.empty());
        return new ReservationService(mock(AsyncAuditService.class),store,mock(PromotionNotificationService.class),count);
    }
    @Test void configuredSlotsRemainChronologicalAcrossDays() {
        var slots=service(1000).getAvailableSlots();assertEquals(1000,slots.size());assertEquals("SLOT-001",slots.getFirst().id());
        for(int i=1;i<slots.size();i++) {
            var prev=slots.get(i-1);var next=slots.get(i);
            assertTrue(!next.date().atTime(next.startTime()).isBefore(prev.date().atTime(prev.startTime())));
        }
    }
    @Test void invalidWorkloadSizeRejected() {
        assertThrows(IllegalArgumentException.class,()->service(0));assertThrows(IllegalArgumentException.class,()->service(10001));
    }
}
