package ec.edu.uce.meditrack.identity.adapters.persistence;

import ec.edu.uce.meditrack.identity.domain.Account;
import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.Role;
import ec.edu.uce.meditrack.identity.ports.out.AccountRepositoryPort;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Reads the accounts from PostgreSQL. Values are always sent as parameters, never as SQL text. */
class JdbcAccountRepository implements AccountRepositoryPort {

    private static final String SELECT_ACCOUNT = """
            SELECT a.id, a.username, a.ad_object_guid, a.status, f.facility_id, p.patient_id,
                   (SELECT string_agg(r.role, ',') FROM role_assignments r
                    WHERE r.account_id = a.id) AS roles
            FROM app_accounts a
            LEFT JOIN facility_scopes f ON f.account_id = a.id
            LEFT JOIN patient_links p ON p.account_id = a.id
            """;

    private final JdbcClient database;

    JdbcAccountRepository(JdbcClient database) {
        this.database = database;
    }

    @Override
    public Optional<Account> findByDirectoryId(UUID directoryId) {
        return run(() -> database.sql(SELECT_ACCOUNT + "WHERE a.ad_object_guid = ?")
                .param(directoryId)
                .query((row, number) -> toAccount(row))
                .optional());
    }

    @Override
    public Optional<Account> findByUsername(String username) {
        return run(() -> database.sql(SELECT_ACCOUNT + "WHERE a.username = ?")
                .param(username)
                .query((row, number) -> toAccount(row))
                .optional());
    }

    @Override
    public boolean bindDirectoryId(UUID accountId, UUID directoryId) {
        // The condition on the empty column makes two simultaneous first sign-ins safe
        return run(() -> database.sql("""
                        UPDATE app_accounts SET ad_object_guid = ?, updated_at = now()
                        WHERE id = ? AND ad_object_guid IS NULL
                        """)
                .param(directoryId)
                .param(accountId)
                .update() == 1);
    }

    private static Account toAccount(ResultSet row) throws SQLException {
        String roles = row.getString("roles");
        return new Account(
                row.getObject("id", UUID.class),
                row.getString("username"),
                row.getObject("ad_object_guid", UUID.class),
                "ACTIVE".equals(row.getString("status")),
                roles == null
                        ? Set.of()
                        : Arrays.stream(roles.split(","))
                                .map(Role::valueOf)
                                .collect(Collectors.toSet()),
                row.getString("facility_id"),
                row.getString("patient_id"));
    }

    private static <T> T run(Supplier<T> query) {
        try {
            return query.get();
        } catch (DataAccessException e) {
            throw new AccountStoreUnavailableException(e);
        }
    }
}
