package ar.edu.itba.paw.webapp.exception.mapper;

import java.util.List;

import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.security.jwt.BearerChallenge;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

class AccessDeniedExceptionMapperTest {

    private AccessDeniedExceptionMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new AccessDeniedExceptionMapper(new LocaleMessages(new StaticMessageSource()));
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testWithoutAnAuthenticationTheAnswerIs401() {
        // 1.Arrange — an empty security context

        // 2.Act
        final Response response = mapper.toResponse(new AccessDeniedException("denied"));

        // 3.Assert
        Assertions.assertEquals(Response.Status.UNAUTHORIZED.getStatusCode(), response.getStatus());
        Assertions.assertEquals(MessageKeys.ERROR_UNAUTHORIZED, ((ErrorDto) response.getEntity()).getCode());
    }

    @Test
    void testAnAnonymousTokenIsAlsoA401() {
        // 1.Arrange
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));

        // 2.Act
        final Response response = mapper.toResponse(new AccessDeniedException("denied"));

        // 3.Assert
        Assertions.assertEquals(Response.Status.UNAUTHORIZED.getStatusCode(), response.getStatus());
    }

    @Test
    void testA401AdvertisesOnlyTheBearerChallenge() {
        // 1.Arrange — an empty security context

        // 2.Act
        final Response response = mapper.toResponse(new AccessDeniedException("denied"));

        // 3.Assert
        Assertions.assertEquals(BearerChallenge.DEFAULT, response.getHeaderString(HttpHeaders.WWW_AUTHENTICATE));
    }

    @Test
    void testASignedInUserGets403WithTheForbiddenCode() {
        // 1.Arrange
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "user", "n/a", List.of(() -> "ROLE_USER")));

        // 2.Act
        final Response response = mapper.toResponse(new AccessDeniedException("denied"));

        // 3.Assert
        Assertions.assertEquals(Response.Status.FORBIDDEN.getStatusCode(), response.getStatus());
        Assertions.assertEquals(MessageKeys.ERROR_FORBIDDEN, ((ErrorDto) response.getEntity()).getCode());
    }

    @Test
    void testA403DoesNotAskForCredentials() {
        // 1.Arrange
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "user", "n/a", List.of(() -> "ROLE_USER")));

        // 2.Act
        final Response response = mapper.toResponse(new AccessDeniedException("denied"));

        // 3.Assert
        Assertions.assertNull(response.getHeaderString(HttpHeaders.WWW_AUTHENTICATE));
    }

    @Test
    void testTheAnswerIsAnErrorDtoOfTheVendorMediaType() {
        // 1.Arrange — an empty security context

        // 2.Act
        final Response response = mapper.toResponse(new AccessDeniedException("denied"));

        // 3.Assert
        Assertions.assertEquals(ErrorDto.mediaType(), response.getMediaType().toString());
    }

    @Test
    void testTheMessageOfTheExceptionIsNotInTheBody() {
        // 1.Arrange
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "user", "n/a", List.of(() -> "ROLE_USER")));

        // 2.Act
        final Response response = mapper.toResponse(new AccessDeniedException("secret internal rule"));

        // 3.Assert
        Assertions.assertFalse(((ErrorDto) response.getEntity()).getMessage().contains("secret internal rule"));
    }
}
