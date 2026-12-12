package ec.edu.uce.meditrack.facilities.repository;

import ec.edu.uce.meditrack.facilities.model.Facility;
import ec.edu.uce.meditrack.facilities.model.FacilityChanges;
import ec.edu.uce.meditrack.facilities.model.FacilityFilter;
import ec.edu.uce.meditrack.facilities.model.NewFacility;
import java.util.List;
import java.util.Optional;

/** Where the facilities are kept. Every method throws FacilityStoreUnavailableException if the database fails. */
public interface FacilityRepository {

    /** The facilities that satisfy the filter, ordered by name. */
    List<Facility> findAll(FacilityFilter filter);

    Optional<Facility> findById(String id);

    /** Stores a new active facility. Throws FacilityAlreadyExistsException if the id is taken. */
    Facility insert(NewFacility facility);

    /** Applies the changes and returns the facility after them, or empty if the id does not exist. */
    Optional<Facility> update(String id, FacilityChanges changes);
}
