package concurrent_reservation_service.controller;
import concurrent_reservation_service.audit.AsyncAuditService;
import concurrent_reservation_service.model.ReservationState;
import concurrent_reservation_service.notification.PromotionNotificationService;
import concurrent_reservation_service.persistence.ReservationStore;
import concurrent_reservation_service.service.ReservationService;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class QueueSummaryTest {
    @Test void queueSummaryChangesAfterPromotionAndHandlesEmptyQueue() {
        var store=mock(ReservationStore.class);when(store.loadState()).thenReturn(ReservationState.empty());
        var notices=mock(PromotionNotificationService.class);
        var service=new ReservationService(mock(AsyncAuditService.class),store,notices);
        var controller=new WaitlistController(service,notices);
        assertEquals(0,controller.summary("SLOT-001").queuedCount());assertNull(controller.summary("SLOT-001").nextWaiterId());
        var booking=service.bookAppointment("SLOT-001","Owner");
        var first=service.joinWaitlist("SLOT-001","First");var second=service.joinWaitlist("SLOT-001","Second");
        assertEquals(2,controller.summary("SLOT-001").queuedCount());assertEquals(first.id(),controller.summary("SLOT-001").nextWaiterId());
        service.cancelReservation(booking.id());
        assertEquals(1,controller.summary("SLOT-001").queuedCount());assertEquals(second.id(),controller.summary("SLOT-001").nextWaiterId());
        service.leaveWaitlist(second.id());assertNull(controller.summary("SLOT-001").nextWaiterId());
    }
}
