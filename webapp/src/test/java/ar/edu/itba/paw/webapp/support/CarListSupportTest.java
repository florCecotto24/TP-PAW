package ar.edu.itba.paw.webapp.support;

import java.net.URI;
import java.util.List;
import java.util.Optional;

import javax.ws.rs.BadRequestException;
import javax.ws.rs.NotAcceptableException;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;
import javax.ws.rs.core.Variant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.services.car.CarListingPolicyService;
import ar.edu.itba.paw.services.car.CarMarketInsightService;
import ar.edu.itba.paw.services.car.CarPictureService;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.car.FavCarService;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.user.AdminService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.properties.AppPaginationProperties;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

@ExtendWith(MockitoExtension.class)
class CarListSupportTest {

    private static final int PAGE = 1;
    private static final MediaType CAR_SUMMARY = MediaType.valueOf(VndMediaType.CAR_SUMMARY_V1_JSON);
    private static final MediaType CAR_PRIVATE = MediaType.valueOf(VndMediaType.CAR_PRIVATE_V1_JSON);
    private static final List<Variant> ADMIN_CATALOG_VARIANTS =
            Variant.mediaTypes(CAR_SUMMARY, CAR_PRIVATE).build();
    private static final List<Variant> SUMMARY_ONLY_VARIANTS = Variant.mediaTypes(CAR_SUMMARY).build();

    @Mock
    private CarService carService;
    @Mock
    private CarListingPolicyService carListingPolicyService;
    @Mock
    private CarMarketInsightService carMarketInsightService;
    @Mock
    private AdminService adminService;
    @Mock
    private ReservationService reservationService;
    @Mock
    private FavCarService favCarService;
    @Mock
    private CarPictureService carPictureService;
    @Mock
    private Request request;
    @Mock
    private UriInfo uriInfo;

    private CarListSupport support;
    private int pageSize;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        final AppPaginationProperties paginationProperties = new AppPaginationProperties(new MockEnvironment());
        pageSize = paginationProperties.getUiPageSize();
        support = new CarListSupport(
                carService,
                carListingPolicyService,
                carMarketInsightService,
                adminService,
                new CarResourceAccess(carService, reservationService),
                new PaginationSupport(paginationProperties),
                favCarService,
                carPictureService);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testAdminCatalogReturnsPrivateRepresentationWhenAcceptIsPrivate() {
        // 1.Arrange
        stubAdminCatalogWithOneCar(List.of());
        Mockito.when(request.selectVariant(ADMIN_CATALOG_VARIANTS))
                .thenReturn(new Variant(CAR_PRIVATE, (String) null, null));

        // 2.Act
        final Response response = listCars(null, List.of("all"));

        // 3.Assert
        Assertions.assertEquals(CAR_PRIVATE, response.getMediaType());
    }

    @Test
    void testAdminCatalogReturnsSummaryRepresentationWhenAcceptIsSummary() {
        // 1.Arrange
        stubAdminCatalogWithOneCar(List.of());
        Mockito.when(request.selectVariant(ADMIN_CATALOG_VARIANTS))
                .thenReturn(new Variant(CAR_SUMMARY, (String) null, null));

        // 2.Act
        final Response response = listCars(null, List.of("all"));

        // 3.Assert
        Assertions.assertEquals(CAR_SUMMARY, response.getMediaType());
    }

    @Test
    void testAdminCatalogFiltersByRequestedStatus() {
        // 1.Arrange
        stubAdminCatalogWithOneCar(List.of(Car.Status.PAUSED));
        Mockito.when(request.selectVariant(ADMIN_CATALOG_VARIANTS))
                .thenReturn(new Variant(CAR_PRIVATE, (String) null, null));

        // 2.Act
        final Response response = listCars(null, List.of("paused"));

        // 3.Assert
        Assertions.assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
    }

    @Test
    void testStatusFilterWithoutOwnerRequiresAdmin() {
        // 1.Arrange: no authenticated admin in the security context

        // 2.Act / 3.Assert
        Assertions.assertThrows(AccessDeniedException.class, () -> listCars(null, List.of("paused")));
    }

    @Test
    void testAdminCatalogRejectsNonAdmin() {
        // 1.Arrange: no authenticated admin in the security context

        // 2.Act / 3.Assert
        Assertions.assertThrows(AccessDeniedException.class, () -> listCars(null, List.of("all")));
    }

    @Test
    void testPublicBrowseRejectsPrivateRepresentation() {
        // 1.Arrange
        Mockito.when(request.selectVariant(SUMMARY_ONLY_VARIANTS)).thenReturn(null);

        // 2.Act / 3.Assert
        Assertions.assertThrows(NotAcceptableException.class, () -> listCars(null, null));
    }

    @Test
    void testOwnerFleetRejectsPrivateRepresentation() {
        // 1.Arrange
        Mockito.when(request.selectVariant(SUMMARY_ONLY_VARIANTS)).thenReturn(null);

        // 2.Act / 3.Assert
        Assertions.assertThrows(NotAcceptableException.class, () -> listCars(7L, null));
    }

