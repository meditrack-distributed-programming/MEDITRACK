package ec.edu.uce.meditrack.facilities.model;

/** A facility with that id is already in the catalog. */
public class FacilityAlreadyExistsException extends RuntimeException {

    public FacilityAlreadyExistsException() {
        super("Facility already exists");
    }
}
