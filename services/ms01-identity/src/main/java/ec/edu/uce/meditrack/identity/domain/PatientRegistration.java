package ec.edu.uce.meditrack.identity.domain;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a person sends to register as a patient: the account (user name, password, email) and the
 * data of the patient profile that the patient registry (MS-11) keeps, as in section I of form 053.
 * Only the form of the values is checked here; the strength of the password is decided by the
 * password policy of Active Directory, and a repeated identity card by the patient registry.
 *
 * <p>The password is kept only in memory and is never part of the text form of this object, and
 * neither are the email or the identity card.
 *
 * @param username user name, stored in lowercase
 * @param password password for Active Directory
 * @param email address where the verification link is sent
 * @param givenName given names
 * @param surname surnames
 * @param nationalId identity card (cédula), 10 digits
 * @param birthDate date of birth, not in the future
 * @param sex {@code FEMALE} or {@code MALE}, as on the identity card
 * @param homeFacilityId id of the health center where the person is treated, from the catalog of
 *     MS-02
 */
public record PatientRegistration(
        String username, String password, String email, String givenName, String surname,
        String nationalId, LocalDate birthDate, String sex, String homeFacilityId) {

    // sAMAccountName allows 20 characters; a letter first and no characters that need escaping in a DN
    private static final Pattern USERNAME = Pattern.compile("[a-z][a-z0-9._-]{2,19}");
    // A practical check: one @, no spaces, a dot in the domain. The link proves the address works
    private static final Pattern EMAIL =
            Pattern.compile("[^@\\s]{1,64}@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+");
    private static final int MAX_EMAIL_LENGTH = 254;
    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int MAX_PASSWORD_LENGTH = 128;
    // Letters of any language, spaces, apostrophes, dots and hyphens
    private static final Pattern NAME = Pattern.compile("\\p{L}[\\p{L} .'-]{0,63}");
    // The identity card as the patient registry stores it
    private static final Pattern NATIONAL_ID = Pattern.compile("[0-9]{10}");
    private static final LocalDate OLDEST_BIRTH_DATE = LocalDate.of(1900, 1, 1);
    private static final Set<String> SEXES = Set.of("FEMALE", "MALE");
    // The ids of the catalog of MS-02, such as center-a
    private static final Pattern FACILITY_ID = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");
    private static final int MAX_FACILITY_ID_LENGTH = 40;

    public PatientRegistration {
        username = username == null ? null : username.toLowerCase(Locale.ROOT);
        if (username == null || !USERNAME.matcher(username).matches()) {
            throw new InvalidRegistrationException("username must have 3 to 20 letters, digits, "
                    + "'.', '_' or '-', starting with a letter");
        }
        if (password == null || password.length() < MIN_PASSWORD_LENGTH
                || password.length() > MAX_PASSWORD_LENGTH) {
            throw new InvalidRegistrationException("password must have " + MIN_PASSWORD_LENGTH
                    + " to " + MAX_PASSWORD_LENGTH + " characters");
        }
        // Active Directory refuses it too; checked here to answer without contacting the directory
        if (password.toLowerCase(Locale.ROOT).contains(username)) {
            throw new WeakPasswordException();
        }
        if (email == null || email.length() > MAX_EMAIL_LENGTH || !EMAIL.matcher(email).matches()) {
            throw new InvalidRegistrationException("email is not a valid address");
        }
        givenName = checkName(givenName, "given name");
        surname = checkName(surname, "surname");
        nationalId = nationalId == null ? null : nationalId.strip();
        if (nationalId == null || !NATIONAL_ID.matcher(nationalId).matches()) {
            throw new InvalidRegistrationException("national id must have 10 digits");
        }
        // The UTC date is never behind the date of Ecuador, so a person born today is accepted
        if (birthDate == null || birthDate.isBefore(OLDEST_BIRTH_DATE)
                || birthDate.isAfter(LocalDate.now(ZoneOffset.UTC))) {
            throw new InvalidRegistrationException("birth date must be a date in the past");
        }
        if (sex == null || !SEXES.contains(sex)) {
            throw new InvalidRegistrationException("sex must be FEMALE or MALE");
        }
        if (homeFacilityId == null || homeFacilityId.length() > MAX_FACILITY_ID_LENGTH
                || !FACILITY_ID.matcher(homeFacilityId).matches()) {
            throw new InvalidRegistrationException("home facility must be a facility of the catalog");
        }
    }

    private static String checkName(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new InvalidRegistrationException(field + " is required");
        }
        String name = value.strip().replaceAll("\\s+", " ");
        if (!NAME.matcher(name).matches()) {
            throw new InvalidRegistrationException(field + " may have up to 64 letters, spaces, "
                    + "apostrophes, dots or hyphens");
        }
        return name;
    }

    @Override
    public String toString() {
        return "PatientRegistration[username=" + username
                + ", password=***, email=***, nationalId=***]";
    }
}
