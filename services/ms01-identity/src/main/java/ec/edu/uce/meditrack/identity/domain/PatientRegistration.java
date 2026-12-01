package ec.edu.uce.meditrack.identity.domain;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * What a person sends to register as a patient. Only the form of the values is checked here; the
 * strength of the password is decided by the password policy of Active Directory.
 *
 * <p>The password is kept only in memory and is never part of the text form of this object.
 *
 * @param username user name, stored in lowercase
 * @param password password for Active Directory
 * @param email address where the verification link is sent
 * @param givenName given name, or {@code null}
 * @param surname surname, or {@code null}
 */
public record PatientRegistration(
        String username, String password, String email, String givenName, String surname) {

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
    }

    public PatientRegistration(String username, String password, String email) {
        this(username, password, email, null, null);
    }

    private static String checkName(String value, String field) {
        if (value == null || value.isBlank()) {
            return null;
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
        return "PatientRegistration[username=" + username + ", password=***, email=***]";
    }
}
