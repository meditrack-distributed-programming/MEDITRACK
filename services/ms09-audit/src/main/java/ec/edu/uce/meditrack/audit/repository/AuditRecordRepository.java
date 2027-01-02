package ec.edu.uce.meditrack.audit.repository;

import ec.edu.uce.meditrack.audit.model.AuditRecord;

/** The table of the audit trail. It only adds rows: the database refuses any change or removal. */
public interface AuditRecordRepository {

    /**
     * Adds the record.
     *
     * @return true if it was added now, false if an event with the same id was already recorded
     */
    boolean append(AuditRecord record);
}
