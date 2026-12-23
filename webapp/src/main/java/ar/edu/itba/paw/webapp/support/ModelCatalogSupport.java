package ar.edu.itba.paw.webapp.support;

import java.net.URI;
import java.util.List;
import java.util.stream.Collectors;

import javax.ws.rs.core.GenericEntity;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.car.CarModelNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.services.car.CarMarketInsightService;
import ar.edu.itba.paw.services.car.CarModelService;
import ar.edu.itba.paw.services.user.AdminService;
import ar.edu.itba.paw.webapp.api.common.PaginationLinks;
import ar.edu.itba.paw.webapp.dto.rest.ModelDto;
import ar.edu.itba.paw.webapp.dto.rest.PriceMarketInsightDto;
import ar.edu.itba.paw.webapp.form.catalog.ModelCreateForm;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;
import ar.edu.itba.paw.webapp.util.RestUriUtils;

/**
 * HTTP orchestration for the models of a brand ({@code /brands/{id}/models}). A model asked for under another
 * brand answers the same 404 as a missing one.
 */
@Component
public final class ModelCatalogSupport {

    private final CarModelService carModelService;
    private final CarMarketInsightService carMarketInsightService;
    private final AdminService adminService;
    private final CatalogResourceAccess catalogResourceAccess;
    private final CarResourceAccess carResourceAccess;

    @Autowired
    public ModelCatalogSupport(
            final CarModelService carModelService,
            final CarMarketInsightService carMarketInsightService,
            final AdminService adminService,
            final CatalogResourceAccess catalogResourceAccess,
            final CarResourceAccess carResourceAccess) {
        this.carModelService = carModelService;
        this.carMarketInsightService = carMarketInsightService;
        this.adminService = adminService;
        this.catalogResourceAccess = catalogResourceAccess;
        this.carResourceAccess = carResourceAccess;
    }

    /**
     * {@code GET /brands/{id}/models}: one page of the brand's validated models, or of its pending ones with
     * {@code validated=false} (admin-only in {@code WebAuthConfig}).
     */
    public Response listModels(
            final long brandId,
            final Boolean validated,
            final PaginationParams paging,
            final UriInfo uriInfo) {
        catalogResourceAccess.requireViewableBrand(brandId);
        final Page<CarModel> modelPage = carModelService.findPage(
                brandId, !Boolean.FALSE.equals(validated), paging.getZeroBasedPage(), paging.getPageSize());
        final List<ModelDto> dtos = modelPage.getContent().stream()
                .map(model -> ModelDto.from(model, uriInfo))
                .collect(Collectors.toList());
        if (dtos.isEmpty()) {
            return PaginationLinks.emptyPage(
                    uriInfo, paging.getPage(), paging.getPageSize(), modelPage.getTotalItems());
        }
        final Response.ResponseBuilder builder = Response.ok(new GenericEntity<List<ModelDto>>(dtos) {})
                .header(PaginationLinks.TOTAL_COUNT_HEADER, modelPage.getTotalItems());
        PaginationLinks.add(
                builder, uriInfo, paging.getPage(), paging.getPageSize(), (int) modelPage.getTotalItems());
        return builder.build();
    }

    /** {@code POST /brands/{id}/models} → {@code 201} + {@code Location}. */
    public Response createModel(final long brandId, final ModelCreateForm form, final UriInfo uriInfo) {
        final Car.Type type = CarRestEnums.parseType(form.getType());
        final CarModel model = carModelService.createUnvalidated(brandId, form.getName(), type)
                .orElseThrow(() -> new IllegalStateException("Model name and type required"));
        final URI location = RestUriUtils.modelUri(uriInfo, brandId, model.getId());
        return Response.created(location).entity(ModelDto.from(model, uriInfo)).build();
    }

    private CarModel requireModel(final long brandId, final long modelId) {
        return carModelService.findById(modelId)
                .filter(model -> model.getBrandId() == brandId)
                .orElseThrow(() -> new CarModelNotFoundException(modelId));
    }

    /** The id of the model that a URN names, {@code null} without a URN; a URN that names no model is a 404. */
    public Long optionalModelId(final String modelUri) {
        if (modelUri == null || modelUri.isBlank()) {
            return null;
        }
        final RestUriPaths.BrandModelIds ids = RestUriPaths.parseModelUri(modelUri);
        return requireModel(ids.brandId(), ids.modelId()).getId();
    }

    /** Pending models are hidden from non-admins by {@code @PreAuthorize} on the resource. */
    public Response getModel(final long brandId, final long modelId, final UriInfo uriInfo) {
        return Response.ok(ModelDto.from(requireModel(brandId, modelId), uriInfo)).build();
    }

    public Response approveModel(
            final long brandId, final long modelId, final long actingAdminId, final UriInfo uriInfo) {
        requireModel(brandId, modelId);
        return Response.ok(ModelDto.from(adminService.validateCatalogEntry(modelId, actingAdminId), uriInfo)).build();
    }

    /** Catalog rejection → {@code 204}. */
    public Response rejectModel(final long brandId, final long modelId, final long actingAdminId) {
        requireModel(brandId, modelId);
        adminService.rejectCatalogEntry(modelId, actingAdminId);
        return Response.noContent().build();
    }

    /**
     * {@code excludeCarId} must be a car the viewer can read ({@code GET /cars/{id}} rules): a hidden car gets
     * the same 404 as a missing one, so its existence and model do not leak.
     */
    public Response priceInsightResponse(
            final long brandId,
            final long modelId,
            final Long excludeCarId,
            final RydenUserDetails viewer,
            final UriInfo uriInfo) {
        requireModel(brandId, modelId);
        if (excludeCarId != null) {
            carResourceAccess.requireViewableCar(excludeCarId, viewer);
        }
        return carMarketInsightService.getPriceMarketInsightForModel(modelId, excludeCarId)
                .map(insight -> Response.ok(PriceMarketInsightDto.from(insight, brandId, modelId, uriInfo)).build())
                .orElseGet(() -> Response.noContent().build());
    }
}
