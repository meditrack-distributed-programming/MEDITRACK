package ec.edu.uce.meditrack.identity.adapters.ldap;

import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.PatientRegistration;
import ec.edu.uce.meditrack.identity.domain.UsernameTakenException;
import ec.edu.uce.meditrack.identity.domain.WeakPasswordException;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryProvisioningPort;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import javax.naming.NameAlreadyBoundException;
import javax.naming.NamingException;
import javax.naming.OperationNotSupportedException;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.BasicAttribute;
import javax.naming.directory.BasicAttributes;
import javax.naming.directory.DirContext;
import javax.naming.directory.InvalidAttributeValueException;
import javax.naming.directory.ModificationItem;
import javax.naming.ldap.LdapName;
import javax.naming.ldap.Rdn;
import org.springframework.ldap.core.ContextSource;
import org.springframework.ldap.support.LdapUtils;

/**
 * Creates patient accounts in Active Directory over LDAPS, signed in as the delegated service account.
 * The account is created disabled with its email and patient id, receives its password, joins the
 * patient group, and stays disabled until the email is verified. A failed step removes the account,
 * so a half-made patient is never left behind. The password travels only inside the TLS connection
 * and is never logged.
 */
class LdapProvisioningAdapter implements DirectoryProvisioningPort {

    // userAccountControl: normal account, and the same account disabled
    private static final String NORMAL_ACCOUNT = "512";
    private static final String DISABLED_ACCOUNT = "514";

    private final ContextSource contextSource;
    private final DirectoryProperties directory;
    private final RegistrarProperties registrar;

    LdapProvisioningAdapter(ContextSource contextSource, DirectoryProperties directory,
            RegistrarProperties registrar) {
        this.contextSource = contextSource;
        this.directory = directory;
        this.registrar = registrar;
    }

    @Override
    public UUID createPatient(PatientRegistration registration, String patientId) {
        DirContext context = connect();
        try {
            LdapName name = dn(registration.username());
            add(context, name, registration, patientId);
            try {
                context.modifyAttributes(name, new ModificationItem[] {
                    replace(new BasicAttribute("unicodePwd", encode(registration.password())))});
            } catch (InvalidAttributeValueException | OperationNotSupportedException refused) {
                // constraintViolation or unwillingToPerform: the password policy refused it
                destroy(context, name);
                throw new WeakPasswordException();
            }
            try {
                // The role of the person is the group; the delegated account may change no other group
                context.modifyAttributes(new LdapName(registrar.patientsGroup()),
                        new ModificationItem[] {new ModificationItem(DirContext.ADD_ATTRIBUTE,
                            new BasicAttribute("member", name.toString()))});
                Attributes created = context.getAttributes(name, new String[] {"objectGUID"});
                return toUuid((byte[]) created.get("objectGUID").get());
            } catch (NamingException e) {
                destroy(context, name);
                throw e;
            }
        } catch (NamingException e) {
            throw new DirectoryUnavailableException(e);
        } finally {
            LdapUtils.closeContext(context);
        }
    }

    @Override
    public void enablePatient(String username) {
        DirContext context = connect();
        try {
            context.modifyAttributes(dn(username), new ModificationItem[] {
                replace(new BasicAttribute("userAccountControl", NORMAL_ACCOUNT))});
        } catch (NamingException e) {
            throw new DirectoryUnavailableException(e);
        } finally {
            LdapUtils.closeContext(context);
        }
    }

    @Override
    public void deletePatient(String username, String patientId) {
        DirContext context = connect();
        try {
            LdapName name = dn(username);
            if (patientId == null || patientId.equals(patientIdOf(context, name))) {
                destroy(context, name);
            }
        } catch (NamingException e) {
            throw new DirectoryUnavailableException(e);
        } finally {
            LdapUtils.closeContext(context);
        }
    }

    private void add(DirContext context, LdapName name, PatientRegistration registration,
            String patientId) throws NamingException {
        String username = registration.username();
        String givenName = registration.givenName();
        String surname = registration.surname();
        Attribute objectClass = new BasicAttribute("objectClass");
        objectClass.add("top");
        objectClass.add("person");
        objectClass.add("organizationalPerson");
        objectClass.add("user");
        Attributes attributes = new BasicAttributes(true);
        attributes.put(objectClass);
        attributes.put("sAMAccountName", username);
        attributes.put("userPrincipalName", username + "@" + directory.domain());
        attributes.put("userAccountControl", DISABLED_ACCOUNT);
        attributes.put("mail", registration.email());
        attributes.put("employeeNumber", patientId);
        if (givenName != null) {
            attributes.put("givenName", givenName);
        }
        if (surname != null) {
            attributes.put("sn", surname);
        }
        String displayName = String.join(" ", Stream.of(givenName, surname)
                .filter(Objects::nonNull)
                .toList());
        if (!displayName.isEmpty()) {
            attributes.put("displayName", displayName);
        }
        try {
            context.createSubcontext(name, attributes).close();
        } catch (NameAlreadyBoundException taken) {
            // The same name exists in this unit, or as sAMAccountName anywhere in the domain
            throw new UsernameTakenException();
        }
    }

    /** The patient id written in the account, or {@code null} if the account does not exist. */
    private static String patientIdOf(DirContext context, LdapName name) throws NamingException {
        try {
            Attribute id = context.getAttributes(name, new String[] {"employeeNumber"})
                    .get("employeeNumber");
            return id == null ? null : (String) id.get();
        } catch (javax.naming.NameNotFoundException gone) {
            return null;
        }
    }

    private static void destroy(DirContext context, LdapName name) throws NamingException {
        try {
            context.destroySubcontext(name);
        } catch (javax.naming.NameNotFoundException alreadyGone) {
            // Nothing to undo
        }
    }

    private DirContext connect() {
        if (!registrar.configured()) {
            throw new DirectoryUnavailableException(
                    new IllegalStateException("The registration account is not configured"));
        }
        try {
            return contextSource.getContext(
                    registrar.username() + "@" + directory.domain(), registrar.password());
        } catch (org.springframework.ldap.NamingException e) {
            // Also a wrong password of the service account: an operations problem, not the caller's
            throw new DirectoryUnavailableException(e);
        }
    }

    private LdapName dn(String username) throws NamingException {
        return new LdapName("CN=" + Rdn.escapeValue(username) + "," + registrar.patientsOu());
    }

    private static ModificationItem replace(Attribute attribute) {
        return new ModificationItem(DirContext.REPLACE_ATTRIBUTE, attribute);
    }

    /** Active Directory expects the password in double quotes, encoded in UTF-16LE. */
    private static byte[] encode(String password) {
        return ("\"" + password + "\"").getBytes(StandardCharsets.UTF_16LE);
    }

    /**
     * The objectGUID of Active Directory as a UUID. Its first three parts are stored little-endian,
     * so they are turned around; the last eight bytes keep their order.
     */
    static UUID toUuid(byte[] objectGuid) {
        ByteBuffer bytes = ByteBuffer.wrap(objectGuid).order(ByteOrder.LITTLE_ENDIAN);
        long first = Integer.toUnsignedLong(bytes.getInt());
        long second = Short.toUnsignedLong(bytes.getShort());
        long third = Short.toUnsignedLong(bytes.getShort());
        long mostSignificant = first << 32 | second << 16 | third;
        long leastSignificant = bytes.order(ByteOrder.BIG_ENDIAN).getLong();
        return new UUID(mostSignificant, leastSignificant);
    }
}
