package concurrent_reservation_service.model;
import java.util.List;
public record ReservationState(List<Reservation> reservations, List<WaitlistEntry> waitlist) {
    public ReservationState {
        reservations = List.copyOf(reservations);
        waitlist = List.copyOf(waitlist);
    }
    public static ReservationState empty() { return new ReservationState(List.of(), List.of()); }
}
