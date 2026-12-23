package ar.edu.itba.paw.webapp.form.reservation;

import java.math.BigDecimal;
import java.util.List;

import javax.validation.constraints.DecimalMin;
import javax.validation.constraints.Digits;
import javax.ws.rs.DefaultValue;
import javax.ws.rs.QueryParam;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.util.search.MinimumRating;
import ar.edu.itba.paw.webapp.form.common.PriceLimits;
import ar.edu.itba.paw.webapp.form.common.QueryTokens;
import ar.edu.itba.paw.webapp.support.CarRestEnums;
import ar.edu.itba.paw.webapp.support.ReservationRestEnums;
import ar.edu.itba.paw.webapp.support.RestUriPaths;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarPowertrainList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarTransmissionList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarTypeList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidMinimumRatingList;
import ar.edu.itba.paw.webapp.validation.constraint.reservation.SingleReservationListParty;
import ar.edu.itba.paw.webapp.validation.constraint.reservation.ValidReservationPriceRange;
import ar.edu.itba.paw.webapp.validation.constraint.reservation.ValidReservationSort;
import ar.edu.itba.paw.webapp.validation.constraint.reservation.ValidReservationStatusList;

/** Query params of {@code GET /reservations}. */
@SingleReservationListParty
@ValidReservationPriceRange
public final class ReservationListQueryForm {

    @QueryParam("page")
    @DefaultValue("1")
    private int page;

    @QueryParam("pageSize")
    private Integer pageSize;

    @QueryParam("rider")
    private String rider;

    @QueryParam("owner")
    private String owner;

    @QueryParam("car")
    private String car;

    @QueryParam("status")
    @ValidReservationStatusList
    private List<String> status;

    @QueryParam("q")
    private String q;

    @QueryParam("category")
    @ValidCarTypeList
    private List<String> category;

    @QueryParam("transmission")
    @ValidCarTransmissionList
    private List<String> transmission;

    @QueryParam("powertrain")
    @ValidCarPowertrainList
    private List<String> powertrain;

    @QueryParam("priceMin")
    @DecimalMin(value = "0", message = "{validation.carSearch.price.negative}")
    @Digits(integer = PriceLimits.MAX_DIGITS, fraction = PriceLimits.MAX_DIGITS,
            message = "{validation.carSearch.price.digits}")
    private BigDecimal priceMin;

    @QueryParam("priceMax")
    @DecimalMin(value = "0", message = "{validation.carSearch.price.negative}")
    @Digits(integer = PriceLimits.MAX_DIGITS, fraction = PriceLimits.MAX_DIGITS,
            message = "{validation.carSearch.price.digits}")
    private BigDecimal priceMax;

    @QueryParam("rating")
    @ValidMinimumRatingList
    private List<String> rating;

    @QueryParam("sort")
    @ValidReservationSort
    private String sort;

    public int getPage() {
        return page;
    }

    public Integer getPageSize() {
        return pageSize;
    }

    public String getRider() {
        return rider;
    }

    public Long getRiderId() {
        return RestUriPaths.optionalId(rider, "users");
    }

    public String getOwner() {
        return owner;
    }

    public Long getOwnerId() {
        return RestUriPaths.optionalId(owner, "users");
    }

    public Long getCarId() {
        return RestUriPaths.optionalId(car, "cars");
    }

    public List<Reservation.Status> getStatuses() {
        return QueryTokens.parsed(status, ReservationRestEnums::parseStatus);
    }

    public String getQ() {
        return q;
    }

    public List<Car.Type> getCategories() {
        return QueryTokens.parsed(category, CarRestEnums::parseType);
    }

    public List<Car.Transmission> getTransmissions() {
        return QueryTokens.parsed(transmission, CarRestEnums::parseTransmission);
    }

    public List<Car.Powertrain> getPowertrains() {
        return QueryTokens.parsed(powertrain, CarRestEnums::parsePowertrain);
    }

    public BigDecimal getPriceMin() {
        return priceMin;
    }

    public BigDecimal getPriceMax() {
        return priceMax;
    }

    public List<MinimumRating> getMinimumRatings() {
        return QueryTokens.parsed(rating, CarRestEnums::parseMinimumRating);
    }

    public String getSort() {
        return sort;
    }
}
