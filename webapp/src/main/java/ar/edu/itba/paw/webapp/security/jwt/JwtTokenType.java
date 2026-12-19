package ar.edu.itba.paw.webapp.security.jwt;

/**
 * JWT claim discriminator for access vs refresh tokens (LINEAMIENTOS §1.8).
 */
public enum JwtTokenType {
    ACCESS("access"),
    REFRESH("refresh");

    private final String claimValue;

    JwtTokenType(final String claimValue) {
        this.claimValue = claimValue;
    }

    public String getClaimValue() {
        return claimValue;
    }

    public boolean isRefresh() {
        return this == REFRESH;
    }

    public static JwtTokenType fromClaim(final String value) {
        for (final JwtTokenType type : values()) {
            if (type.claimValue.equals(value)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown JWT token type.");
    }
}
