package ec.edu.uce.meditrack.identity.adapters.web;

/** A token request that is badly formed. The code follows RFC 6749, section 5.2. */
class TokenRequestException extends RuntimeException {

    private final String error;

    TokenRequestException(String error, String detail) {
        super(detail);
        this.error = error;
    }

    String error() {
        return error;
    }
}
