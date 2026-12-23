package ar.edu.itba.paw.models.domain.car;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserBlockReason;

class CarTest {

    private static final long OWNER_ID = 5L;

    @Test
    void testAnActiveCarWithAnApprovedModelIsBookable() {
        // 1. Arrange
        final Car car = car(Car.Status.ACTIVE, owner(false));

        // 2. Act
        final boolean bookable = car.isBookable();

        // 3. Assert
        Assertions.assertTrue(bookable);
    }

    @Test
    void testAPausedCarIsNotBookable() {
        // 1. Arrange
        final Car car = car(Car.Status.PAUSED, owner(false));

        // 2. Act
        final boolean bookable = car.isBookable();

        // 3. Assert
        Assertions.assertFalse(bookable);
    }

    @Test
    void testAnActiveCarWithAModelPendingApprovalIsNotBookable() {
        // 1. Arrange
        final Car car = car(Car.Status.ACTIVE, owner(false));
        car.setCarModel(CarModel.builder()
                .id(1L)
                .brand(CarBrand.builder().id(1L).name("Toyota").validated(true).build())
                .name("Corolla")
                .type(Car.Type.SEDAN)
                .validated(false)
                .build());

        // 2. Act
        final boolean bookable = car.isBookable();

        // 3. Assert
        Assertions.assertFalse(bookable);
    }

    @Test
    void testTheActiveCarOfABlockedOwnerIsNotPubliclyListed() {
        // 1. Arrange
        final Car car = car(Car.Status.ACTIVE, owner(true));

        // 2. Act
        final boolean listed = car.isPubliclyListed();

        // 3. Assert
        Assertions.assertFalse(listed);
    }

    @Test
    void testACarIsOwnedOnlyByItsOwner() {
        // 1. Arrange
        final Car car = car(Car.Status.ACTIVE, owner(false));

        // 2. Act
        final boolean byOwner = car.isOwnedBy(OWNER_ID);
        final boolean byAnother = car.isOwnedBy(OWNER_ID + 1);

        // 3. Assert
        Assertions.assertTrue(byOwner);
        Assertions.assertFalse(byAnother);
    }

    private static User owner(final boolean blocked) {
        final User owner = User.identities(OWNER_ID, "o@test.com", "O", "O");
        if (blocked) {
            owner.block(UserBlockReason.ADMIN);
        }
        return owner;
    }

    private static Car car(final Car.Status status, final User owner) {
        return Car.builder()
                .id(1L)
                .owner(owner)
                .plate("ABC123")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(status)
                .build();
    }
}
