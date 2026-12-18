package ar.edu.itba.paw.webapp.validation.user;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class NotReservedEmailDomainValidatorTest {

    private final NotReservedEmailDomainValidator validator = new NotReservedEmailDomainValidator();

    @Test
    void testRejectsTheAddressOfADeletedAccount() {
        // 1.Arrange — registering it first would make the deletion of user 42 fail on the unique email.
        final String email = "deleted-42@invalid";

        // 2.Act
        final boolean valid = validator.isValid(email, null);

        // 3.Assert
        Assertions.assertFalse(valid);
    }

    @Test
    void testAcceptsAnOrdinaryAddress() {
        // 1.Arrange
        final String email = "someone@example.com";

        // 2.Act
        final boolean valid = validator.isValid(email, null);

        // 3.Assert
        Assertions.assertTrue(valid);
    }

    @Test
    void testLeavesANullAddressToNotBlank() {
        // 1.Arrange — a missing email is @NotBlank's error, not this one's.
        final String email = null;

        // 2.Act
        final boolean valid = validator.isValid(email, null);

        // 3.Assert
        Assertions.assertTrue(valid);
    }
}
