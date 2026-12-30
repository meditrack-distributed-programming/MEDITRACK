package ec.edu.uce.meditrack.patients.model;

/** There is no patient with the requested id. */
public class PatientNotFoundException extends RuntimeException {

    public PatientNotFoundException() {
        super("Patient not found");
    }
}
