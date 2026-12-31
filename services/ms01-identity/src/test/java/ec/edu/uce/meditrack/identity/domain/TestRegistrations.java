package ec.edu.uce.meditrack.identity.domain;

import java.time.LocalDate;

/** Registrations for the tests: the account given by the test and a valid synthetic profile. */
public final class TestRegistrations {

    public static final String NATIONAL_ID = "1712345678";
    public static final LocalDate BIRTH_DATE = LocalDate.of(1990, 3, 14);
    public static final String HOME_FACILITY = "center-a";

    private TestRegistrations() {
    }

    public static PatientRegistration of(String username, String password, String email) {
        return new PatientRegistration(username, password, email, "Ana", "Torres", NATIONAL_ID,
                BIRTH_DATE, "FEMALE", HOME_FACILITY);
    }
}
