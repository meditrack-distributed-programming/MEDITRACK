package ec.edu.uce.meditrack.facilities;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
@Tag("functional")
class FacilitiesApplicationTest {

    @Test
    void applicationContextStarts() {
        // Fails if any bean of the application cannot be created
    }
}
