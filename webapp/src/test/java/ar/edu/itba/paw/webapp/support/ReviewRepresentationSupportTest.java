package ar.edu.itba.paw.webapp.support;

import java.net.URI;
import java.util.List;
import java.util.Optional;

import javax.validation.ConstraintViolationException;
import javax.validation.Validation;
import javax.ws.rs.NotFoundException;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;

import org.springframework.context.support.StaticMessageSource;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.env.MockEnvironment;

import ar.edu.itba.paw.models.domain.reservation.ReservationParticipantRole;
import ar.edu.itba.paw.models.domain.review.Review;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.services.file.ImageService;
import ar.edu.itba.paw.services.review.ReviewService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.properties.AppPaginationProperties;

@ExtendWith(MockitoExtension.class)
class ReviewRepresentationSupportTest {

    @Mock
    private ReviewService reviewService;
    @Mock
    private ImageService imageService;
    @Mock
    private UriInfo uriInfo;

    private ReviewRepresentationSupport support;
    private int pageSize;

    @BeforeEach
    void setUp() {
        final AppPaginationProperties paginationProperties = new AppPaginationProperties(new MockEnvironment());
        pageSize = paginationProperties.getCarPublicReviewsPageSize();
        support = new ReviewRepresentationSupport(
                reviewService,
                new PaginationSupport(paginationProperties),
                new FormValidationSupport(
                        Validation.buildDefaultValidatorFactory().getValidator(), List.of(), new StaticMessageSource()),
                imageService);
    }

    @Test
    void testListWithoutFiltersReturnsPublicReviewsWithContent() {
        // 1.Arrange
        final Review rated = Mockito.mock(Review.class, Answers.RETURNS_DEEP_STUBS);
        Mockito.when(reviewService.getPublicReviewEntities(0, pageSize))
                .thenReturn(new Page<>(List.of(rated), 0, pageSize, 1L));
        Mockito.when(uriInfo.getBaseUriBuilder())
                .thenAnswer(invocation -> UriBuilder.fromUri("http://localhost/paw-2026a-08/api/"));
        Mockito.when(uriInfo.getRequestUri())
                .thenReturn(URI.create("http://localhost/paw-2026a-08/api/reviews"));

        // 2.Act
        final Response response = support.listReviews(null, null, null, null, 1, null, uriInfo);

        // 3.Assert
        Assertions.assertEquals(MediaType.valueOf(VndMediaType.REVIEW_LIST_V1_JSON), response.getMediaType());
    }

    @Test
    void testListWithoutFiltersReturnsNoContentWhenThereAreNoPublicReviews() {
        // 1.Arrange
        Mockito.when(reviewService.getPublicReviewEntities(0, pageSize))
                .thenReturn(new Page<>(List.of(), 0, pageSize, 0L));

        // 2.Act
        final Response response = support.listReviews(null, null, null, null, 1, null, uriInfo);

        // 3.Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }

    @Test
    void testListRejectsMoreThanOneFilter() {
        // 1.Arrange: carId and recipientUserId at the same time

        // 2.Act / 3.Assert
        Assertions.assertThrows(ConstraintViolationException.class,
                () -> support.listReviews(7L, 9L, null, null, 1, null, uriInfo));
    }

    @Test
    void testListRejectsARecipientRoleWithoutARecipient() {
        // 1.Arrange: a role and no recipientUserId

        // 2.Act / 3.Assert
        Assertions.assertThrows(ConstraintViolationException.class,
                () -> support.listReviews(7L, null, ReservationParticipantRole.OWNER, null, 1, null, uriInfo));
    }

    @Test
    void testListReservationReviewsPaginatesWithLinkHeaderAndTotalCount() {
        // 1.Arrange
        final Review review = Mockito.mock(Review.class, Answers.RETURNS_DEEP_STUBS);
        Mockito.when(review.getId()).thenReturn(11L);
        Mockito.when(review.getReservationId()).thenReturn(42L);
        Mockito.when(review.getImage()).thenReturn(Optional.empty());
        Mockito.when(reviewService.getReservationReviewEntities(42L, 0, 1))
                .thenReturn(new Page<>(List.of(review), 0, 1, 2L));
        Mockito.when(uriInfo.getBaseUriBuilder())
                .thenAnswer(invocation -> UriBuilder.fromUri("http://localhost/paw-2026a-08/api/"));
        Mockito.when(uriInfo.getRequestUri())
                .thenReturn(URI.create("http://localhost/paw-2026a-08/api/reviews?reservation=/api/reservations/42&page=1&pageSize=1"));

        // 2.Act
        final Response response = support.listReviews(null, null, null, 42L, 1, 1, uriInfo);

        // 3.Assert
        Assertions.assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
        Assertions.assertEquals(2L, response.getHeaderString("X-Total-Count") == null
                ? -1L : Long.parseLong(response.getHeaderString("X-Total-Count")));
        Assertions.assertFalse(response.getLinks().isEmpty());
        Assertions.assertNotNull(response.getLink("next"));
    }

    @Test
    void testReviewImageIsNotFoundWhenTheReviewHasNoImage() {
        // 1.Arrange
        final Review review = Mockito.mock(Review.class);
        Mockito.when(review.getImage()).thenReturn(Optional.empty());
        Mockito.when(reviewService.getReviewById(3L)).thenReturn(Optional.of(review));

        // 2.Act / 3.Assert
        Assertions.assertThrows(NotFoundException.class, () -> support.getReviewImage(3L, null, null));
    }
}
