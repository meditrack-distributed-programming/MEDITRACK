package ec.edu.uce.meditrack.referrals.domain;

/** The staff roles of MS-01 that can change a referral. Patients, admins and supervisors cannot. */
public enum ActorRole {
    ORIGINATING_PHYSICIAN,
    ORIGINATING_COORDINATOR,
    RECEIVING_COORDINATOR
}
