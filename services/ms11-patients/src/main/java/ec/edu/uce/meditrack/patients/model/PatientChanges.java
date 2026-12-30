package ec.edu.uce.meditrack.patients.model;

/**
 * The contact data and the status of a patient to change. A {@code null} field is left as it is.
 * The identity data (identity card, names, birth date, sex) never changes through the API.
 */
public record PatientChanges(String phone, String email, String address, PatientStatus status) {

    /** True when no field was sent, so there is nothing to change. */
    public boolean isEmpty() {
        return phone == null && email == null && address == null && status == null;
    }
}
