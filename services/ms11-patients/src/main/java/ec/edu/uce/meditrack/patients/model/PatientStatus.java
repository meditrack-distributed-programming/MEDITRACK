package ec.edu.uce.meditrack.patients.model;

/** A patient is never deleted: the profile becomes INACTIVE and old referrals keep its name. */
public enum PatientStatus {
    ACTIVE,
    INACTIVE
}