    @Test
    void testSimilarToReturnsNoContentWhenThereAreNoSimilarCars() {
        // 1.Arrange
        final Car car = Car.builder()
                .id(42L)
                .owner(User.identities(7L, "owner@test.com", "Owner", "User"))
                .plate("AAA000")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(Car.Status.ACTIVE)
                .build();
        Mockito.when(request.selectVariant(SUMMARY_ONLY_VARIANTS))
                .thenReturn(new Variant(CAR_SUMMARY, (String) null, null));
        Mockito.when(carService.getCarById(42L)).thenReturn(Optional.of(car));
        Mockito.when(carService.findSimilarCarCards(42L, pageSize, null)).thenReturn(List.of());

        // 2.Act
        final Response response = listSimilarTo("http://localhost/paw-2026a-08/api/cars/42");

        // 3.Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }

    @Test
    void testSimilarToRejectsAnInvalidCarUrn() {
        // 1.Arrange
        Mockito.when(request.selectVariant(SUMMARY_ONLY_VARIANTS))
                .thenReturn(new Variant(CAR_SUMMARY, (String) null, null));

        // 2.Act / 3.Assert
        Assertions.assertThrows(BadRequestException.class,
                () -> listSimilarTo("http://localhost/paw-2026a-08/api/users/42"));
    }

    @Test
    void testSimilarToHidesACarThatDoesNotExist() {
        // 1.Arrange
        Mockito.when(request.selectVariant(SUMMARY_ONLY_VARIANTS))
                .thenReturn(new Variant(CAR_SUMMARY, (String) null, null));
        Mockito.when(carService.getCarById(42L)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarNotFoundException.class,
                () -> listSimilarTo("http://localhost/paw-2026a-08/api/cars/42"));
    }

    @Test
    void testFavoriteOfListsTheViewersOwnFavorites() {
        // 1.Arrange
        Mockito.when(request.selectVariant(SUMMARY_ONLY_VARIANTS))
                .thenReturn(new Variant(CAR_SUMMARY, (String) null, null));
        Mockito.when(favCarService.findMyFavorites(5L, 0, pageSize))
                .thenReturn(new Page<>(List.of(), 0, pageSize, 0L));

        // 2.Act
        final Response response = listFavoriteOf("http://localhost/paw-2026a-08/api/users/5", viewer(5L));

        // 3.Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }

    @Test
    void testFavoriteOfRejectsAnotherUsersFavorites() {
        // 1.Arrange
        Mockito.when(request.selectVariant(SUMMARY_ONLY_VARIANTS))
                .thenReturn(new Variant(CAR_SUMMARY, (String) null, null));

        // 2.Act / 3.Assert
        Assertions.assertThrows(AccessDeniedException.class,
                () -> listFavoriteOf("http://localhost/paw-2026a-08/api/users/5", viewer(6L)));
    }

    @Test
    void testFavoriteOfRejectsAnonymousCallers() {
        // 1.Arrange
        Mockito.when(request.selectVariant(SUMMARY_ONLY_VARIANTS))
                .thenReturn(new Variant(CAR_SUMMARY, (String) null, null));

        // 2.Act / 3.Assert
        Assertions.assertThrows(AccessDeniedException.class,
                () -> listFavoriteOf("http://localhost/paw-2026a-08/api/users/5", null));
    }

    @Test
    void testRejectsAnUnknownSortToken() {
        // 1.Arrange: no stubs, validation runs before any query

        // 2.Act / 3.Assert
        Assertions.assertThrows(BadRequestException.class, () -> listBrowse("cheapest", null));
    }

    @Test
    void testRejectsAFromDateThatIsNotIso() {
        // 1.Arrange: no stubs, validation runs before any query

        // 2.Act / 3.Assert
        Assertions.assertThrows(BadRequestException.class, () -> listBrowse(null, "17/12/2026"));
    }

    @Test
    void testAdminCatalogReturnsNoContentPastTheLastPage() {
        // 1.Arrange
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(
                "admin@example.com", "x", List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        Mockito.when(request.selectVariant(ADMIN_CATALOG_VARIANTS))
                .thenReturn(new Variant(CAR_PRIVATE, (String) null, null));
        Mockito.when(adminService.listCars(List.of(), 0, pageSize))
                .thenReturn(new Page<>(List.of(), 0, pageSize, 3L));

        // 2.Act
        final Response response = listCars(null, List.of("all"));

        // 3.Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }

    private Response listBrowse(final String sort, final String from) {
        return support.listCars(PAGE, null, null, null, null, null, null, null, null, null, null, null, null,
                null, from, null, false, null, null, null, sort, null, request, uriInfo);
    }

    private Response listFavoriteOf(final String userUrn, final RydenUserDetails viewer) {
        return support.listCars(PAGE, null, null, null, null, userUrn, null, null, null, null, null, null, null,
                null, null, null, false, null, null, null, null, viewer, request, uriInfo);
    }

    private static RydenUserDetails viewer(final long userId) {
        return new RydenUserDetails(userId, "u@example.com", "A", "B", "hash", List.of(), null, 0);
    }

    private Response listSimilarTo(final String carUrn) {
        return support.listCars(PAGE, null, null, null, carUrn, null, null, null, null, null, null, null, null,
                null, null, null, false, null, null, null, null, null, request, uriInfo);
    }

    private void stubAdminCatalogWithOneCar(final List<Car.Status> statuses) {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(
                "admin@example.com", "x", List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        final User owner = User.identities(7L, "owner@test.com", "Owner", "User");
        final Car car = Car.builder()
                .id(42L)
                .owner(owner)
                .plate("AAA000")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(statuses.isEmpty() ? Car.Status.ACTIVE : statuses.get(0))
                .build();
        Mockito.when(adminService.listCars(statuses, 0, pageSize)).thenReturn(new Page<>(List.of(car), 0, pageSize, 1L));
        Mockito.when(uriInfo.getBaseUriBuilder())
                .thenAnswer(invocation -> UriBuilder.fromUri("http://localhost/paw-2026a-08/api/"));
        Mockito.when(uriInfo.getRequestUri())
                .thenReturn(URI.create("http://localhost/paw-2026a-08/api/cars?status=all"));
    }

    private Response listCars(final Long ownerId, final List<String> status) {
        return support.listCars(
                PAGE,
                null,
                null,
                ownerId,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                null,
                status,
                null,
                null,
                request,
                uriInfo);
    }
}
