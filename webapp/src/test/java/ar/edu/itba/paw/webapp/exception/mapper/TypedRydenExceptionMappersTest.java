package ar.edu.itba.paw.webapp.exception.mapper;

import java.util.function.Supplier;
import java.util.stream.Stream;

import javax.ws.rs.core.Response;
import javax.ws.rs.ext.ExceptionMapper;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.StaticMessageSource;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.RydenException;
import ar.edu.itba.paw.exception.car.CarBrandNotFoundException;
import ar.edu.itba.paw.exception.car.CarModelNotFoundException;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.exception.car.DuplicatePlateException;
import ar.edu.itba.paw.exception.reservation.ReservationAccessDeniedException;
import ar.edu.itba.paw.exception.reservation.ReservationConflictException;
import ar.edu.itba.paw.exception.user.EmailAlreadyExistsException;
import ar.edu.itba.paw.exception.user.PasswordResetCodeInvalidException;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.exception.PayloadTooLargeException;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

class TypedRydenExceptionMappersTest {

    private static final LocaleMessages MESSAGES = messages(
            MessageKeys.USER_ACCOUNT_NOT_FOUND,
            MessageKeys.CAR_NOT_FOUND,
            MessageKeys.CATALOG_BRAND_NOT_FOUND,
            MessageKeys.CATALOG_MODEL_NOT_FOUND,
            MessageKeys.CAR_PLATE_ALREADY_EXISTS,
            MessageKeys.USER_EMAIL_ALREADY_EXISTS,
            MessageKeys.RESERVATION_CONFLICT_OVERLAP,
            MessageKeys.USER_PASSWORD_RESET_CODE_INVALID,
            MessageKeys.ERROR_PAYLOAD_TOO_LARGE,
            MessageKeys.RESERVATION_CANCEL_NOT_ALLOWED);

    static Stream<Arguments> mappedExceptions() {
        return Stream.of(
                row(new UserNotFoundExceptionMapper(MESSAGES),
                        new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND), 404),
                row(new CarNotFoundExceptionMapper(MESSAGES), new CarNotFoundException(7L), 404),
                row(new CarBrandNotFoundExceptionMapper(MESSAGES), new CarBrandNotFoundException(7L), 404),
                row(new CarModelNotFoundExceptionMapper(MESSAGES), new CarModelNotFoundException(7L), 404),
                row(new DuplicatePlateExceptionMapper(MESSAGES), new DuplicatePlateException("AB123CD"), 409),
                row(new EmailAlreadyExistsExceptionMapper(MESSAGES),
                        new EmailAlreadyExistsException(MessageKeys.USER_EMAIL_ALREADY_EXISTS), 409),
                row(new ReservationConflictExceptionMapper(MESSAGES),
                        new ReservationConflictException(MessageKeys.RESERVATION_CONFLICT_OVERLAP), 409),
                row(new PasswordResetCodeInvalidExceptionMapper(MESSAGES),
                        new PasswordResetCodeInvalidException(MessageKeys.USER_PASSWORD_RESET_CODE_INVALID), 401),
                row(new PayloadTooLargeExceptionMapper(MESSAGES),
                        new PayloadTooLargeException(MessageKeys.ERROR_PAYLOAD_TOO_LARGE), 413),
                row(new ReservationAccessDeniedExceptionMapper(MESSAGES),
                        ReservationAccessDeniedException.denied(), 403));
    }

    @ParameterizedTest
    @MethodSource("mappedExceptions")
    void testTheStatusOfTheExceptionFamilyIsTheOneOfItsMapper(
            final Supplier<Response> mapped, final RydenException exception, final int status) {
        // 1.Arrange — the exception and its mapper

        // 2.Act
        final Response response = mapped.get();

        // 3.Assert
        Assertions.assertEquals(status, response.getStatus());
    }

    @ParameterizedTest
    @MethodSource("mappedExceptions")
    void testTheAnswerIsAnErrorDtoWithTheCodeOfTheException(
            final Supplier<Response> mapped, final RydenException exception, final int status) {
        // 1.Arrange — the exception and its mapper

        // 2.Act
        final Response response = mapped.get();

        // 3.Assert
        final ErrorDto body = (ErrorDto) response.getEntity();
        Assertions.assertEquals(ErrorDto.mediaType(), response.getMediaType().toString());
        Assertions.assertEquals(exception.getMessageCode(), body.getCode());
        Assertions.assertEquals(status, body.getStatus());
    }

    @ParameterizedTest
    @MethodSource("mappedExceptions")
    void testTheMessageIsTheTranslationOfTheCode(
            final Supplier<Response> mapped, final RydenException exception, final int status) {
        // 1.Arrange — the exception and its mapper

        // 2.Act
        final Response response = mapped.get();

        // 3.Assert
        Assertions.assertEquals("translated " + exception.getMessageCode(),
                ((ErrorDto) response.getEntity()).getMessage());
    }

    private static <E extends RydenException> Arguments row(
            final ExceptionMapper<E> mapper, final E exception, final int status) {
        final Supplier<Response> mapped = () -> mapper.toResponse(exception);
        return Arguments.of(mapped, exception, status);
    }

    private static LocaleMessages messages(final String... codes) {
        final StaticMessageSource source = new StaticMessageSource();
        for (final String code : codes) {
            source.addMessage(code, LocaleContextHolder.getLocale(), "translated " + code);
        }
        return new LocaleMessages(source);
    }
}
