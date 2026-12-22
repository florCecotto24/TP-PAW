package ar.edu.itba.paw.persistence.user;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import javax.persistence.EntityManager;
import javax.persistence.LockModeType;
import javax.persistence.PersistenceContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserBlockReason;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.models.util.format.EmailNormalizer;
import ar.edu.itba.paw.models.util.time.AppTimezone;

import static ar.edu.itba.paw.persistence.util.JpaQueryUtils.escapeLike;

@Transactional(readOnly = true)
@Repository
public class UserJpaDao implements UserDao {

    @PersistenceContext
    private EntityManager em;

    private final Clock clock;

    @Autowired
    public UserJpaDao(final Clock clock) {
        this.clock = clock;
    }

    @Override
    @Transactional
    public User createUser(final String email, final String forename, final String surname,
                           final String passwordHash, final UserRole role,
                           final boolean emailValidated, final Long assignedByUserId) {
        final String normalizedEmail = EmailNormalizer.normalize(email);
        final LocalDate memberSince = LocalDate.now(clock.withZone(AppTimezone.WALL_ZONE));
        final User user = User.builder()
                .email(normalizedEmail)
                .forename(forename)
                .surname(surname)
                .passwordHash(passwordHash)
                .emailValidated(emailValidated)
                .memberSince(memberSince)
                .licenseValidated(false)
                .identityValidated(false)
                .userRole(role)
                .roleAssignedBy(assignedByUserId)
                .build();
        em.persist(user);
        // Flush now so a unique-constraint violation surfaces here, inside the service's try/catch,
        // as a DataIntegrityViolationException (not later at commit as a 500).
        em.flush();
        return user;
    }

    @Override
    public Optional<User> getUserById(final long id) {
        return Optional.ofNullable(em.find(User.class, id));
    }

    @Override
    @Transactional
    public Optional<User> getUserByIdForUpdate(final long id) {
        final User user = em.find(User.class, id);
        if (user != null) {
            // refresh discards unflushed changes: flush first so this transaction's own writes survive
            // when it locks the same user twice (e.g. clearing the picture and then a document).
            em.flush();
            // refresh, not find(..., lock): find returns the cached instance without re-reading it.
            em.refresh(user, LockModeType.PESSIMISTIC_WRITE);
        }
        return Optional.ofNullable(user);
    }

    @Override
    public boolean isBlocked(final long id) {
        // Scalar projection: Hibernate runs the SELECT instead of answering from the persistence context.
        return em.createQuery("SELECT u.blocked FROM User u WHERE u.id = :id", Boolean.class)
                .setParameter("id", id)
                .getResultList()
                .stream()
                .findFirst()
                .orElse(false);
    }

    @Override
    public Optional<Integer> findPasswordVersion(final long id) {
        return em.createQuery("SELECT u.passwordVersion FROM User u WHERE u.id = :id", Integer.class)
                .setParameter("id", id)
                .getResultList()
                .stream()
                .findFirst();
    }

