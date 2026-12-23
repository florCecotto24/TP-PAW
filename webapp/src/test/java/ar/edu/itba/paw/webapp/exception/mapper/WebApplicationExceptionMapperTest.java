package ar.edu.itba.paw.webapp.exception.mapper;

import java.util.Locale;

import javax.ws.rs.NotAuthorizedException;
import javax.ws.rs.WebApplicationException;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.StaticMessageSource;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.security.jwt.BearerChallenge;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

class WebApplicationExceptionMapperTest {

    private static final Locale SPANISH = Locale.forLanguageTag("es");

    private WebApplicationExceptionMapper mapper;

    @AfterEach
    void resetLocale() {
        LocaleContextHolder.resetLocaleContext();
    }

    @BeforeEach
    void setUp() {
        mapper = new WebApplicationExceptionMapper(new LocaleMessages(new StaticMessageSource()));
    }

    @Test
    void testA401WithoutChallengeGetsTheBearerChallenge() {
        // 1.Arrange
        final WebApplicationException exception = new WebApplicationException(Response.Status.UNAUTHORIZED);

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert
        Assertions.assertEquals(BearerChallenge.DEFAULT, response.getHeaderString(HttpHeaders.WWW_AUTHENTICATE));
    }

    @Test
    void testA401KeepsTheChallengeOfTheThrowSite() {
        // 1.Arrange
        final NotAuthorizedException exception =
                new NotAuthorizedException("Authentication required.", BearerChallenge.INVALID_TOKEN);

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert — copied once, not doubled with the default
        Assertions.assertEquals(BearerChallenge.INVALID_TOKEN, response.getHeaderString(HttpHeaders.WWW_AUTHENTICATE));
    }

    @Test
    void testA403HasNoChallenge() {
        // 1.Arrange
        final WebApplicationException exception = new WebApplicationException(Response.Status.FORBIDDEN);

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert
        Assertions.assertNull(response.getHeaderString(HttpHeaders.WWW_AUTHENTICATE));
    }

    @Test
    void testA406IsWordedInTheLanguageOfTheRequest() {
        // 1.Arrange
        final StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage(MessageKeys.ERROR_NOT_ACCEPTABLE, SPANISH, "No disponible en ese formato.");
        LocaleContextHolder.setLocale(SPANISH);

        // 2.Act
        final Response response = new WebApplicationExceptionMapper(new LocaleMessages(messages))
                .toResponse(new WebApplicationException(Response.Status.NOT_ACCEPTABLE));

        // 3.Assert
        Assertions.assertEquals("No disponible en ese formato.", ((ErrorDto) response.getEntity()).getMessage());
    }
}
