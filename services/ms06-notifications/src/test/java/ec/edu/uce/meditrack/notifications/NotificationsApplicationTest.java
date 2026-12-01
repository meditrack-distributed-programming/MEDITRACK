package ec.edu.uce.meditrack.notifications;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class NotificationsApplicationTest {

    @Test
    void applicationContextStarts() {
        // Fails if any bean of the application cannot be created
    }
}
