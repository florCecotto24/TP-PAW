package ar.edu.itba.paw.webapp.exception.mapper;

import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

import ar.edu.itba.paw.exception.user.VerificationCodeInvalidException;
import ar.edu.itba.paw.webapp.security.jwt.BearerChallenge;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

class VerificationCodeInvalidExceptionMapperTest {

    @Test
    void testInvalidCodeIsA401WithABearerChallenge() {
        // 1.Arrange
        final VerificationCodeInvalidExceptionMapper mapper =
                new VerificationCodeInvalidExceptionMapper(new LocaleMessages(new StaticMessageSource()));

        // 2.Act
        final Response response = mapper.toResponse(new VerificationCodeInvalidException("user.verification.codeInvalid"));

        // 3.Assert — RFC 7235 §4.1: every 401 carries WWW-Authenticate
        Assertions.assertEquals(Response.Status.UNAUTHORIZED.getStatusCode(), response.getStatus());
        Assertions.assertEquals(BearerChallenge.DEFAULT, response.getHeaderString(HttpHeaders.WWW_AUTHENTICATE));
    }
}
