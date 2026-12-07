package concurrent_reservation_service.persistence;
import concurrent_reservation_service.model.ReservationState;
public interface ReservationStore {
    ReservationState loadState();
    void saveState(ReservationState state);
}
