package ec.edu.uce.meditrack.referrals.adapters.persistence;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.referrals.ports.out.ReferralRepository;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralStoreUnavailableException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** When the database does not answer, every operation says so with one error and changes nothing. */
class ReferralStoreUnavailableTest {

    /** Nothing listens on port 1, so the connection is refused at once. */
    private final ReferralRepository repository = new JdbcReferralRepository(JdbcClient.create(
            new DriverManagerDataSource("jdbc:postgresql://localhost:1/ms03?connectTimeout=1",
                    "ms03", "unused")));

    @Test
    void readingFailsWithTheStoreError() {
        assertThatThrownBy(() -> repository.findById(UUID.randomUUID()))
                .isInstanceOf(ReferralStoreUnavailableException.class);
    }
}
