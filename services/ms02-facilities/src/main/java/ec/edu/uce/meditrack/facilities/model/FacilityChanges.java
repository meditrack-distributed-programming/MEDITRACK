package ec.edu.uce.meditrack.facilities.model;

/** The fields of a facility to change. A {@code null} field is left as it is; the id never changes. */
public record FacilityChanges(
        String name, String networkId, CareLevel careLevel, Boolean traumatologyEnabled, Boolean active) {

    /** True when no field was sent, so there is nothing to change. */
    public boolean isEmpty() {
        return name == null
                && networkId == null
                && careLevel == null
                && traumatologyEnabled == null
                && active == null;
    }
}
