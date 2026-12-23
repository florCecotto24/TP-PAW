package ar.edu.itba.paw.models.domain.user;

import java.time.Instant;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.FetchType;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.JoinColumn;
import javax.persistence.ManyToOne;
import javax.persistence.SequenceGenerator;
import javax.persistence.Table;

import ar.edu.itba.paw.models.domain.internal.EntityEquality;

/** One-time email verification token row (maps {@code email_verification_codes}). */
@Entity
@Table(name = "email_verification_codes")
public class EmailVerificationCode {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "email_verification_codes_id_seq")
    @SequenceGenerator(name = "email_verification_codes_id_seq", sequenceName = "email_verification_codes_id_seq", allocationSize = 1)
    private long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, length = 32)
    private String salt;

    @Column(nullable = false, length = 64)
    private String code;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /* package */ EmailVerificationCode() {
    }

    public EmailVerificationCode(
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
        if (!(o instanceof EmailVerificationCode)) {
            return false;
        }
        return EntityEquality.equalsByLongId(getId(), ((EmailVerificationCode) o).getId());
    }

    @Override
    public int hashCode() {
        return EntityEquality.hashByLongId(getId());
    }
}
