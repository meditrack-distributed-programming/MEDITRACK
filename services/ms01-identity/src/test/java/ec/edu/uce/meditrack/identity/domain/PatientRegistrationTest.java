package ec.edu.uce.meditrack.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Form of the registration fields, checked before the directory is contacted. */
class PatientRegistrationTest {

    private static final String PASSWORD = "Synthetic-Pass-2026";
    private static final String EMAIL = "someone+patient1@example.com";

    @Test
    void keepsTheUsernameInLowercase() {
        assertThat(TestRegistrations.of("Patient.Demo", PASSWORD, EMAIL).username())
                .isEqualTo("patient.demo");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab", "1patient", "patient demo", "patient,demo"})
    void refusesAUsernameThatCannotBeADirectoryName(String username) {
        assertThatThrownBy(() -> TestRegistrations.of(username, PASSWORD, EMAIL))
                .isInstanceOf(InvalidRegistrationException.class)
                .hasMessageStartingWith("username");
    }

    @Test
    void refusesAPasswordThatContainsTheUsername() {
        assertThatThrownBy(() -> TestRegistrations.of("patient.demo", "Patient.Demo-2026", EMAIL))
                .isInstanceOf(WeakPasswordException.class);
    }

    @Test
    void neverShowsThePasswordOrTheEmail() {
        String text = TestRegistrations.of("patient.demo", PASSWORD, EMAIL).toString();

        assertThat(text).contains("patient.demo").doesNotContain(PASSWORD).doesNotContain(EMAIL);
    }
}
