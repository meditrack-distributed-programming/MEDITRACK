package ec.edu.uce.meditrack.facilities.service;

import ec.edu.uce.meditrack.facilities.model.Facility;
import ec.edu.uce.meditrack.facilities.model.FacilityChanges;
import ec.edu.uce.meditrack.facilities.model.FacilityFilter;
import ec.edu.uce.meditrack.facilities.model.FacilityNotFoundException;
import ec.edu.uce.meditrack.facilities.model.NewFacility;
import ec.edu.uce.meditrack.facilities.repository.FacilityRepository;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Rules of the catalog. A facility is never deleted: it is deactivated, stays readable by id and so
 * old referrals keep showing its name.
 */
@Service
public class FacilityService {

    private final FacilityRepository facilities;

    FacilityService(FacilityRepository facilities) {
        this.facilities = facilities;
    }

    /** The facilities that satisfy the filter, ordered by name. */
    public List<Facility> list(FacilityFilter filter) {
        return facilities.findAll(filter);
    }

    /** One facility, active or not. */
    public Facility get(String id) {
        return facilities.findById(id).orElseThrow(FacilityNotFoundException::new);
    }

    /** Adds an active facility; fails if its id is taken. */
    public Facility create(NewFacility facility) {
        return facilities.insert(facility);
    }

    /** Changes the fields that were sent. Sending {@code active=false} deactivates the facility. */
    public Facility update(String id, FacilityChanges changes) {
        return facilities.update(id, changes).orElseThrow(FacilityNotFoundException::new);
    }
}
