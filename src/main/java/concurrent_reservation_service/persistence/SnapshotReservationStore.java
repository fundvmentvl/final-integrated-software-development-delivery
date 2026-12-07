package concurrent_reservation_service.persistence;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import concurrent_reservation_service.exception.PersistenceException;
import concurrent_reservation_service.model.ReservationState;
import java.nio.file.*;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/** Single-process snapshot store. No migration from earlier assignment volumes. */
@Repository
public class SnapshotReservationStore implements ReservationStore {
    private final Path file;
    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
    public SnapshotReservationStore(@Value("${reservation.state-file:data/final-state.json}") String path) {
        this.file = Path.of(path).toAbsolutePath();
    }
    public synchronized ReservationState loadState() {
        if (Files.notExists(file)) return ReservationState.empty();
        try { return mapper.readValue(file.toFile(), ReservationState.class); }
        catch (IOException | RuntimeException ex) { throw new PersistenceException("Unable to load application state", ex); }
    }
    public synchronized void saveState(ReservationState state) {
        Path temporary = null;
        try {
            Files.createDirectories(file.getParent());
            temporary = Files.createTempFile(file.getParent(), ".final-state-", ".tmp");
            mapper.writeValue(temporary.toFile(), state);
            // Fail rather than perform an unsafe overwrite when atomic replacement is unsupported.
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) { throw new PersistenceException("Unable to save application state", ex); }
        finally {
            if (temporary != null) try { Files.deleteIfExists(temporary); } catch (IOException ignored) { }
        }
    }
}
