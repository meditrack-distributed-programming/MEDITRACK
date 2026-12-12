package ec.edu.uce.meditrack.facilities.service;

import ec.edu.uce.meditrack.facilities.model.Facility;
import ec.edu.uce.meditrack.facilities.model.FacilityFilter;
import ec.edu.uce.meditrack.facilities.model.FacilityNotFoundException;
import ec.edu.uce.meditrack.facilities.repository.FacilityRepository;
import java.util.List;
import org.springframework.stereotype.Service;

/** Reads the catalog. Inactive facilities stay readable by id so old referrals keep their names. */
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
}
