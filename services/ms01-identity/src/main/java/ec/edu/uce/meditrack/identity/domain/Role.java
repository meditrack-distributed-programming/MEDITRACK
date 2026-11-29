package ec.edu.uce.meditrack.identity.domain;

/** Application roles of MediTrack. MediTrack assigns them, not the directory. */
public enum Role {
    ORIGINATING_PHYSICIAN,
    ORIGINATING_COORDINATOR,
    RECEIVING_COORDINATOR,
    PATIENT,
    SUPERVISOR,
    ADMIN
}
