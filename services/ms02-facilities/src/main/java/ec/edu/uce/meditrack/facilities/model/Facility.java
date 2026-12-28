package ec.edu.uce.meditrack.facilities.model;

/**
 * A healthcare facility of the catalog. The id is a readable code such as {@code hospital-b}, equal
 * to the {@code facility_id} claim that Keycloak writes in the token of a staff member.
 */
public record Facility(
        String id,
        String name,
        String networkId,
        CareLevel careLevel,
        boolean traumatologyEnabled,
        boolean active) {}
