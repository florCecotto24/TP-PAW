package ar.edu.itba.paw.exception;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class RydenExceptionTest {

    /**
     * Concrete subclass for exercising {@link RydenException}'s contract directly,
     * since {@code RydenException} is abstract.
     */
    private static final class TestException extends RydenException {
        TestException(final String messageCode, final Object... args) {
            super(messageCode, args);
        }

        TestException(final Throwable cause, final String messageCode, final Object... args) {
            super(cause, messageCode, args);
        }
    }

    @Test
    void testGetMessageReturnsTheRawMessageCode() {
        // 1.Arrange / 2.Act
        final TestException ex = new TestException("some.error.key", 1, "two");

        // 3.Assert
        Assertions.assertEquals("some.error.key", ex.getMessage());
    }

    @Test
    void testGetMessageArgsReturnsDefensiveCopySoExternalMutationDoesNotLeak() {
        // 1.Arrange
        final TestException ex = new TestException("k", "original");

        // 2.Act
        final Object[] borrowed = ex.getMessageArgs();
        borrowed[0] = "tampered";

        // 3.Assert
        Assertions.assertArrayEquals(new Object[]{"original"}, ex.getMessageArgs());
    }

    @Test
    void testConstructorTreatsNullVarargsAsEmptyArray() {
        // 1.Arrange / 2.Act
        final TestException ex = new TestException("k", (Object[]) null);

        // 3.Assert
        Assertions.assertNotNull(ex.getMessageArgs());
        Assertions.assertEquals(0, ex.getMessageArgs().length);
    }

    @Test
    void testCauseIsKeptAndNotAddedToTheMessageArgs() {
        // 1.Arrange
        final IllegalStateException cause = new IllegalStateException("boom");

        // 2.Act
        final TestException ex = new TestException(cause, "k", "arg");

        // 3.Assert
        Assertions.assertSame(cause, ex.getCause());
        Assertions.assertEquals("k", ex.getMessage());
        Assertions.assertArrayEquals(new Object[]{"arg"}, ex.getMessageArgs());
    }
}
