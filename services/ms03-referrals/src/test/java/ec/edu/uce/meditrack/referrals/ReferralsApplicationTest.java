package ec.edu.uce.meditrack.referrals;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class ReferralsApplicationTest {

    @Test
    void applicationContextStarts() {
        // Fails if any bean of the application cannot be created
    }
}
