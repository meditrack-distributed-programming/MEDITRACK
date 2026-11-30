package ec.edu.uce.meditrack.identity.application;

import ec.edu.uce.meditrack.identity.domain.ServiceClient;
import ec.edu.uce.meditrack.identity.ports.out.ServiceClientRepositoryPort;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Machine clients kept in memory, counting the writes. */
class InMemoryClients implements ServiceClientRepositoryPort {

    private final Map<String, ServiceClient> clients = new HashMap<>();
    int writes;

    @Override
    public Optional<ServiceClient> findByClientId(String clientId) {
        return Optional.ofNullable(clients.get(clientId));
    }

    @Override
    public void save(ServiceClient client) {
        writes++;
        clients.put(client.clientId(), client);
    }
}
