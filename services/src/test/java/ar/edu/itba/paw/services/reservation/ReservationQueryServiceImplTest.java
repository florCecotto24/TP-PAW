package ar.edu.itba.paw.services.reservation;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.models.util.search.MinimumRating;
import ar.edu.itba.paw.models.util.search.ReservationSearchCriteria;

/** How {@link ReservationQueryServiceImpl} turns the list query params into search criteria. */
@ExtendWith(MockitoExtension.class)
class ReservationQueryServiceImplTest {

    @Mock
    private ReservationService reservationService;

    @InjectMocks
    private ReservationQueryServiceImpl queryService;

    @Test
    void testBuildReservationSearchCriteriaReadsTheMinimumRating() {
        // 1.Arrange
        final List<MinimumRating> rating = List.of(MinimumRating.FIVE, MinimumRating.FOUR);

        // 2.Act
        final ReservationSearchCriteria criteria = queryService.buildReservationSearchCriteria(
                null, 7L, null, null, null, null, null, rating, null, 0, 10, null, null, null);

        // 3.Assert
        Assertions.assertEquals(Optional.of(MinimumRating.FOUR), criteria.getMinimumRating());
    }
}
