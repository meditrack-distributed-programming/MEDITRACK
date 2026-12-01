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
        assertThat(new PatientRegistration("Patient.Demo", PASSWORD, EMAIL).username())
                .isEqualTo("patient.demo");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab", "1patient", "patient demo", "patient,demo", "a23456789012345678901",
        "patient=x"})
    void refusesAUsernameThatCannotBeADirectoryName(String username) {
        assertThatThrownBy(() -> new PatientRegistration(username, PASSWORD, EMAIL))
                .isInstanceOf(InvalidRegistrationException.class)
                .hasMessageStartingWith("username");
    }

    @Test
    void refusesAShortOrMissingPassword() {
        assertThatThrownBy(() -> new PatientRegistration("patient.demo", "Short1!", EMAIL))
                .isInstanceOf(InvalidRegistrationException.class)
                .hasMessageStartingWith("password");
        assertThatThrownBy(() -> new PatientRegistration("patient.demo", null, EMAIL))
                .isInstanceOf(InvalidRegistrationException.class);
    }

    @Test
    void refusesAPasswordThatContainsTheUsername() {
        assertThatThrownBy(() -> new PatientRegistration("patient.demo", "Patient.Demo-2026", EMAIL))
                .isInstanceOf(WeakPasswordException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-at-sign", "two@@example.com", "spa ce@example.com", "user@nodot",
        "@example.com"})
    void refusesAnInvalidEmail(String email) {
        assertThatThrownBy(() -> new PatientRegistration("patient.demo", PASSWORD, email))
                .isInstanceOf(InvalidRegistrationException.class)
                .hasMessageStartingWith("email");
    }

    @Test
    void neverShowsThePasswordOrTheEmail() {
        String text = new PatientRegistration("patient.demo", PASSWORD, EMAIL).toString();

        assertThat(text).contains("patient.demo").doesNotContain(PASSWORD).doesNotContain(EMAIL);
    }

    @Test
    void keepsAnOptionalNameWithoutExtraSpaces() {
        PatientRegistration registration = new PatientRegistration(
                "patient.demo", PASSWORD, EMAIL, "  María  José ", "Pérez-Núñez");

        assertThat(registration.givenName()).isEqualTo("María José");
        assertThat(registration.surname()).isEqualTo("Pérez-Núñez");
        assertThat(new PatientRegistration("patient.demo", PASSWORD, EMAIL, " ", null).givenName())
                .isNull();
    }

    @Test
    void refusesANameWithOtherCharacters() {
        assertThatThrownBy(() -> new PatientRegistration(
                        "patient.demo", PASSWORD, EMAIL, "Ana<script>", "Torres"))
                .isInstanceOf(InvalidRegistrationException.class)
                .hasMessageStartingWith("given name");
    }
}
