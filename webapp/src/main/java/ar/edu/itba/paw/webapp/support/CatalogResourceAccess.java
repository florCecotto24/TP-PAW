package ar.edu.itba.paw.webapp.support;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.car.CarBrandNotFoundException;
import ar.edu.itba.paw.exception.car.CarModelNotFoundException;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.services.car.CarBrandService;
import ar.edu.itba.paw.services.car.CarModelService;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.webapp.security.auth.AuthenticationAuthorities;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/**
 * Read access to the brand and model catalog. Validated entries are public; pending ones (proposed while
 * publishing a car, not yet approved) are for admins and for the owner of a car that uses them. To anyone else a
 * pending entry answers the same 404 as a missing one, so its existence does not leak.
 *
 * The {@code *ById} predicates are for {@code @PreAuthorize}: a missing entry passes so the resource's own
 * lookup raises the 404, and a hidden one raises the not-found exception itself (same policy as
 * {@link CarResourceAccess#isOwnerById}).
 */
@Component
public final class CatalogResourceAccess {

    private final CarBrandService carBrandService;
    private final CarModelService carModelService;
    private final CarService carService;
    private final CurrentUserResolver currentUserResolver;

    @Autowired
    public CatalogResourceAccess(
            final CarBrandService carBrandService,
            final CarModelService carModelService,
            final CarService carService,
            final CurrentUserResolver currentUserResolver) {
        this.carBrandService = carBrandService;
        this.carModelService = carModelService;
        this.carService = carService;
        this.currentUserResolver = currentUserResolver;
    }

    public boolean isAdmin() {
        return AuthenticationAuthorities.hasAdminRole(SecurityContextHolder.getContext().getAuthentication());
    }

    public boolean canViewBrandById(final long brandId) {
        carBrandService.findById(brandId).ifPresent(brand -> requireVisible(brand));
        return true;
    }

    /** A model of another brand passes too: under this one it is missing. */
    public boolean canViewModelById(final long brandId, final long modelId) {
        carModelService.findById(modelId)
                .filter(model -> model.getBrandId() == brandId)
                .ifPresent(model -> requireVisible(model));
        return true;
    }

    /** For the models of a brand ({@code GET /brands/{id}/models}): missing and hidden brands are both 404. */
    public CarBrand requireViewableBrand(final long brandId) {
        final CarBrand brand = carBrandService.findById(brandId)
                .orElseThrow(() -> new CarBrandNotFoundException(brandId));
        requireVisible(brand);
        return brand;
    }

    private void requireVisible(final CarBrand brand) {
        if (brand.isValidated() || isAdmin()) {
            return;
        }
        final RydenUserDetails viewer = currentUserResolver.currentPrincipalOrNull();
        if (viewer == null || !carService.ownsCarOfBrand(viewer.getUserId(), brand.getId())) {
            throw new CarBrandNotFoundException(brand.getId());
        }
    }

    private void requireVisible(final CarModel model) {
        if (model.isValidated() || isAdmin()) {
            return;
        }
        final RydenUserDetails viewer = currentUserResolver.currentPrincipalOrNull();
        if (viewer == null || !carService.ownsCarOfModel(viewer.getUserId(), model.getId())) {
            throw new CarModelNotFoundException(model.getId());
        }
    }
}
