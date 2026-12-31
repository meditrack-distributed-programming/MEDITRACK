package ec.edu.uce.meditrack.identity.ports.in;

/**
 * The timeout compensation of the registration Saga: a registration whose link expired without
 * being opened is undone, so its user name and its identity card can be used again.
 */
public interface CleanExpiredRegistrationsUseCase {

    /**
     * Removes the profile, the directory account and the pending registration of each expired
     * registration that was never verified. A registration that fails is tried again next time.
     *
     * @return number of registrations removed in this round
     */
    int cleanExpired();
}
