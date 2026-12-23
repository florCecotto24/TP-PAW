package ar.edu.itba.paw.webapp.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.zaxxer.hikari.HikariDataSource;

/** The production entity manager factory over a real pool, with the entity manager open for the whole request. */
class WebConfigConnectionReleaseTest {

    private HikariDataSource pool;
    private LocalContainerEntityManagerFactoryBean factoryBean;
    private EntityManager requestEntityManager;
    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        pool = new HikariDataSource();
        pool.setJdbcUrl("jdbc:hsqldb:mem:connection-release");
        pool.setUsername("sa");
        pool.setPassword("");
        pool.setMaximumPoolSize(2);
        final MockEnvironment environment = new MockEnvironment()
                .withProperty("hibernate.hbm2ddl.auto", "none")
                .withProperty("hibernate.dialect", HsqlTimestampTzDialect.class.getName());
        final WebConfig webConfig = new WebConfig();
        factoryBean = webConfig.entityManagerFactory(pool, environment);
        factoryBean.afterPropertiesSet();
        final EntityManagerFactory entityManagerFactory = factoryBean.getObject();
        final PlatformTransactionManager transactionManager = webConfig.transactionManager(entityManagerFactory);
        transaction = new TransactionTemplate(transactionManager);
        requestEntityManager = entityManagerFactory.createEntityManager();
        TransactionSynchronizationManager.bindResource(
                entityManagerFactory, new EntityManagerHolder(requestEntityManager));
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.unbindResource(factoryBean.getObject());
        requestEntityManager.close();
        factoryBean.destroy();
        pool.close();
    }

    @Test
    void testTheConnectionIsBackInThePoolOnceTheTransactionCommits() {
        // 2.Act
        final Integer duringTransaction = transaction.execute(status -> {
            query();
            return activeConnections();
        });

        // 3.Assert
        assertEquals(1, duringTransaction);
        assertTrue(requestEntityManager.isOpen());
        assertEquals(0, activeConnections());
    }

    @Test
    void testAnAfterCommitCallbackHoldsNoConnection() {
        // 1.Arrange
        final ConnectionsAfterCommit callback = new ConnectionsAfterCommit();

        // 2.Act
        transaction.executeWithoutResult(status -> {
            query();
            TransactionSynchronizationManager.registerSynchronization(callback);
        });

        // 3.Assert
        assertEquals(0, callback.active);
    }

    private final class ConnectionsAfterCommit implements TransactionSynchronization {

        private int active = -1;

        @Override
        public void afterCommit() {
            active = activeConnections();
        }
    }

    private void query() {
        requestEntityManager.createNativeQuery("VALUES (1)").getSingleResult();
    }

    private int activeConnections() {
        return pool.getHikariPoolMXBean().getActiveConnections();
    }
}
