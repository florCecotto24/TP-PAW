package ar.edu.itba.paw.services.email;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mockito;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class EmailServiceImplTest {

    private List<String> sent;
    private EmailServiceImpl emailService;

    static Stream<Method> sendMethods() {
        return Arrays.stream(EmailService.class.getMethods());
    }

    @BeforeEach
    void setUp() {
        sent = new ArrayList<>();
        emailService = new EmailServiceImpl(
                recording(ReservationEmailSender.class),
                recording(OwnerListingEmailSender.class),
                recording(UserAccountEmailSender.class));
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @ParameterizedTest
    @MethodSource("sendMethods")
    void testWithoutATransactionTheMailIsSentAtOnce(final Method method) throws Exception {
        // 1.Arrange — no transaction synchronization is active

        // 2.Act
        send(method);

        // 3.Assert
        Assertions.assertEquals(List.of(method.getName()), sent);
    }

    @ParameterizedTest
    @MethodSource("sendMethods")
    void testInsideATransactionNothingIsSentBeforeTheCommit(final Method method) throws Exception {
        // 1.Arrange
        TransactionSynchronizationManager.initSynchronization();

        // 2.Act
        send(method);

        // 3.Assert
        Assertions.assertTrue(sent.isEmpty());
    }

    @ParameterizedTest
    @MethodSource("sendMethods")
    void testInsideATransactionTheMailIsSentOnceAfterTheCommit(final Method method) throws Exception {
        // 1.Arrange
        TransactionSynchronizationManager.initSynchronization();
        send(method);

        // 2.Act
        commit();

        // 3.Assert
        Assertions.assertEquals(List.of(method.getName()), sent);
    }

    @ParameterizedTest
    @MethodSource("sendMethods")
    void testInsideATransactionThatRollsBackTheMailIsNeverSent(final Method method) throws Exception {
        // 1.Arrange
        TransactionSynchronizationManager.initSynchronization();
        send(method);

        // 2.Act
        rollBack();

        // 3.Assert
        Assertions.assertTrue(sent.isEmpty());
    }

    @Test
    void testTwoMailsOfOneTransactionLeaveInTheOrderTheyWereAsked() throws Exception {
        // 1.Arrange
        TransactionSynchronizationManager.initSynchronization();
        emailService.sendEmailVerificationCode(null);
        emailService.sendAdminPromoted(null);

        // 2.Act
        commit();

        // 3.Assert
        Assertions.assertEquals(List.of("sendEmailVerificationCode", "sendAdminPromoted"), sent);
    }

    /** A sender that writes down the name of each mail instead of sending it. */
    private <T> T recording(final Class<T> sender) {
        return Mockito.mock(sender, invocation -> {
            sent.add(invocation.getMethod().getName());
            return null;
        });
    }

    private void send(final Method method) throws Exception {
        final Object[] arguments = new Object[method.getParameterCount()];
        method.invoke(emailService, arguments);
    }

    private static void commit() {
        for (final TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
            synchronization.afterCommit();
            synchronization.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
        }
    }

    private static void rollBack() {
        for (final TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
            synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        }
    }
}
