package ec.edu.uce.meditrack.identity.adapters.persistence;

import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.ServiceClient;
import ec.edu.uce.meditrack.identity.ports.out.ServiceClientRepositoryPort;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Stores the machine clients in PostgreSQL. Values are always sent as parameters. */
class JdbcServiceClientRepository implements ServiceClientRepositoryPort {

    private final JdbcClient database;

    JdbcServiceClientRepository(JdbcClient database) {
        this.database = database;
    }

    @Override
    public Optional<ServiceClient> findByClientId(String clientId) {
        return run(() -> database.sql("""
                        SELECT client_id, secret_hash, scopes, status
                        FROM service_clients WHERE client_id = ?
                        """)
                .param(clientId)
                .query((row, number) -> toClient(row))
                .optional());
    }

    @Override
    public void save(ServiceClient client) {
        run(() -> database.sql("""
                        INSERT INTO service_clients (client_id, secret_hash, scopes, status)
                        VALUES (?, ?, ?, ?)
                        ON CONFLICT (client_id) DO UPDATE SET
                            secret_hash = EXCLUDED.secret_hash,
                            scopes = EXCLUDED.scopes,
                            status = EXCLUDED.status,
                            updated_at = now()
                        """)
                .param(client.clientId())
                .param(client.secretHash())
                .param(String.join(" ", new TreeSet<>(client.scopes())))
                .param(client.active() ? "ACTIVE" : "DISABLED")
                .update());
    }

    private static ServiceClient toClient(ResultSet row) throws SQLException {
        Set<String> scopes = Arrays.stream(row.getString("scopes").split(" "))
                .collect(Collectors.toSet());
        return new ServiceClient(
                row.getString("client_id"),
                row.getString("secret_hash"),
                scopes,
                "ACTIVE".equals(row.getString("status")));
    }

    private static <T> T run(Supplier<T> query) {
        try {
            return query.get();
        } catch (DataAccessException e) {
            throw new AccountStoreUnavailableException(e);
        }
    }
}
