package concurrent_reservation_service.persistence;
import concurrent_reservation_service.model.*;
import concurrent_reservation_service.exception.PersistenceException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
class SnapshotReservationStoreTest {
    @TempDir Path dir;
    @Test void snapshotRoundTripsReservationAndQueueTogether() {
        var store=new SnapshotReservationStore(dir.resolve("state.json").toString());
        assertEquals(ReservationState.empty(),store.loadState());
        var time=LocalDateTime.now();
        var state=new ReservationState(List.of(new Reservation("r","SLOT-001","Owner",time)),
            List.of(new WaitlistEntry("w","SLOT-001","Waiting",time)));
        store.saveState(state);
        assertEquals(state,new SnapshotReservationStore(dir.resolve("state.json").toString()).loadState());
        store.saveState(ReservationState.empty());assertEquals(ReservationState.empty(),store.loadState());
    }
    @Test void malformedFileFailsInsteadOfSilentlyResettingState() throws Exception {
        var file=dir.resolve("state.json");Files.writeString(file,"invalid json");
        assertThrows(PersistenceException.class,()->new SnapshotReservationStore(file.toString()).loadState());
        assertEquals("invalid json",Files.readString(file));
    }
    @Test void failedMoveKeepsTargetAndCleansTemporaryFile() throws Exception {
        var target=dir.resolve("state.json");Files.createDirectory(target);Files.writeString(target.resolve("keep"),"original");
        var store=new SnapshotReservationStore(target.toString());
        assertThrows(PersistenceException.class,()->store.saveState(ReservationState.empty()));
        assertEquals("original",Files.readString(target.resolve("keep")));
        try(var files=Files.list(dir)){assertEquals(1,files.count());}
    }
}
