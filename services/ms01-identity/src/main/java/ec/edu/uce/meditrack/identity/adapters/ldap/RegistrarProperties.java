package ec.edu.uce.meditrack.identity.adapters.ldap;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The service account that registers patients. Its rights in the directory are limited to the
 * patients organizational unit.
 *
 * @param username sAMAccountName of the service account
 * @param password its password, taken from a secret; empty disables the registration (503)
 * @param patientsOu organizational unit where the patient accounts are created
 * @param patientsGroup group that gives the patient role; the account may add members only to it
 */
@ConfigurationProperties("meditrack.directory.registrar")
public record RegistrarProperties(
        @DefaultValue("svc-register") String username,
        @DefaultValue("") String password,
        @DefaultValue("OU=Patients,OU=MediTrack,DC=meditrack,DC=local") String patientsOu,
        @DefaultValue("CN=PATIENT,OU=Groups,OU=MediTrack,DC=meditrack,DC=local")
        String patientsGroup) {

    public boolean configured() {
        return password != null && !password.isBlank();
    }

    /** The password never appears in the text form. */
    @Override
    public String toString() {
        return "RegistrarProperties[username=" + username + ", password=***, patientsOu="
                + patientsOu + ", patientsGroup=" + patientsGroup + "]";
    }
}
