package ec.edu.uce.meditrack.identity.adapters.web;

/** Answer of a registration: the account waits for the verification of the email. */
record RegisterResponse(String username, String status, String message) {}
