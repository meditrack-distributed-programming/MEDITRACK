package ec.edu.uce.meditrack.facilities.repository;

import ec.edu.uce.meditrack.facilities.model.CareLevel;
import ec.edu.uce.meditrack.facilities.model.Facility;
import ec.edu.uce.meditrack.facilities.model.FacilityAlreadyExistsException;
import ec.edu.uce.meditrack.facilities.model.FacilityChanges;
import ec.edu.uce.meditrack.facilities.model.FacilityFilter;
import ec.edu.uce.meditrack.facilities.model.FacilityStoreUnavailableException;
import ec.edu.uce.meditrack.facilities.model.NewFacility;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation. Every value travels as a bind parameter, never inside the SQL text, so a
 * filter sent by a client cannot change the query.
 */
@Repository
class JdbcFacilityRepository implements FacilityRepository {

    private static final String COLUMNS =
            "id, name, network_id, care_level, traumatology_enabled, active";

    private static final RowMapper<Facility> FACILITY = (rs, row) -> new Facility(
            rs.getString("id"),
            rs.getString("name"),
            rs.getString("network_id"),
            CareLevel.valueOf(rs.getString("care_level")),
            rs.getBoolean("traumatology_enabled"),
            rs.getBoolean("active"));

    private final JdbcClient jdbc;

    JdbcFacilityRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Facility> findAll(FacilityFilter filter) {
        // Only fixed text is appended; the values are bound below
        List<String> conditions = new ArrayList<>();
        if (filter.active() != null) {
            conditions.add("active = :active");
        }
        if (filter.traumatologyEnabled() != null) {
            conditions.add("traumatology_enabled = :traumatologyEnabled");
        }
        if (filter.networkId() != null) {
            conditions.add("network_id = :networkId");
        }
        String where = conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
        try {
            StatementSpec statement = jdbc.sql(
                    "SELECT " + COLUMNS + " FROM facilities" + where + " ORDER BY name, id");
            if (filter.active() != null) {
                statement = statement.param("active", filter.active());
            }
            if (filter.traumatologyEnabled() != null) {
                statement = statement.param("traumatologyEnabled", filter.traumatologyEnabled());
            }
            if (filter.networkId() != null) {
                statement = statement.param("networkId", filter.networkId());
            }
            return statement.query(FACILITY)
                    .list();
        } catch (DataAccessException e) {
            throw new FacilityStoreUnavailableException(e);
        }
    }

    @Override
    public Optional<Facility> findById(String id) {
        try {
            return jdbc.sql("SELECT " + COLUMNS + " FROM facilities WHERE id = :id")
                    .param("id", id)
                    .query(FACILITY)
                    .optional();
        } catch (DataAccessException e) {
            throw new FacilityStoreUnavailableException(e);
        }
    }

    @Override
    public Facility insert(NewFacility facility) {
        try {
            return jdbc.sql("INSERT INTO facilities (id, name, network_id, care_level, "
                            + "traumatology_enabled) VALUES (:id, :name, :networkId, :careLevel, "
                            + ":traumatologyEnabled) RETURNING " + COLUMNS)
                    .param("id", facility.id())
                    .param("name", facility.name())
                    .param("networkId", facility.networkId())
                    .param("careLevel", facility.careLevel().name())
                    .param("traumatologyEnabled", facility.traumatologyEnabled())
                    .query(FACILITY)
                    .single();
        } catch (DuplicateKeyException e) {
            throw new FacilityAlreadyExistsException();
        } catch (DataAccessException e) {
            throw new FacilityStoreUnavailableException(e);
        }
    }

    @Override
    public Optional<Facility> update(String id, FacilityChanges changes) {
        // Only fixed text is appended; the values are bound below
        List<String> assignments = new ArrayList<>();
        if (changes.name() != null) {
            assignments.add("name = :name");
        }
        if (changes.networkId() != null) {
            assignments.add("network_id = :networkId");
        }
        if (changes.careLevel() != null) {
            assignments.add("care_level = :careLevel");
        }
        if (changes.traumatologyEnabled() != null) {
            assignments.add("traumatology_enabled = :traumatologyEnabled");
        }
        if (changes.active() != null) {
            assignments.add("active = :active");
        }
        if (assignments.isEmpty()) {
            return findById(id);
        }
        assignments.add("updated_at = now()");
        try {
            StatementSpec statement = jdbc.sql("UPDATE facilities SET "
                            + String.join(", ", assignments) + " WHERE id = :id RETURNING " + COLUMNS)
                    .param("id", id);
            if (changes.name() != null) {
                statement = statement.param("name", changes.name());
            }
            if (changes.networkId() != null) {
                statement = statement.param("networkId", changes.networkId());
            }
            if (changes.careLevel() != null) {
                statement = statement.param("careLevel", changes.careLevel().name());
            }
            if (changes.traumatologyEnabled() != null) {
                statement = statement.param("traumatologyEnabled", changes.traumatologyEnabled());
            }
            if (changes.active() != null) {
                statement = statement.param("active", changes.active());
            }
            return statement.query(FACILITY).optional();
        } catch (DataAccessException e) {
            throw new FacilityStoreUnavailableException(e);
        }
    }
}
