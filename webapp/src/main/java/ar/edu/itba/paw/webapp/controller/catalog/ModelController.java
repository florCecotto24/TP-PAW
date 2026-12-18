package ar.edu.itba.paw.webapp.controller.catalog;

import javax.validation.Valid;
import javax.ws.rs.Consumes;
import javax.ws.rs.DELETE;
import javax.ws.rs.DefaultValue;
import javax.ws.rs.GET;
import javax.ws.rs.PATCH;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.CatalogApprovalDto;
import ar.edu.itba.paw.webapp.form.catalog.ModelCreateForm;
import ar.edu.itba.paw.webapp.support.ModelCatalogSupport;
import ar.edu.itba.paw.webapp.support.PaginationSupport;

/**
 * Catalog models: one collection ({@code /models}) and one canonical item ({@code /models/{modelId}}).
 * A brand's models are the {@code brand=<brand URN>} filter. HTTP routing only; binding lives in
 * {@link ModelCatalogSupport}.
 */
@Path("/models")
@Component
public class ModelController {

    private final ModelCatalogSupport modelCatalogSupport;
    private final PaginationSupport paginationSupport;

    @Context
    private UriInfo uriInfo;

    @Autowired
    public ModelController(
            final ModelCatalogSupport modelCatalogSupport,
            final PaginationSupport paginationSupport) {
        this.modelCatalogSupport = modelCatalogSupport;
        this.paginationSupport = paginationSupport;
    }

    // Not a @PreAuthorize candidate: validated models are public and validated=false (pending) is
    // admin-only, which depends on the query param, so the admin gate lives in ModelCatalogSupport.
    @GET
    @Produces(VndMediaType.MODEL_V1_JSON)
    public Response listModels(
            @QueryParam("brand") final String brand,
            @QueryParam("validated") final Boolean validated,
            @QueryParam("page") @DefaultValue("1") final int page,
            @QueryParam("pageSize") final Integer pageSize) {
        return modelCatalogSupport.listModels(
                brand, validated, paginationSupport.forDefaultCollection(page, pageSize), uriInfo);
    }

    @POST
    @Consumes(VndMediaType.MODEL_V1_JSON)
    @Produces(VndMediaType.MODEL_V1_JSON)
    @PreAuthorize("isAuthenticated()")
    public Response createModel(@Valid final ModelCreateForm form) {
        return modelCatalogSupport.createModel(form, uriInfo);
    }

    @GET
    @Path("/{modelId}")
    @Produces(VndMediaType.MODEL_V1_JSON)
    @PreAuthorize("@catalogResourceAccess.canViewModelById(#modelId)")
    public Response getModel(@PathParam("modelId") final long modelId) {
        return modelCatalogSupport.getModel(modelId, uriInfo);
    }

    @GET
    @Path("/{modelId}/price-insight")
    @Produces(VndMediaType.PRICE_MARKET_INSIGHT_V1_JSON)
    @PreAuthorize("@catalogResourceAccess.canViewModelById(#modelId)")
    public Response priceInsight(
            @PathParam("modelId") final long modelId,
            @QueryParam("excludeCarId") final Long excludeCarId) {
        return modelCatalogSupport.priceInsightResponse(modelId, excludeCarId, uriInfo);
    }

    @PATCH
    @Path("/{modelId}")
    @PreAuthorize("@userResourceAccess.isAdmin()")
    @Consumes(VndMediaType.MODEL_V1_JSON)
    @Produces(VndMediaType.MODEL_V1_JSON)
    public Response approveModel(
            @PathParam("modelId") final long modelId,
            @Valid final CatalogApprovalDto patch) {
        return modelCatalogSupport.approveModelIfRequested(
                modelId, Boolean.TRUE.equals(patch.getValidated()), uriInfo);
    }

    @DELETE
    @Path("/{modelId}")
    @PreAuthorize("@userResourceAccess.isAdmin()")
    public Response rejectModel(@PathParam("modelId") final long modelId) {
        return modelCatalogSupport.rejectModelById(modelId);
    }
}
