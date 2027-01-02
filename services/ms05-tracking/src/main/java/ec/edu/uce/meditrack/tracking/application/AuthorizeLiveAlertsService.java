package ec.edu.uce.meditrack.tracking.application;

import ec.edu.uce.meditrack.tracking.domain.AlertChannel;
import ec.edu.uce.meditrack.tracking.domain.AlertReader;
import ec.edu.uce.meditrack.tracking.ports.in.AuthorizeLiveAlerts;

/**
 * The rule of the live alerts: a receiving coordinator connects only in the name of the facility of
 * their token, and then reads only the channel of that facility. Anything else is refused.
 */
public final class AuthorizeLiveAlertsService implements AuthorizeLiveAlerts {

    @Override
    public boolean mayConnect(String facilityId, AlertReader reader) {
        return AlertChannel.ofFacility(facilityId).map(reader::mayRead).orElse(false);
    }

    @Override
    public boolean mayRead(String facilityId, String topic) {
        return AlertChannel.ofTopic(topic).map(channel -> channel.facilityId().equals(facilityId)).orElse(false);
    }
}
