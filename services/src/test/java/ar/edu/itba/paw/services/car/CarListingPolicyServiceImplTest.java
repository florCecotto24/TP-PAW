package ar.edu.itba.paw.services.car;

import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserBlockReason;
import ar.edu.itba.paw.services.user.UserService;

@ExtendWith(MockitoExtension.class)
class CarListingPolicyServiceImplTest {

    private static final long OWNER_ID = 7L;

    @Mock
    private UserService userService;

    private CarListingPolicyServiceImpl policyService;

    @BeforeEach
    void setUp() {
        policyService = new CarListingPolicyServiceImpl(userService);
    }

    @Test
    void testABlockedOwnerIsRejected() {
        // 1.Arrange
        final User owner = User.builder().id(OWNER_ID).email("o@example.com").forename("O").surname("W").build();
        owner.block(UserBlockReason.ADMIN);
        Mockito.when(userService.getUserById(OWNER_ID)).thenReturn(Optional.of(owner));

        // 2.Act
        final CarValidationException thrown = Assertions.assertThrows(
                CarValidationException.class, () -> policyService.requireOwnerNotBlocked(OWNER_ID));

        // 3.Assert
        Assertions.assertEquals(MessageKeys.CAR_MUTATION_OWNER_BLOCKED, thrown.getMessageCode());
    }

    @Test
    void testAnInsuranceWhoseBytesAreNotOfItsTypeIsRejected() {
        // 1.Arrange
        final byte[] notAPdf = {1, 2, 3, 4};

        // 2.Act
        final CarValidationException thrown = Assertions.assertThrows(
                CarValidationException.class,
                () -> policyService.assertInsurancePayloadValid("application/pdf", notAPdf));

        // 3.Assert
        Assertions.assertEquals(MessageKeys.CAR_INSURANCE_INVALID, thrown.getMessageCode());
    }
}
