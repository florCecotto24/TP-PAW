package ar.edu.itba.paw.webapp.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.support.ResourcePropertySource;
import org.springframework.mail.javamail.JavaMailSender;
import org.thymeleaf.TemplateEngine;

class SpringMailConfigTest {

    private static SpringMailConfig configFor(final String... activeProfiles) throws IOException {
        final StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources()
                .addFirst(new ResourcePropertySource("classpath:mail/config/emailconfig.properties"));
        environment.getPropertySources()
                .addFirst(new MapPropertySource("test", Map.of("mail.server.password", "secret")));
        environment.setActiveProfiles(activeProfiles);
        final GenericApplicationContext context = new GenericApplicationContext();
        final SpringMailConfig config = new SpringMailConfig();
        config.setApplicationContext(context);
        config.setEnvironment(environment);
        return config;
    }

    private static List<Boolean> cacheableFlags(final TemplateEngine engine) {
        return engine.getTemplateResolvers().stream()
                .map(resolver -> Stream.of("text/sample", "html/sample", "<p></p>")
                        .map(name -> resolver.resolveTemplate(engine.getConfiguration(), null, name, null))
                        .filter(Objects::nonNull)
                        .findFirst()
                        .orElseThrow()
                        .getValidity().isCacheable())
                .collect(Collectors.toList());
    }

    @Test
    void testTemplateResolversAreCachedOutsideTheLocalProfile() throws IOException {
        // 1.Arrange
        final SpringMailConfig config = configFor();

        // 2.Act
        final List<Boolean> flags = cacheableFlags(config.emailTemplateEngine());

        // 3.Assert
        assertEquals(3, flags.size());
        assertTrue(flags.stream().allMatch(Boolean::booleanValue));
    }

    @Test
    void testTemplateResolversAreNotCachedInTheLocalProfile() throws IOException {
        // 1.Arrange
        final SpringMailConfig config = configFor("local");

        // 2.Act
        final List<Boolean> flags = cacheableFlags(config.emailTemplateEngine());

        // 3.Assert
        assertEquals(3, flags.size());
        assertFalse(flags.stream().anyMatch(Boolean::booleanValue));
    }

    @Test
    void testMailSenderLoadsTheJavaMailProperties() throws IOException {
        // 1.Arrange
        final SpringMailConfig config = configFor();
        final GenericApplicationContext context = new GenericApplicationContext();
        config.setApplicationContext(context);

        // 2.Act
        final JavaMailSender sender = config.mailSender();

        // 3.Assert
        assertNotNull(sender);
    }
}