    @Override
    public List<User> getUsersByIds(final Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }
        return em.createQuery("FROM User u WHERE u.id IN :ids", User.class)
                .setParameter("ids", ids)
                .getResultList();
    }

    @Override
    public Optional<User> findByEmail(final String email) {
        final String normalizedEmail = EmailNormalizer.normalize(email);
        return em.createQuery("FROM User u WHERE u.email = :email AND u.deletedAt IS NULL", User.class)
                .setParameter("email", normalizedEmail)
                .getResultList().stream().findFirst();
    }

    @Override
    public Optional<User> findByEmailForAuthentication(final String email) {
        return findByEmail(email);
    }

    @Override
    @Transactional
    public void updateUserName(final long userId, final String forename, final String surname) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.setForename(forename);
        user.setSurname(surname);
    }

    @Override
    @Transactional
    public void updatePhoneNumber(final long userId, final String phoneNumber) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.setPhoneNumber(phoneNumber);
    }

    @Override
    @Transactional
    public void updateBirthDate(final long userId, final LocalDate birthDate) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.setBirthDate(birthDate);
    }

    @Override
    @Transactional
    public void updateAbout(final long userId, final String about) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.setAbout(about);
    }

    @Override
    @Transactional
    public void updateProfilePictureId(final long userId, final Long profilePictureImageId) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.setProfilePicture(
                profilePictureImageId != null ? em.getReference(Image.class, profilePictureImageId) : null);
    }

    @Override
    @Transactional
    public void updateLicenseDocument(final long userId, final long fileId, final boolean validated) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.setLicenseFile(em.getReference(StoredFile.class, fileId));
        user.setLicenseValidated(validated);
    }

    @Override
    @Transactional
    public void clearLicenseDocument(final long userId) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.setLicenseFile(null);
        user.setLicenseValidated(false);
    }

    @Override
    @Transactional
    public void updateIdentityDocument(final long userId, final long fileId, final boolean validated) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.setIdentityFile(em.getReference(StoredFile.class, fileId));
        user.setIdentityValidated(validated);
    }

    @Override
    @Transactional
    public void clearIdentityDocument(final long userId) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.setIdentityFile(null);
        user.setIdentityValidated(false);
    }

    @Override
    @Transactional
    public void updateEmailValidated(final long userId, final boolean validated) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.setEmailValidated(validated);
    }

    @Override
    @Transactional
    public void updatePasswordHash(final long userId, final String passwordHash) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.setPasswordHash(passwordHash);
        user.bumpPasswordVersion();
    }

    @Override
    @Transactional
    public void updateLatestLocale(final long userId, final String localeTag) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        final Locale incoming = localeTag == null || localeTag.isBlank()
                ? null
                : Locale.forLanguageTag(localeTag.trim().replace('_', '-'));
        // Idempotency guard: skip dirty-checking when the stored locale already matches the
        // requested one. Avoids an UPDATE on every page render when the user keeps the same
        // language (the navbar locale toggle fires this for every signed-in request).
        final Locale current = user.getLatestLocale().orElse(null);
        if (Objects.equals(current, incoming)) {
            return;
        }
        user.setLatestLocale(incoming);
    }

    @Override
    @Transactional
    public void updateRatingAsRider(final long userId, final java.math.BigDecimal average) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.setRatingAsRider(average);
    }

    @Override
    @Transactional
    public void updateRatingAsOwner(final long userId, final java.math.BigDecimal average) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.setRatingAsOwner(average);
    }

    @Override
    public long countAdmins() {
        return em.createQuery(
                        "SELECT COUNT(u) FROM User u WHERE u.userRole = :role AND u.deletedAt IS NULL", Long.class)
                .setParameter("role", UserRole.ADMIN)
                .getSingleResult();
    }

    @Override
    public List<UserRole> findRolesForUser(final long userId) {
        return em.createQuery("SELECT u.userRole FROM User u WHERE u.id = :id", UserRole.class)
                .setParameter("id", userId)
                .getResultList();
    }

    @Override
    @Transactional
    public void updateUserRoleAndGrantor(final long userId, final UserRole role, final Long assignedByUserId) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.setUserRole(role);
        user.setRoleAssignedBy(assignedByUserId);
    }

    @Override
    @Transactional
    public void blockUser(final long userId, final UserBlockReason reason) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.block(reason);
    }

    @Override
    @Transactional
    public void unblockUser(final long userId) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.unblock();
    }

    @Override
    @Transactional
    public boolean unblockUserIfBlockedFor(final long userId, final UserBlockReason reason) {
        final User user = em.find(User.class, userId);
        if (user == null || user.getBlockReason().filter(reason::equals).isEmpty()) {
            return false;
        }
        user.unblock();
        return true;
    }

    @Override
    public Page<User> findAllUsersPaginated(final int page, final int pageSize) {
        return findUsersPaginated(page, pageSize, null, null, null);
    }

    @Override
    public Page<User> findUsersPaginated(
            final int page,
            final int pageSize,
            final Boolean blocked,
            final UserRole role,
            final String query) {
        final StringBuilder where = new StringBuilder(" WHERE u.deleted_at IS NULL ");
        if (blocked != null) {
            where.append("AND u.blocked = :blocked ");
        }
        if (role != null) {
            where.append("AND u.user_role = :role ");
        }
        if (query != null && !query.isBlank()) {
            // Match email, given name, family name, or full "forename surname" (admin quick find).
            where.append("AND (LOWER(u.email) LIKE :q ESCAPE '\\' "
                    + "OR LOWER(u.forename) LIKE :q ESCAPE '\\' "
                    + "OR LOWER(u.surname) LIKE :q ESCAPE '\\' "
                    + "OR LOWER(u.forename || ' ' || u.surname) LIKE :q ESCAPE '\\') ");
        }
        final String whereClause = where.toString();

        final javax.persistence.Query countQuery = em.createNativeQuery(
                "SELECT COUNT(*) FROM users u" + whereClause);
        bindUserListFilters(countQuery, blocked, role, query);
        final long total = ((Number) countQuery.getSingleResult()).longValue();

        final javax.persistence.Query idQuery = em.createNativeQuery(
                "SELECT u.id FROM users u"
                        + whereClause
                        + "ORDER BY u.id ASC LIMIT :limit OFFSET :offset");
        bindUserListFilters(idQuery, blocked, role, query);
        idQuery.setParameter("limit", pageSize);
        idQuery.setParameter("offset", page * pageSize);
        @SuppressWarnings("unchecked")
        final List<Number> pageIds = idQuery.getResultList();
        if (pageIds.isEmpty()) {
            return new Page<>(Collections.emptyList(), page, pageSize, total);
        }
        final List<Long> ids = pageIds.stream().map(Number::longValue).collect(Collectors.toList());
        final List<User> hydrated = em.createQuery("FROM User u WHERE u.id IN :ids", User.class)
                .setParameter("ids", ids)
                .getResultList();
        final List<User> sorted = hydrated.stream()
                .sorted(Comparator.comparingLong(User::getId))
                .collect(Collectors.toList());
        return new Page<>(sorted, page, pageSize, total);
    }

    private static void bindUserListFilters(
            final javax.persistence.Query query,
            final Boolean blocked,
            final UserRole role,
            final String queryText) {
        if (blocked != null) {
            query.setParameter("blocked", blocked);
        }
        if (role != null) {
            query.setParameter("role", role.persistenceName());
        }
        if (queryText != null && !queryText.isBlank()) {
            query.setParameter("q", "%" + escapeLike(queryText.trim().toLowerCase(Locale.ROOT)) + "%");
        }
    }

    @Override
    @Transactional
    public void updateIdentityValidated(final long userId, final boolean validated) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.setIdentityValidated(validated);
    }

    @Override
    @Transactional
    public void updateLicenseValidated(final long userId, final boolean validated) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.setLicenseValidated(validated);
    }

    @Override
    @Transactional
    public void updateCbu(final long userId, final String cbu) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.setCbu(cbu);
    }

    @Override
    @Transactional
    public void markDeleted(final long userId, final OffsetDateTime deletedAt, final String unusableHash) {
        final User user = em.find(User.class, userId);
        if (user == null) {
            return;
        }
        user.anonymize(deletedAt, unusableHash);
    }
}
