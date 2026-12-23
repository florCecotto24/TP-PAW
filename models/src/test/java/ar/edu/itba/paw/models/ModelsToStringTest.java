package ar.edu.itba.paw.models;

import java.time.OffsetDateTime;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.user.User;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ModelsToStringTest {

    @Test
    void testCarToStringLeavesThePlateOut() {
        // 1.Arrange: no carModel set → brand/model/type all delegate to null
        final Car car = Car.builder()
                .id(1L)
                .owner(User.identities(2L, "o@test.com", "O", "O"))
                .plate("AA123BB")
                .year(2020)
                .powertrain(Car.Powertrain.HYBRID)
                .transmission(Car.Transmission.AUTOMATIC)
                .status(Car.Status.ACTIVE)
                .createdAt(OffsetDateTime.parse("2026-04-05T10:00:00Z"))
                .updatedAt(OffsetDateTime.parse("2026-04-05T11:00:00Z"))
                .build();
        // 2.Act
        final String result = car.toString();
        // 3.Assert
        final String expected = "Car{id=1, ownerId=2, status=ACTIVE, "
                + "createdAt=2026-04-05T10:00Z, updatedAt=2026-04-05T11:00Z, ratingAvg=null}";
        Assertions.assertEquals(expected, result);
    }

    @Test
    void testUserToStringIncludesIdOnly() {
        // 1.Arrange
        final User user = User.identities(1L, "user@example.com", "Ada", "Lovelace");
        // 2.Act
        final String result = user.toString();
        // 3.Assert
        Assertions.assertEquals("User{id=1}", result);
    }

    @Test
    void testImageToStringIncludesDataLengthNotBytes() {
        // 1.Arrange
        final Image image = Image.identified(1L, "cover.jpg", "image/jpeg", new byte[] {1, 2, -1});
        // 2.Act
        final String result = image.toString();
        // 3.Assert
        final String expected = "Image{id=1, name='cover.jpg', contentType='image/jpeg', dataLength=3}";
        Assertions.assertEquals(expected, result);
    }
}
