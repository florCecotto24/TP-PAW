package ar.edu.itba.paw.persistence.user;

import java.time.Duration;
import java.time.Instant;

import javax.persistence.EntityManager;
import javax.persistence.LockModeType;
import javax.persistence.PersistenceContext;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.domain.user.OtpAttemptWindow;

@Transactional
@Repository
public class OtpAttemptWindowJpaDao implements OtpAttemptWindowDao {

    @PersistenceContext
    private EntityManager em;

    @Override
    public void deleteByEmailKey(final String emailKey) {
        // Not find + refresh: refreshing a row that a concurrent clear deleted marks the transaction rollback-only.
        em.createQuery("SELECT w FROM OtpAttemptWindow w WHERE w.emailKey = :emailKey", OtpAttemptWindow.class)
                .setParameter("emailKey", emailKey)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList()
                .forEach(em::remove);
    }

    @Override
    public OtpAttemptWindow registerFailure(
            final String emailKey, final Instant now, final Duration lockoutWindow) {
        final OtpAttemptWindow existing = em.find(OtpAttemptWindow.class, emailKey);
        if (existing == null) {
            final OtpAttemptWindow opened = OtpAttemptWindow.openedAt(emailKey, now);
            em.persist(opened);
            // Flush now so a concurrent first failure surfaces here as a DataIntegrityViolationException.
            em.flush();
            return opened;
        }
        em.flush();
        em.refresh(existing, LockModeType.PESSIMISTIC_WRITE);
        existing.registerFailure(now, lockoutWindow);
        return existing;
    }

    @Override
    public int deleteStartedBefore(final Instant cutoff) {
        return em.createQuery("DELETE FROM OtpAttemptWindow w WHERE w.windowStart < :cutoff")
                .setParameter("cutoff", cutoff)
                .executeUpdate();
    }
}
