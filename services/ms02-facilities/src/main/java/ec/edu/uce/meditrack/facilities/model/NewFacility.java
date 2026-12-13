package ec.edu.uce.meditrack.facilities.model;

/** A facility to add to the catalog. It is created active. */
public record NewFacility(
        String id, String name, String networkId, CareLevel careLevel, boolean traumatologyEnabled) {}
