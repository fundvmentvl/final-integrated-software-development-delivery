package concurrent_reservation_service.service;
import concurrent_reservation_service.audit.AsyncAuditService;
import concurrent_reservation_service.model.*;
import concurrent_reservation_service.notification.PromotionNotificationService;
import concurrent_reservation_service.persistence.ReservationStore;
import org.springframework.stereotype.Service;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class ReservationService {
    private final Map<String, AppointmentSlot> slots = new HashMap<>();
    private final Map<String, Reservation> reservations = new HashMap<>();
    private final List<WaitlistEntry> waitlist = new ArrayList<>();
    private final Object bookingLock = new Object();
    private List<AppointmentSlot> availableView = List.of();
    private final AsyncAuditService auditService;
    private final ReservationStore store;
    private final PromotionNotificationService notifications;
    public ReservationService(AsyncAuditService auditService, ReservationStore store, PromotionNotificationService notifications) {
        this(auditService, store, notifications, 4);
    }
    @org.springframework.beans.factory.annotation.Autowired
    public ReservationService(AsyncAuditService auditService, ReservationStore store,
            PromotionNotificationService notifications,
            @org.springframework.beans.factory.annotation.Value("${reservation.slot-count:4}") int slotCount) {
        if (slotCount < 1 || slotCount > 10000) throw new IllegalArgumentException("Slot count must be between 1 and 10000");
        this.auditService = auditService; this.store = store; this.notifications = notifications;
        LocalDate date = LocalDate.now().plusDays(1);
        for (int i = 0; i < slotCount; i++) {
            String id = "SLOT-%03d".formatted(i + 1);
            LocalDateTime startAt = date.atTime(9, 0).plusMinutes(i * 30L);
            LocalTime start = startAt.toLocalTime();
            slots.put(id, new AppointmentSlot(id, startAt.toLocalDate(), start, start.plusMinutes(30)));
        }
        ReservationState state = store.loadState();
        Set<String> occupied = new HashSet<>();
        for (Reservation item : state.reservations()) {
            validateName(item.customerName()); requireSlot(item.appointmentSlotId());
            if (item.id() == null || item.id().isBlank() || item.createdAt() == null
                    || reservations.putIfAbsent(item.id(), item) != null || !occupied.add(item.appointmentSlotId()))
                throw new IllegalStateException("Invalid or duplicate persisted reservation");
        }
        Set<String> ids = new HashSet<>();
        Set<String> customers = new HashSet<>();
        for (WaitlistEntry entry : state.waitlist()) {
            requireSlot(entry.appointmentSlotId()); validateName(entry.customerName());
            String key = entry.appointmentSlotId() + ":" + entry.customerName().trim().toLowerCase(Locale.ROOT);
            if (entry.id() == null || entry.id().isBlank() || entry.createdAt() == null
                    || !ids.add(entry.id()) || !customers.add(key) || !occupied.contains(entry.appointmentSlotId()))
                throw new IllegalStateException("Invalid persisted waitlist");
            waitlist.add(entry);
        }
        availableView = calculateAvailable(reservations);
    }
    private void requireSlot(String id) {
        if (id == null || !slots.containsKey(id)) throw new IllegalArgumentException("Appointment slot does not exist");
    }
    private static void validateName(String name) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Customer name is required");
        if (name.trim().length() > 80 || name.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Customer name must be at most 80 characters without control characters");
    }
    // Persist the entire proposed state before publishing it to readers.
    private void commit(Map<String, Reservation> proposed, List<WaitlistEntry> queue) {
        List<AppointmentSlot> proposedView = calculateAvailable(proposed);
        store.saveState(new ReservationState(new ArrayList<>(proposed.values()), queue));
        reservations.clear(); reservations.putAll(proposed);
        waitlist.clear(); waitlist.addAll(queue);
        availableView = proposedView;
    }
    private List<AppointmentSlot> calculateAvailable(Map<String, Reservation> state) {
        Set<String> occupied = state.values().stream().map(Reservation::appointmentSlotId).collect(Collectors.toSet());
        return slots.values().stream().filter(slot -> !occupied.contains(slot.id()))
                .sorted(Comparator.comparing(AppointmentSlot::date).thenComparing(AppointmentSlot::startTime)).toList();
    }
    public List<AppointmentSlot> getAvailableSlots() {
        synchronized (bookingLock) { return availableView; }
    }
    public Reservation bookAppointment(String slotId, String customerName) {
        validateName(customerName); requireSlot(slotId);
        Reservation result;
        synchronized (bookingLock) {
            if (reservations.values().stream().anyMatch(x -> x.appointmentSlotId().equals(slotId)))
                throw new IllegalStateException("Appointment slot is already reserved");
            result = new Reservation(UUID.randomUUID().toString(), slotId, customerName.trim(), LocalDateTime.now());
            Map<String, Reservation> proposed = new HashMap<>(reservations); proposed.put(result.id(), result);
            commit(proposed, new ArrayList<>(waitlist));
        }
        auditService.logEvent("BOOKING_CREATED", "Reservation ID: " + result.id() + ", Slot: " + slotId);
        return result;
    }
    public Reservation getReservation(String id) {
        synchronized (bookingLock) {
            Reservation result = reservations.get(id);
            if (result == null) throw new IllegalArgumentException("Reservation not found");
            return result;
        }
    }
    public WaitlistEntry joinWaitlist(String slotId, String name) {
        requireSlot(slotId); validateName(name);
        synchronized (bookingLock) {
            if (reservations.values().stream().noneMatch(x -> x.appointmentSlotId().equals(slotId)))
                throw new IllegalStateException("Book the available slot instead of joining its waitlist");
            if (waitlist.stream().anyMatch(x -> x.appointmentSlotId().equals(slotId) && x.customerName().equalsIgnoreCase(name.trim())))
                throw new IllegalStateException("Customer is already waiting for this slot");
            if (waitlist.size() >= 1000) throw new IllegalStateException("Waitlist capacity reached");
            var entry = new WaitlistEntry(UUID.randomUUID().toString(), slotId, name.trim(), LocalDateTime.now());
            var queue = new ArrayList<>(waitlist); queue.add(entry);
            commit(new HashMap<>(reservations), queue);
            return entry;
        }
    }
    public List<WaitlistEntry> getWaitlist(String slotId) {
        requireSlot(slotId);
        synchronized (bookingLock) { return waitlist.stream().filter(x -> x.appointmentSlotId().equals(slotId)).toList(); }
    }
    public void leaveWaitlist(String id) {
        synchronized (bookingLock) {
            var queue = new ArrayList<>(waitlist);
            if (!queue.removeIf(x -> x.id().equals(id))) throw new IllegalArgumentException("Waitlist entry not found");
            commit(new HashMap<>(reservations), queue);
        }
    }
    public void cancelReservation(String id) {
        Reservation promoted = null;
        synchronized (bookingLock) {
            Reservation removed = reservations.get(id);
            if (removed == null) throw new IllegalArgumentException("Reservation not found");
            var proposed = new HashMap<>(reservations); proposed.remove(id);
            var queue = new ArrayList<>(waitlist);
            var first = queue.stream().filter(x -> x.appointmentSlotId().equals(removed.appointmentSlotId())).findFirst();
            if (first.isPresent()) {
                var entry = first.get(); queue.remove(entry);
                promoted = new Reservation(UUID.randomUUID().toString(), entry.appointmentSlotId(), entry.customerName(), LocalDateTime.now());
                proposed.put(promoted.id(), promoted);
            }
            commit(proposed, queue);
        }
        auditService.logEvent("BOOKING_CANCELLED", "Reservation ID: " + id);
        if (promoted != null) {
            auditService.logEvent("WAITLIST_PROMOTED", "Reservation ID: " + promoted.id());
            notifications.notifyPromotion(promoted);
        }
    }
    public List<Reservation> getAllReservations() {
        synchronized (bookingLock) { return new ArrayList<>(reservations.values()); }
    }
}
