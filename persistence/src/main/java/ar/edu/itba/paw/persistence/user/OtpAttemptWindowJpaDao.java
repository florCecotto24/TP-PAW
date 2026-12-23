package ar.edu.itba.paw.persistence.user;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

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
    @Transactional(readOnly = true)
    public Optional<OtpAttemptWindow> findByEmailKey(final String emailKey) {
        return Optional.ofNullable(em.find(OtpAttemptWindow.class, emailKey));
    }

    @Override
    public void deleteByEmailKey(final String emailKey) {
        lockByEmailKey(emailKey).ifPresent(em::remove);
    }

    @Override
    public OtpAttemptWindow registerFailure(
            final String emailKey, final Instant now, final Duration lockoutWindow) {
        final Optional<OtpAttemptWindow> locked = lockByEmailKey(emailKey);
        if (locked.isEmpty()) {
            // A copy loaded before the row was deleted is still managed and makes persist throw.
            Optional.ofNullable(em.find(OtpAttemptWindow.class, emailKey)).ifPresent(em::detach);
            final OtpAttemptWindow opened = OtpAttemptWindow.openedAt(emailKey, now);
            em.persist(opened);
            // Flush now so a concurrent first failure surfaces here as a DataIntegrityViolationException.
            em.flush();
            return opened;
        }
        final OtpAttemptWindow existing = locked.get();
        em.refresh(existing);
        existing.registerFailure(now, lockoutWindow);
        return existing;
    }

    @Override
    public int deleteStartedBefore(final Instant cutoff) {
        // Bulk DELETE: an expired window no longer limits anything, so there is no reason to load the rows one by one.
        return em.createQuery("DELETE FROM OtpAttemptWindow w WHERE w.windowStart < :cutoff")
                .setParameter("cutoff", cutoff)
                .executeUpdate();
    }

    private Optional<OtpAttemptWindow> lockByEmailKey(final String emailKey) {
        // Not find + refresh: refreshing a row that a concurrent transaction deleted marks this one rollback-only.
        return em.createQuery("SELECT w FROM OtpAttemptWindow w WHERE w.emailKey = :emailKey", OtpAttemptWindow.class)
                .setParameter("emailKey", emailKey)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList()
                .stream()
                .findFirst();
    }
}
