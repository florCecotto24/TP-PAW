package ar.edu.itba.paw.models.domain.user;

import java.time.Instant;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.FetchType;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.JoinColumn;
import javax.persistence.OneToOne;
import javax.persistence.SequenceGenerator;
import javax.persistence.Table;

import ar.edu.itba.paw.models.domain.internal.EntityEquality;

/** Password reset token row (maps {@code password_reset_codes}). */
@Entity
@Table(name = "password_reset_codes")
public class PasswordResetCode {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "password_reset_codes_id_seq")
    @SequenceGenerator(name = "password_reset_codes_id_seq", sequenceName = "password_reset_codes_id_seq", allocationSize = 1)
    private long id;

    // Without optional = false: with it, hbm2ddl=update adds a second UNIQUE next to the one of the migration.
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(nullable = false, length = 32)
    private String salt;

    /** Salted HMAC-SHA256 hex digest of the mailed OTP (not the plaintext code). */
    @Column(nullable = false, length = 64)
    private String code;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /* package */ PasswordResetCode() {
    }

    public PasswordResetCode(
            final User user,
            final String salt,
            final String code,
            final Instant expiresAt,
            final Instant createdAt) {
        this.user = user;
        this.salt = salt;
        this.code = code;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
    }

    public long getId() {
        return id;
    }

    public long getUserId() {
        return user.getId();
    }

    public String getSalt() {
        return salt;
    }

    public String getCode() {
        return code;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof PasswordResetCode)) {
            return false;
        }
        return EntityEquality.equalsByLongId(getId(), ((PasswordResetCode) o).getId());
    }

    @Override
    public int hashCode() {
        return EntityEquality.hashByLongId(getId());
    }
}
