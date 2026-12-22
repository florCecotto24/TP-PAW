package ar.edu.itba.paw.services.car;


import ar.edu.itba.paw.dto.PublishCarRequest;
import ar.edu.itba.paw.models.dto.car.CarWithCover;

import ar.edu.itba.paw.services.user.AdminService;
/**
 * Orchestrates the "publish car" submit. Encapsulates the decision the controller used to
 * make on its own ("admin auto-validates catalog entry / non-admin gets a pending car /
 * existing catalog entry just publishes") and the brand/model catalog resolution.
 *
 * Lives at the service layer because the decision is application-level orchestration of
 * {@link CarBrandService}, {@link CarModelService}, {@link AdminService} and
 * {@link CarService}. The controller is left with the parts that are genuinely web-only:
 * form binding, session stashes, gallery / insurance validation, and view selection.
 */
public interface CarPublishingService {

    /**
     * Publishes the car with the catalog model the request names by id or, without an id, by brand and
     * model name (creating unvalidated catalog rows when needed). A pending model is approved when the
     * owner is an admin; otherwise the car waits for that approval.
     *
     * @param ownerId owner persisting the car
     * @param request payload coming from the publish form (already validated by the controller)
     * @return the published car
     * @throws ar.edu.itba.paw.exception.car.CarModelNotFoundException when no model has the requested id
     * @throws ar.edu.itba.paw.exception.car.CarPublishPrerequisitesMissingException when the owner
     *         lacks a valid CBU or hasn't uploaded an identity document
     * @throws ar.edu.itba.paw.exception.car.DuplicatePlateException when the plate is taken
     * @throws ar.edu.itba.paw.exception.RydenException for typed publish-time failures
     */
    CarWithCover publishCar(long ownerId, PublishCarRequest request);
}
