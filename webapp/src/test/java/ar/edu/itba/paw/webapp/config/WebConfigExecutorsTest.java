package ar.edu.itba.paw.webapp.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.Properties;
import java.util.concurrent.ThreadPoolExecutor;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

class WebConfigExecutorsTest {

    private static MockEnvironment shippedEnvironment() throws IOException {
        final Properties shipped = PropertiesLoaderUtils.loadProperties(
                new ClassPathResource("application/application.properties"));
        final MockEnvironment environment = new MockEnvironment();
        environment.getPropertySources().addFirst(new PropertiesPropertySource("shipped", shipped));
        return environment;
    }

    @Test
    void testMailTaskExecutorRunsRejectedMailOnCallerWithConfiguredQueue() throws IOException {
        // 1.Arrange
        final MockEnvironment environment = shippedEnvironment();
        final int expectedCapacity = environment.getProperty("app.mail.pool.queue-capacity", Integer.class);

        // 2.Act
        final ThreadPoolTaskExecutor executor = (ThreadPoolTaskExecutor) new WebConfig().mailTaskExecutor(environment);

        // 3.Assert
        final ThreadPoolExecutor pool = executor.getThreadPoolExecutor();
        assertInstanceOf(ThreadPoolExecutor.CallerRunsPolicy.class, pool.getRejectedExecutionHandler());
        assertEquals(expectedCapacity, pool.getQueue().remainingCapacity());
        executor.shutdown();
    }

    @Test
    void testMailTaskExecutorStartsEveryThreadBeforeQueueing() throws IOException {
        // 1.Arrange
        final MockEnvironment environment = shippedEnvironment();

        // 2.Act
        final ThreadPoolTaskExecutor executor = (ThreadPoolTaskExecutor) new WebConfig().mailTaskExecutor(environment);

        // 3.Assert
        final ThreadPoolExecutor pool = executor.getThreadPoolExecutor();
        assertTrue(pool.getCorePoolSize() > 1, "a single thread lets a chat digest delay a verification code");
        assertEquals(pool.getMaximumPoolSize(), pool.getCorePoolSize());
        assertTrue(pool.allowsCoreThreadTimeOut());
        executor.shutdown();
    }

    @Test
    void testTaskSchedulerUsesConfiguredPoolSize() throws IOException {
        // 1.Arrange
        final MockEnvironment environment = shippedEnvironment();
        final int expectedPoolSize = environment.getProperty("app.scheduler.pool-size", Integer.class);

        // 2.Act
        final ThreadPoolTaskScheduler scheduler = new WebConfig().taskScheduler(environment);
        scheduler.initialize();

        // 3.Assert
        assertTrue(expectedPoolSize > 1, "a single thread lets one slow task delay every other schedule");
        assertEquals(expectedPoolSize, scheduler.getScheduledThreadPoolExecutor().getCorePoolSize());
        scheduler.shutdown();
    }
}
