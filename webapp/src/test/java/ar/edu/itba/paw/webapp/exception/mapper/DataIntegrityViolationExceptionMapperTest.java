package ar.edu.itba.paw.webapp.exception.mapper;

import java.sql.SQLException;

import javax.ws.rs.core.Response;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.dao.DataIntegrityViolationException;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

class DataIntegrityViolationExceptionMapperTest {

    private DataIntegrityViolationExceptionMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new DataIntegrityViolationExceptionMapper(new LocaleMessages(new StaticMessageSource()));
    }

    private static DataIntegrityViolationException withSqlState(final String sqlState) {
        return new DataIntegrityViolationException("violation", new SQLException("db says no", sqlState));
    }

    @Test
    void testUniqueViolationIsAConflict() {
        // 1.Arrange
        final DataIntegrityViolationException exception = withSqlState("23505");

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert
        Assertions.assertEquals(Response.Status.CONFLICT.getStatusCode(), response.getStatus());
    }

    @Test
    void testUniqueViolationUsesTheConflictCode() {
        // 1.Arrange
        final DataIntegrityViolationException exception = withSqlState("23505");

        // 2.Act
        final ErrorDto body = (ErrorDto) mapper.toResponse(exception).getEntity();

        // 3.Assert
        Assertions.assertEquals(MessageKeys.ERROR_CONFLICT, body.getCode());
    }

    @Test
    void testNotNullViolationIsABadRequest() {
        // 1.Arrange
        final DataIntegrityViolationException exception = withSqlState("23502");

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert
        Assertions.assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
    }

    @Test
    void testForeignKeyViolationIsABadRequest() {
        // 1.Arrange — a referenced id that does not exist
        final DataIntegrityViolationException exception = withSqlState("23503");

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert
        Assertions.assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
    }

    @Test
    void testViolationWithoutSqlStateIsABadRequest() {
        // 1.Arrange — e.g. Hibernate's own not-null check, raised before any SQL runs
        final DataIntegrityViolationException exception = new DataIntegrityViolationException("no cause");

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert
        Assertions.assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
    }

    @Test
    void testTheDatabaseMessageIsNeverExposed() {
        // 1.Arrange
        final DataIntegrityViolationException exception = withSqlState("23505");

        // 2.Act
        final ErrorDto body = (ErrorDto) mapper.toResponse(exception).getEntity();

        // 3.Assert
        Assertions.assertFalse(body.getMessage().contains("db says no"));
    }
}
