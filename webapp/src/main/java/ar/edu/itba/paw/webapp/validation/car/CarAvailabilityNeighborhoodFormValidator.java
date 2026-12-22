package ar.edu.itba.paw.webapp.validation.car;

import ar.edu.itba.paw.services.location.LocationService;
import ar.edu.itba.paw.webapp.form.car.AvailabilityCreateForm;
import ar.edu.itba.paw.webapp.support.RestUriPaths;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.validation.Errors;
import org.springframework.validation.Validator;

import javax.ws.rs.BadRequestException;

/** Spring {@link Validator} ensuring create/edit neighborhood id exists in {@link LocationService}. */
@Component
public final class CarAvailabilityNeighborhoodFormValidator implements Validator {

    private final LocationService locationService;

    @Autowired
    public CarAvailabilityNeighborhoodFormValidator(final LocationService locationService) {
        this.locationService = locationService;
    }

    @Override
    public boolean supports(final Class<?> clazz) {
        return AvailabilityCreateForm.class.isAssignableFrom(clazz);
    }

    @Override
    public void validate(final Object target, final Errors errors) {
        if (!(target instanceof AvailabilityCreateForm availabilityCreateForm)) {
            return;
        }
        // A missing neighborhood is @NotNull's call on creation; a PATCH that leaves it out keeps the current one.
        if (availabilityCreateForm.getNeighborhoodUri() == null) {
            return;
        }
        if (!isNeighborhood(availabilityCreateForm.getNeighborhoodUri())) {
            errors.rejectValue("neighborhoodUri", "validation.neighborhood.invalid");
        }
    }

    private boolean isNeighborhood(final String uri) {
        try {
            final Long id = RestUriPaths.optionalId(uri, "neighborhoods");
            return id != null && locationService.findNeighborhoodById(id).isPresent();
        } catch (final BadRequestException ex) {
            return false;
        }
    }
}
