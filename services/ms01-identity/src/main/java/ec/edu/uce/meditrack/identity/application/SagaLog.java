package ec.edu.uce.meditrack.identity.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One log line per step and per compensation of the registration Saga, with the same fields that
 * MS-11 writes ({@code event=registration_saga}, {@code saga_step}, {@code patientId}). The request
 * adds its {@code correlation_id}, so one registration can be followed across both services. No
 * personal data is written: the patient id is a random code.
 */
final class SagaLog {

    private static final Logger log = LoggerFactory.getLogger("registration-saga");

    private SagaLog() {
    }

    static void step(String step, String patientId) {
        log.atInfo()
                .addKeyValue("event", "registration_saga")
                .addKeyValue("saga_step", step)
                .addKeyValue("patientId", patientId)
                .log("Registration saga: {}", step);
    }

    static void failed(String step, String patientId, RuntimeException failure) {
        log.atWarn()
                .addKeyValue("event", "registration_saga")
                .addKeyValue("saga_step", step)
                .addKeyValue("patientId", patientId)
                // The type only: a message could hold an address or a name
                .addKeyValue("error", failure.getClass().getSimpleName())
                .log("Registration saga: {}", step);
    }
}
