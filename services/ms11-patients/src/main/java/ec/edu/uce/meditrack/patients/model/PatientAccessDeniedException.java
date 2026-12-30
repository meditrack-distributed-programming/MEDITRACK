package ec.edu.uce.meditrack.patients.model;

/** The caller has a valid role but may not see or change this patient. */
public class PatientAccessDeniedException extends RuntimeException {

    public PatientAccessDeniedException() {
        super("Not allowed for this patient");
    }
}
