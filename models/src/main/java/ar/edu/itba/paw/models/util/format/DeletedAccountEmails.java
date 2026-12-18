package ar.edu.itba.paw.models.util.format;

import java.util.Locale;

/**
 * Email addresses of deleted accounts. A deleted user keeps its row with the unique address
 * {@code deleted-<id>@invalid}, so the original address can be registered again.
 *
 * <p>{@code .invalid} is reserved by RFC 2606 and never resolves: nobody can register an address
 * in it, and no mail is sent to one.</p>
 */
public final class DeletedAccountEmails {

    private static final String RESERVED_DOMAIN = "invalid";

    private DeletedAccountEmails() {
    }

    /** The anonymized address of the deleted user {@code userId}, lower-case and unique. */
    public static String forUserId(final long userId) {
        return "deleted-" + userId + "@" + RESERVED_DOMAIN;
    }

    /** Whether {@code email} belongs to the reserved {@code .invalid} domain or one of its subdomains. */
    public static boolean isReservedDomain(final String email) {
        if (email == null) {
            return false;
        }
        final String normalized = email.trim().toLowerCase(Locale.ROOT);
        final int at = normalized.lastIndexOf('@');
        if (at < 0) {
            return false;
        }
        String domain = normalized.substring(at + 1);
        if (domain.endsWith(".")) {
            // A fully qualified domain name may end with the root dot ("invalid.").
            domain = domain.substring(0, domain.length() - 1);
        }
        return domain.equals(RESERVED_DOMAIN) || domain.endsWith("." + RESERVED_DOMAIN);
    }
}
