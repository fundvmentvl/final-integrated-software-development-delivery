package concurrent_reservation_service;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties="reservation.api-key=unit-test-only-key-1234567890")
class ConcurrentReservationServiceApplicationTests {

	@Test
	void contextLoads() {
	}

}
