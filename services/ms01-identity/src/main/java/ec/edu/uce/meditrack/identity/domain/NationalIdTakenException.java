package ec.edu.uce.meditrack.identity.domain;

/**
 * The identity card already belongs to another patient of the patient registry (MS-11). A person
 * is registered once, so the registration stops and nothing about the other patient is reported.
 */
public class NationalIdTakenException extends RuntimeException {

    public NationalIdTakenException() {
        super("The identity card is already registered");
    }
}
