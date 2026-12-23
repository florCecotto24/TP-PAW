package ar.edu.itba.paw.webapp.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.support.ResourcePropertySource;
import org.springframework.mail.javamail.JavaMailSender;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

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
        assertEquals(2, flags.size());
        assertTrue(flags.stream().allMatch(Boolean::booleanValue));
    }

    @Test
    void testTemplateResolversAreNotCachedInTheLocalProfile() throws IOException {
        // 1.Arrange
        final SpringMailConfig config = configFor("local");

        // 2.Act
        final List<Boolean> flags = cacheableFlags(config.emailTemplateEngine());

        // 3.Assert
        assertEquals(2, flags.size());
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

    @ParameterizedTest
    @CsvSource({
            "html/email-verification-code, mail.emailVerification.intro, en, valid for 7 minutes",
            "html/email-verification-code, mail.emailVerification.intro, es, válido por 7 minutos",
            "html/password-reset-code, mail.passwordReset.intro, en, valid for 7 minutes",
            "html/password-reset-code, mail.passwordReset.intro, es, válido por 7 minutos"
    })
    void testCodeEmailsSayTheConfiguredLifetimeInBothLanguages(
            final String template, final String introKey, final String language, final String lifetime)
            throws IOException {
        // 1.Arrange
        final SpringMailConfig config = configFor();
        final Locale locale = new Locale(language);
        final Context ctx = new Context(locale);
        ctx.setVariable("code", "482913");
        ctx.setVariable("codeTtlMinutes", 7L);
        ctx.setVariable("verifyUrl", "https://ryden.test/verify-email");
        ctx.setVariable("resetUrl", "https://ryden.test/forgot-password");

        // 2.Act
        final String html = config.emailTemplateEngine().process(template, ctx);

        // 3.Assert
        assertTrue(html.contains(config.emailMessageSource().getMessage(introKey, new Object[] {7L}, locale)));
        assertTrue(html.contains(lifetime));
    }

    @ParameterizedTest
    @CsvSource({
            "en, false, does not receive new bookings, still paused",
            "en, true, still paused, does not receive new bookings",
            "es, false, no recibe reservas nuevas, sigue pausado",
            "es, true, sigue pausado, no recibe reservas nuevas"
    })
    void testTheCarRejectionMailSaysWhatHappenedToTheCar(
            final String language, final boolean paused, final String said, final String notSaid) throws IOException {
        // 1.Arrange
        final Context ctx = new Context(new Locale(language));
        ctx.setVariable("vehicleLabel", "Fiat Cronos");
        ctx.setVariable("modelName", "Cronos");
        ctx.setVariable("brandRejected", false);
        ctx.setVariable("modelRejected", true);
        ctx.setVariable("carPaused", paused);

        // 2.Act
        final String html = configFor().emailTemplateEngine().process("html/car-rejected-by-admin-owner", ctx);

        // 3.Assert
        assertTrue(html.contains(said));
        assertFalse(html.contains(notSaid));
    }
}
