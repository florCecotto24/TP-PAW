package ar.edu.itba.paw.webapp.exception.mapper;

import javax.ws.rs.core.Response;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

class OptimisticLockingFailureExceptionMapperTest {

    private final OptimisticLockingFailureExceptionMapper mapper =
            new OptimisticLockingFailureExceptionMapper(new LocaleMessages(new StaticMessageSource()));

    @Test
    void testAStaleWriteIsAConflictWithTheConflictCode() {
        // 1.Arrange — what Spring raises when the @Version check fails at flush or commit
        final ObjectOptimisticLockingFailureException exception =
                new ObjectOptimisticLockingFailureException(User.class, 7L);

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert
        Assertions.assertEquals(Response.Status.CONFLICT.getStatusCode(), response.getStatus());
        Assertions.assertEquals(MessageKeys.ERROR_CONFLICT, ((ErrorDto) response.getEntity()).getCode());
    }
}
