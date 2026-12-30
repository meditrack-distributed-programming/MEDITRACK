package ec.edu.uce.meditrack.patients.controller;

/** Whether the patient may be referred (schema Eligibility of openapi.yaml). */
record EligibilityResponse(String patientId, boolean eligible) {}
