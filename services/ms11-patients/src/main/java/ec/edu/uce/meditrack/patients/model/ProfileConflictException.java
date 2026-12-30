package ec.edu.uce.meditrack.patients.model;

/**
 * The profile cannot be created: its identity card belongs to another patient, or its id already
 * has a profile with other data.
 */
public class ProfileConflictException extends RuntimeException {

    public ProfileConflictException() {
        super("The identity card or the patient id is already registered");
    }
}
