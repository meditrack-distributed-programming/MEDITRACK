package ec.edu.uce.meditrack.facilities.model;

/** There is no facility with the requested id. */
public class FacilityNotFoundException extends RuntimeException {

    public FacilityNotFoundException() {
        super("Facility not found");
    }
}
