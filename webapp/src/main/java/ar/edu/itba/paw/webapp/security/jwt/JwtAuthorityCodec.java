package ar.edu.itba.paw.webapp.security.jwt;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** Reads the comma-separated {@code authorities} claim of a token back into Spring authorities. */
final class JwtAuthorityCodec {

    private static final String SEPARATOR = ",";

    private JwtAuthorityCodec() {
    }

    static Collection<SimpleGrantedAuthority> decode(final String encoded) {
        if (encoded == null || encoded.isBlank()) {
            return List.of();
        }
        final List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        for (final String authority : encoded.split(SEPARATOR)) {
            if (!authority.isBlank()) {
                authorities.add(new SimpleGrantedAuthority(authority.trim()));
            }
        }
        return authorities;
    }
}
