package concurrent_reservation_service.notification;
import concurrent_reservation_service.config.AsyncConfiguration;
import concurrent_reservation_service.model.Reservation;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;
@SpringJUnitConfig(PromotionNotificationAsyncTest.Config.class)
class PromotionNotificationAsyncTest {
    @Configuration @EnableAsync @Import({AsyncConfiguration.class,PromotionNotificationService.class})
    static class Config {}
    @Autowired PromotionNotificationService notices;
    @Test void promotionNoticeRunsThroughSpringAsyncProxyOnWorkerThread() throws Exception {
        String caller=Thread.currentThread().getName();
        var notice=notices.notifyPromotion(new Reservation("r","SLOT-001","Private name",LocalDateTime.now())).get(5,TimeUnit.SECONDS);
        assertNotEquals(caller,notice.thread());assertTrue(notice.thread().startsWith("final-async-"));
        assertEquals("SIMULATED_PROMOTION_NOTICE",notice.type());assertEquals("r",notices.recent().getFirst().reservationId());
    }
}
