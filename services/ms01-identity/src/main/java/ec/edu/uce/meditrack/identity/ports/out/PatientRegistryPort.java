package ec.edu.uce.meditrack.identity.ports.out;

import ec.edu.uce.meditrack.identity.domain.PatientRegistration;

/**
 * The patient registry (MS-11), step 2 of the registration Saga: it keeps the administrative
 * profile of each patient. Both operations can be repeated safely, so a retry never creates a
 * second profile and a compensation that runs twice does no harm.
 */
public interface PatientRegistryPort {

    /**
     * Creates the profile of a self-registered patient. Creating the same profile again succeeds
     * without a change.
     *
     * @throws ec.edu.uce.meditrack.identity.domain.NationalIdTakenException if the identity card
     *     belongs to another patient
     * @throws ec.edu.uce.meditrack.identity.domain.PatientRegistryUnavailableException if the
     *     registry cannot answer
     */
    void createProfile(String patientId, PatientRegistration registration);

    /**
     * Removes a profile created by {@link #createProfile}; the compensation of the Saga. Removing a
     * profile that does not exist succeeds too.
     *
     * @throws ec.edu.uce.meditrack.identity.domain.PatientRegistryUnavailableException if the
     *     registry cannot answer
     */
    void removeProfile(String patientId);
}
