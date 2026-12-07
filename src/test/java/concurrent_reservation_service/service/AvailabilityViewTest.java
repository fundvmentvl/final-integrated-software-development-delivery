package concurrent_reservation_service.service;
import concurrent_reservation_service.audit.AsyncAuditService;
import concurrent_reservation_service.model.ReservationState;
import concurrent_reservation_service.notification.PromotionNotificationService;
import concurrent_reservation_service.persistence.ReservationStore;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class AvailabilityViewTest {
    ReservationService service;ReservationStore store;
    @BeforeEach void setup() {
        store=mock(ReservationStore.class);when(store.loadState()).thenReturn(ReservationState.empty());
        service=new ReservationService(mock(AsyncAuditService.class),store,mock(PromotionNotificationService.class));
    }
    @Test void cachedViewIsImmutableAndOldSnapshotRemainsStable() {
        var before=service.getAvailableSlots();assertSame(before,service.getAvailableSlots());
        assertThrows(UnsupportedOperationException.class,()->before.clear());
        var b=service.bookAppointment("SLOT-001","A");assertEquals(4,before.size());assertEquals(3,service.getAvailableSlots().size());
        assertEquals("SLOT-002",service.getAvailableSlots().getFirst().id());
        service.cancelReservation(b.id());assertEquals(4,service.getAvailableSlots().size());assertEquals("SLOT-001",service.getAvailableSlots().getFirst().id());
    }
    @Test void failedSaveDoesNotPublishUncommittedAvailability() {
        var before=service.getAvailableSlots();doThrow(new IllegalStateException("disk failure")).when(store).saveState(any());
        assertThrows(IllegalStateException.class,()->service.bookAppointment("SLOT-001","A"));
        assertSame(before,service.getAvailableSlots());assertEquals(4,service.getAvailableSlots().size());
    }
    @Test void promotionDoesNotBrieflyPublishAnAvailableSlot() {
        var b=service.bookAppointment("SLOT-001","A");service.joinWaitlist("SLOT-001","B");service.cancelReservation(b.id());
        assertEquals(3,service.getAvailableSlots().size());assertTrue(service.getAvailableSlots().stream().noneMatch(x->x.id().equals("SLOT-001")));
    }
}
