package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import javax.validation.Validation;

import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

import ar.edu.itba.paw.webapp.exception.PayloadTooLargeException;

class BinaryPayloadSupportTest {

    private static final UploadLimit LIMIT = new UploadLimit(4, "image.file.tooLarge", 20);

    private final BinaryPayloadSupport binaryPayloadSupport = new BinaryPayloadSupport(
            new FormValidationSupport(
                    Validation.buildDefaultValidatorFactory().getValidator(), List.of(), new StaticMessageSource()));

    @Test
    void testReadsABodyOfExactlyTheLimit() throws IOException {
        // 1.Arrange
        final byte[] body = {1, 2, 3, 4};

        // 2.Act
        final byte[] read = binaryPayloadSupport.readBounded(new ByteArrayInputStream(body), LIMIT);

        // 3.Assert
        assertArrayEquals(body, read);
    }

    @Test
    void testRejectsABodyOneByteOverTheLimitWithTheMessageOfThatLimit() {
        // 1.Arrange
        final InputStream body = new ByteArrayInputStream(new byte[] {1, 2, 3, 4, 5});

        // 2.Act
        final PayloadTooLargeException thrown = assertThrows(
                PayloadTooLargeException.class, () -> binaryPayloadSupport.readValidatedBody(body, LIMIT));

        // 3.Assert
        assertEquals("image.file.tooLarge", thrown.getMessageCode());
        assertArrayEquals(new Object[] {20}, thrown.getMessageArgs());
    }

    @Test
    void testStopsReadingAnEndlessBody() {
        // 1.Arrange
        final InputStream endless = new InputStream() {
            @Override
            public int read() {
                return 0;
            }
        };

        // 2.Act / 3.Assert
        assertThrows(PayloadTooLargeException.class, () -> binaryPayloadSupport.readBounded(endless, LIMIT));
    }

    @Test
    void testReadsAMissingBodyAsEmpty() throws IOException {
        // 1.Arrange — no body

        // 2.Act
        final byte[] read = binaryPayloadSupport.readBounded(null, LIMIT);

        // 3.Assert
        assertEquals(0, read.length);
    }
}
