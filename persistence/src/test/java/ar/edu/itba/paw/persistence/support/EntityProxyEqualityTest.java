package ar.edu.itba.paw.persistence.support;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ar.edu.itba.paw.models.domain.user.User;

/** A lazy reference to an entity ({@code getReference}) is equal to, and hashes as, any copy of the same row. */
class EntityProxyEqualityTest extends DaoIntegrationTestSupport {

    @PersistenceContext
    private EntityManager em;

    private long userId;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "proxy@test.com", "Proxy", "Test");
        userId = jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, "proxy@test.com");
    }

    @Test
    void testAProxyIsEqualToACopyOfItsRow() {
        // 1.Arrange
        final User proxy = em.getReference(User.class, userId);
        final User copy = User.identities(userId, "proxy@test.com", "Proxy", "Test");

        // 2.Act
        final boolean equal = proxy.equals(copy) && copy.equals(proxy);

        // 3.Assert
        Assertions.assertTrue(equal);
    }

    @Test
    void testAProxyHashesAsACopyOfItsRow() {
        // 1.Arrange
        final User proxy = em.getReference(User.class, userId);
        final User copy = User.identities(userId, "proxy@test.com", "Proxy", "Test");

        // 2.Act
        final int proxyHash = proxy.hashCode();

        // 3.Assert
        Assertions.assertEquals(copy.hashCode(), proxyHash);
    }

    @Test
    void testCopiesOfDifferentRowsHashDifferently() {
        // 1.Arrange
        final User one = User.identities(userId, "proxy@test.com", "Proxy", "Test");
        final User other = User.identities(userId + 1, "other@test.com", "Other", "Test");

        // 2.Act
        final int oneHash = one.hashCode();

        // 3.Assert
        Assertions.assertNotEquals(other.hashCode(), oneHash);
    }
}
