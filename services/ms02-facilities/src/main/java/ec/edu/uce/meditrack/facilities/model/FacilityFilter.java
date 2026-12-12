package ec.edu.uce.meditrack.facilities.model;

/**
 * What a list of facilities must satisfy. A {@code null} field means "do not filter by it".
 *
 * @param active {@code true} only active facilities, {@code false} only inactive ones
 * @param traumatologyEnabled {@code true} or {@code false} to keep only the facilities that do or
 *     do not offer traumatology
 * @param networkId keep only the facilities of that network
 */
public record FacilityFilter(Boolean active, Boolean traumatologyEnabled, String networkId) {}
