package concurrent_reservation_service.controller;

import concurrent_reservation_service.audit.AsyncAuditService;
import concurrent_reservation_service.persistence.ReservationStore;
import concurrent_reservation_service.service.ReservationService;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AvailabilityControllerTest {
    @Test
    void summaryTracksBookingAndHandlesNoAvailability() {
        ReservationStore store = mock(ReservationStore.class);
        when(store.loadState()).thenReturn(concurrent_reservation_service.model.ReservationState.empty());
        var service = new ReservationService(mock(AsyncAuditService.class), store, mock(concurrent_reservation_service.notification.PromotionNotificationService.class));
        var controller = new AvailabilityController(service);
        assertEquals(4, controller.availability().get("availableCount"));
        assertEquals(service.getAvailableSlots().getFirst(), controller.availability().get("nextAvailable"));
        service.bookAppointment("SLOT-001", "Test");
        assertEquals(3, controller.availability().get("availableCount"));
        assertEquals("SLOT-002", ((concurrent_reservation_service.model.AppointmentSlot) controller.availability().get("nextAvailable")).id());
        for (String id : List.of("SLOT-002", "SLOT-003", "SLOT-004")) service.bookAppointment(id, "Test");
        assertEquals(0, controller.availability().get("availableCount"));
        assertNull(controller.availability().get("nextAvailable"));
    }
}
