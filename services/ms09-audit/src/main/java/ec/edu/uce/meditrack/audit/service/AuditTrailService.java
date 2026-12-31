package ec.edu.uce.meditrack.audit.service;

import ec.edu.uce.meditrack.audit.model.AuditRecord;
import ec.edu.uce.meditrack.audit.repository.AuditRecordRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Rules of the audit trail: each event is recorded once, however many times it is read, and a
 * record is never changed. It knows nothing about Kafka.
 */
@Service
public class AuditTrailService {

    private static final Logger log = LoggerFactory.getLogger(AuditTrailService.class);

    private final AuditRecordRepository records;

    AuditTrailService(AuditRecordRepository records) {
        this.records = records;
    }

    /**
     * Adds the record to the trail.
     *
     * @return true if it was added now, false if it was already there (the event was read again)
     */
    public boolean record(AuditRecord record) {
        boolean added = records.append(record);
        if (added) {
            log.atInfo().addKeyValue("event", "audit_recorded")
                    .addKeyValue("source_service", record.sourceService())
                    .addKeyValue("action", record.action())
                    .addKeyValue("source_event_id", record.sourceEventId())
                    .log("An event was added to the audit trail");
        } else {
            log.atDebug().addKeyValue("event", "audit_duplicate_ignored")
                    .addKeyValue("source_event_id", record.sourceEventId())
                    .log("The event was already in the audit trail");
        }
        return added;
    }
}
