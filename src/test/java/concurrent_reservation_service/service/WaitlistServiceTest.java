package concurrent_reservation_service.service;
import concurrent_reservation_service.audit.AsyncAuditService;
import concurrent_reservation_service.model.*;
import concurrent_reservation_service.notification.PromotionNotificationService;
import concurrent_reservation_service.persistence.ReservationStore;
import org.junit.jupiter.api.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class WaitlistServiceTest {
    ReservationService service; ReservationStore store; PromotionNotificationService notices;
    @BeforeEach void setup() {
        store=mock(ReservationStore.class); notices=mock(PromotionNotificationService.class);
        when(store.loadState()).thenReturn(ReservationState.empty());
        service=new ReservationService(mock(AsyncAuditService.class),store,notices);
    }
    @Test void cancellationPromotesFirstWaiterAndKeepsSlotOccupied() {
        var booked=service.bookAppointment("SLOT-001","Original");
        service.joinWaitlist("SLOT-001","First"); service.joinWaitlist("SLOT-001","Second");
        service.cancelReservation(booked.id());
        assertThrows(IllegalArgumentException.class,()->service.getReservation(booked.id()));
        var promoted=service.getAllReservations().getFirst();
        assertEquals("First",promoted.customerName()); assertEquals(3,service.getAvailableSlots().size());
        assertEquals("Second",service.getWaitlist("SLOT-001").getFirst().customerName());
        verify(notices).notifyPromotion(promoted);
    }
    @Test void cancellingPromotedBookingAdvancesQueueAgain() {
        var b=service.bookAppointment("SLOT-001","Original");
        service.joinWaitlist("SLOT-001","First");service.joinWaitlist("SLOT-001","Second");
        service.cancelReservation(b.id());service.cancelReservation(service.getAllReservations().getFirst().id());
        assertEquals("Second",service.getAllReservations().getFirst().customerName());
        assertTrue(service.getWaitlist("SLOT-001").isEmpty());
    }
    @Test void freeSlotCannotBeWaitlisted() {
        assertThrows(IllegalStateException.class,()->service.joinWaitlist("SLOT-001","A"));
    }
    @Test void invalidSlotAndNameRejected() {
        service.bookAppointment("SLOT-001","Original");
        assertThrows(IllegalArgumentException.class,()->service.joinWaitlist("INVALID","A"));
        assertThrows(IllegalArgumentException.class,()->service.joinWaitlist("SLOT-001"," "));
        assertThrows(IllegalArgumentException.class,()->service.joinWaitlist("SLOT-001","A".repeat(81)));
        assertThrows(IllegalArgumentException.class,()->service.bookAppointment("SLOT-002","Injected\nLog"));
        assertNotNull(service.joinWaitlist("SLOT-001","A".repeat(80)));
    }
    @Test void duplicateWaiterNormalizedForWhitespaceAndCase() {
        service.bookAppointment("SLOT-001","Original");service.joinWaitlist("SLOT-001","Alice");
        assertThrows(IllegalStateException.class,()->service.joinWaitlist("SLOT-001"," alice "));
    }
    @Test void leavingQueuePreventsPromotion() {
        var b=service.bookAppointment("SLOT-001","Original");
        var w=service.joinWaitlist("SLOT-001","A");service.leaveWaitlist(w.id());service.cancelReservation(b.id());
        assertEquals(4,service.getAvailableSlots().size());verifyNoInteractions(notices);
        assertThrows(IllegalArgumentException.class,()->service.leaveWaitlist(w.id()));
    }
    @Test void failedPromotionSavePreservesOriginalAndQueue() {
        var b=service.bookAppointment("SLOT-001","Original");var w=service.joinWaitlist("SLOT-001","A");
        doThrow(new IllegalStateException("disk failure")).when(store).saveState(any());
        assertThrows(IllegalStateException.class,()->service.cancelReservation(b.id()));
        assertEquals(b,service.getReservation(b.id()));assertEquals(List.of(w),service.getWaitlist("SLOT-001"));
        verifyNoInteractions(notices);
    }
    @Test void failedBookingAndJoinDoNotPublishState() {
        doThrow(new IllegalStateException("disk failure")).when(store).saveState(any());
        assertThrows(IllegalStateException.class,()->service.bookAppointment("SLOT-001","A"));
        assertEquals(4,service.getAvailableSlots().size());
        doNothing().when(store).saveState(any());service.bookAppointment("SLOT-001","A");
        doThrow(new IllegalStateException("disk failure")).when(store).saveState(any());
        assertThrows(IllegalStateException.class,()->service.joinWaitlist("SLOT-001","B"));
        assertTrue(service.getWaitlist("SLOT-001").isEmpty());
    }
    @Test void queueForAnotherSlotIsNotPromoted() {
        var a=service.bookAppointment("SLOT-001","A");service.bookAppointment("SLOT-002","B");
        service.joinWaitlist("SLOT-002","C");service.cancelReservation(a.id());
        assertEquals(1,service.getWaitlist("SLOT-002").size());verifyNoInteractions(notices);
    }
    @Test void simultaneousCancellationPromotesOnlyOnce() throws Exception {
        var b=service.bookAppointment("SLOT-001","Original");
        service.joinWaitlist("SLOT-001","First");service.joinWaitlist("SLOT-001","Second");
        var start=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(16)) {
            List<Future<Boolean>> jobs=new ArrayList<>();
            for(int i=0;i<16;i++)jobs.add(pool.submit(()->{ start.await();try {service.cancelReservation(b.id());return true;}catch(IllegalArgumentException ex){return false;} }));
            start.countDown();int succeeded=0;for(var f:jobs)if(f.get(5,TimeUnit.SECONDS))succeeded++;
            assertEquals(1,succeeded);assertEquals(1,service.getAllReservations().size());
            assertEquals("First",service.getAllReservations().getFirst().customerName());
            assertEquals(1,service.getWaitlist("SLOT-001").size());verify(notices,times(1)).notifyPromotion(any());
        }
    }
    @Test void simultaneousDuplicateWaitersHaveOneWinner() throws Exception {
        service.bookAppointment("SLOT-001","Original");var start=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(12)) {
            List<Future<Boolean>> jobs=new ArrayList<>();
            for(int i=0;i<12;i++)jobs.add(pool.submit(()->{start.await();try{service.joinWaitlist("SLOT-001","Same");return true;}catch(IllegalStateException ex){return false;}}));
            start.countDown();int winners=0;for(var f:jobs)if(f.get(5,TimeUnit.SECONDS))winners++;
            assertEquals(1,winners);assertEquals(1,service.getWaitlist("SLOT-001").size());
        }
    }
    @Test void restoredStateKeepsQueueOrder() {
        var b=service.bookAppointment("SLOT-001","Original");
        var first=service.joinWaitlist("SLOT-001","First");var second=service.joinWaitlist("SLOT-001","Second");
        when(store.loadState()).thenReturn(new ReservationState(List.of(b),List.of(first,second)));
        var restored=new ReservationService(mock(AsyncAuditService.class),store,notices);
        restored.cancelReservation(b.id());assertEquals("First",restored.getAllReservations().getFirst().customerName());
    }
    @Test void rejectsDuplicateSlotOnLoad() {
        var b=service.bookAppointment("SLOT-001","A");
        var duplicate=new Reservation("other",b.appointmentSlotId(),"B",b.createdAt());
        when(store.loadState()).thenReturn(new ReservationState(List.of(b,duplicate),List.of()));
        assertThrows(IllegalStateException.class,()->new ReservationService(mock(AsyncAuditService.class),store,notices));
    }
}
