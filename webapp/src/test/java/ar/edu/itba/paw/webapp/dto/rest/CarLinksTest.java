package ar.edu.itba.paw.webapp.dto.rest;

import java.util.Set;

import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.car.CarCard;

class CarLinksTest {

    private static final String BASE = "http://localhost/paw-2026a-08/api/";

    private UriInfo uriInfo;

    @BeforeEach
    void setUp() {
        uriInfo = Mockito.mock(UriInfo.class);
        Mockito.when(uriInfo.getBaseUriBuilder()).thenAnswer(invocation -> UriBuilder.fromUri(BASE));
    }

    @Test
    void testCoverLinkIsTheCanonicalPictureUrn() {
        // 1.Arrange
        final CarCard card = CarCard.builder().carId(42L).brand("Fiat").model("Cronos").coverPictureId(9L).build();

        // 2.Act
        final CarLinksDto links = CarLinks.forCarCard(card, uriInfo);

        // 3.Assert
        Assertions.assertEquals(BASE + "cars/42/pictures/9", links.getCover());
    }

    @Test
    void testCoverLinkIsOmittedWhenTheCarHasNoPicture() {
        // 1.Arrange
        final CarCard card = CarCard.builder().carId(42L).brand("Fiat").model("Cronos").build();

        // 2.Act
        final CarLinksDto links = CarLinks.forCarCard(card, uriInfo);

        // 3.Assert
        Assertions.assertFalse(LinkRelations.of(links).contains("cover"));
    }

    private static Car carWithModel(final boolean validated) {
        final CarBrand brand = CarBrand.builder().id(3L).name("Fiat").validated(validated).build();
        final Car car = Car.builder()
                .id(42L).owner(User.identities(10L, "owner@test.com", "Owner", "Test")).plate("AB123CD")
                .powertrain(Car.Powertrain.GASOLINE).transmission(Car.Transmission.MANUAL)
                .build();
        car.setCarModel(CarModel.builder()
                .id(7L).brand(brand).name("Cronos").type(Car.Type.SEDAN).validated(validated)
                .build());
        return car;
    }

    @Test
    void testCatalogLinksPointToTheValidatedModel() {
        // 1.Arrange
        final Car car = carWithModel(true);

        // 2.Act
        final CarLinksDto links = CarLinks.forCar(car, null, uriInfo);

        // 3.Assert
        Assertions.assertEquals(BASE + "brands/3/models/7", links.getModel());
        Assertions.assertEquals(BASE + "brands/3", links.getBrand());
    }

    @Test
    void testPriceInsightAlreadyNamesTheCarToLeaveOut() {
        // 1.Arrange
        final Car car = carWithModel(true);

        // 2.Act
        final CarLinksDto links = CarLinks.forCar(car, null, uriInfo);

        // 3.Assert — the client follows the link; it never adds the car itself
        Assertions.assertEquals(
                BASE + "brands/3/models/7/price-insight?excludeCar=http%3A%2F%2Flocalhost%2Fpaw-2026a-08%2Fapi%2Fcars%2F42",
                links.getPriceInsight());
    }

    @Test
    void testTheJsonNamesEveryRelationAsTheContractDoes() {
        // 1.Arrange — a car with a validated model and a cover picture
        final Car car = carWithModel(true);

        // 2.Act
        final Set<String> relations = LinkRelations.of(CarLinks.forCar(car, 9L, uriInfo));

        // 3.Assert — hyphenated names as in openapi.yaml, never the Java field names
        Assertions.assertEquals(Set.of("self", "owner", "model", "brand", "price-insight", "pictures",
                "availabilities", "bookable-segments", "insurance", "earnings", "reservations", "reviews", "similar",
                "cover"),
                relations);
    }

    @Test
    void testEarningsLinkPointsToCarEarningsSubResource() {
        // 1.Arrange
        final Car car = carWithModel(true);

        // 2.Act
        final CarLinksDto links = CarLinks.forCar(car, null, uriInfo);

        // 3.Assert
        Assertions.assertEquals(BASE + "cars/42/earnings", links.getEarnings());
    }

    @Test
    void testReservationsAlreadyNameTheOwnerAndTheCar() {
        // 1.Arrange
        final Car car = carWithModel(true);

        // 2.Act
        final CarLinksDto links = CarLinks.forCar(car, null, uriInfo);

        // 3.Assert — the collection needs the owner; the client adds neither
        Assertions.assertEquals(
                BASE + "reservations?owner=http%3A%2F%2Flocalhost%2Fpaw-2026a-08%2Fapi%2Fusers%2F10"
                        + "&car=http%3A%2F%2Flocalhost%2Fpaw-2026a-08%2Fapi%2Fcars%2F42",
                links.getReservations());
    }

    @Test
    void testReservationsAreOmittedWhenTheOwnerIsUnknown() {
        // 1.Arrange
        final CarCard card = CarCard.builder().carId(42L).brand("Fiat").model("Cronos").build();

        // 2.Act
        final CarLinksDto links = CarLinks.forCarCard(card, uriInfo);

        // 3.Assert
        Assertions.assertFalse(LinkRelations.of(links).contains("reservations"));
    }

    @Test
    void testCatalogLinksAreThereWhileTheModelIsPending() {
        // 1.Arrange
        final Car car = carWithModel(false);

        // 2.Act
        final CarLinksDto links = CarLinks.forCar(car, null, uriInfo);

        // 3.Assert
        Assertions.assertEquals(BASE + "brands/3/models/7", links.getModel());
        Assertions.assertEquals(BASE + "brands/3", links.getBrand());
    }

    @Test
    void testACarWithoutAModelHasNoCatalogLinks() {
        // 1.Arrange — an admin rejected its model
        final Car car = carWithModel(true);
        car.setCarModel(null);

        // 2.Act
        final Set<String> relations = LinkRelations.of(CarLinks.forCar(car, null, uriInfo));

        // 3.Assert
        Assertions.assertEquals(Set.of("self", "owner", "pictures", "availabilities", "bookable-segments",
                "insurance", "earnings", "reservations", "reviews", "similar"), relations);
    }

    @Test
    void testACardHasTheSameLinksAsTheCar() {
        // 1.Arrange
        final CarCard card = CarCard.builder()
                .carId(42L).ownerId(10L).modelId(7L).brandId(3L).coverPictureId(9L).build();
        final Set<String> carRelations = LinkRelations.of(CarLinks.forCar(carWithModel(true), 9L, uriInfo));

        // 2.Act
        final Set<String> relations = LinkRelations.of(CarLinks.forCarCard(card, uriInfo));

        // 3.Assert
        Assertions.assertEquals(carRelations, relations);
    }
}
