package ec.edu.uce.meditrack.identity.adapters.ldap;

import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.UsernameTakenException;
import ec.edu.uce.meditrack.identity.domain.WeakPasswordException;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryProvisioningPort;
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
 * The account is created disabled, receives its password and is enabled only afterwards, so a refused
 * password never leaves a usable account. The password travels only inside the TLS connection and is
 * never logged.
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
    public UUID createPatient(String username, String password) {
        return createPatient(username, password, null, null);
    }

    @Override
    public UUID createPatient(String username, String password, String givenName, String surname) {
        DirContext context = connect();
        try {
            LdapName name = dn(username);
            add(context, name, username, givenName, surname);
            try {
                context.modifyAttributes(name, new ModificationItem[] {
                    replace(new BasicAttribute("unicodePwd", encode(password)))});
            } catch (InvalidAttributeValueException | OperationNotSupportedException refused) {
                // constraintViolation or unwillingToPerform: the password policy refused it
                destroy(context, name);
                throw new WeakPasswordException();
            }
            context.modifyAttributes(name, new ModificationItem[] {
                replace(new BasicAttribute("userAccountControl", NORMAL_ACCOUNT))});
            Attributes created = context.getAttributes(name, new String[] {"objectGUID"});
            return LdapDirectoryAdapter.toUuid((byte[]) created.get("objectGUID").get());
        } catch (NamingException e) {
            throw new DirectoryUnavailableException(e);
        } finally {
            LdapUtils.closeContext(context);
        }
    }

    @Override
    public void deletePatient(String username) {
        DirContext context = connect();
        try {
            destroy(context, dn(username));
        } catch (NamingException e) {
            throw new DirectoryUnavailableException(e);
        } finally {
            LdapUtils.closeContext(context);
        }
    }

    private void add(DirContext context, LdapName name, String username, String givenName,
            String surname) throws NamingException {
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
}
