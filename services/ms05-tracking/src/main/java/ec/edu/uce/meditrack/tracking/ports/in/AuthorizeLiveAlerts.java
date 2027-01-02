package ec.edu.uce.meditrack.tracking.ports.in;

import ec.edu.uce.meditrack.tracking.domain.AlertReader;

/**
 * Decides who receives the live deadline alerts (MQTT). The broker asks before it lets a person
 * connect and before each subscription. A person connects in the name of one facility; after that
 * they may read the channel of that facility and no other.
 */
public interface AuthorizeLiveAlerts {

    /** Whether the reader may connect in the name of {@code facilityId}. */
    boolean mayConnect(String facilityId, AlertReader reader);

    /** Whether someone connected in the name of {@code facilityId} may read {@code topic}. */
    boolean mayRead(String facilityId, String topic);
}
