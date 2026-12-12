package ec.edu.uce.meditrack.facilities.repository;

import ec.edu.uce.meditrack.facilities.model.Facility;
import ec.edu.uce.meditrack.facilities.model.FacilityFilter;
import java.util.List;
import java.util.Optional;

/** Where the facilities are kept. Every method throws FacilityStoreUnavailableException if the database fails. */
public interface FacilityRepository {

    /** The facilities that satisfy the filter, ordered by name. */
    List<Facility> findAll(FacilityFilter filter);

    Optional<Facility> findById(String id);
}
