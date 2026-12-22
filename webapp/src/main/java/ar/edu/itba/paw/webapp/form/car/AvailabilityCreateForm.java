package ar.edu.itba.paw.webapp.form.car;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Null;
import javax.validation.constraints.Pattern;

import org.springframework.format.annotation.DateTimeFormat;

import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.webapp.support.CarRestEnums;
import ar.edu.itba.paw.webapp.validation.ValidationGroups;
import ar.edu.itba.paw.webapp.validation.constraint.car.AvailabilityPatchHasField;
import ar.edu.itba.paw.webapp.validation.constraint.car.EndDateOnOrAfterStartDate;
import ar.edu.itba.paw.webapp.validation.constraint.car.ListingFormValidationSize;
import ar.edu.itba.paw.webapp.validation.constraint.car.ListingPricePerDay;
import ar.edu.itba.paw.webapp.validation.constraint.reservation.CheckOutAfterCheckIn;

/** REST body for availability create/edit ({@code AvailabilityCreateDto}). */
@AvailabilityPatchHasField(groups = ValidationGroups.OnPatchAvailability.class)
@CheckOutAfterCheckIn(groups = ValidationGroups.OnCreateListing.class)
@EndDateOnOrAfterStartDate(groups = {ValidationGroups.OnCreateListing.class, ValidationGroups.OnWithdrawAvailability.class})
public final class AvailabilityCreateForm implements CarAvailabilityTimeWindow {

    /** What a {@code POST} creates: {@code offered} (also when absent) or {@code withdrawn}. */
    @Pattern(regexp = "offered|withdrawn", message = "{validation.availability.kind.unknown}")
    @Null(message = "{validation.availability.kind.fixed}", groups = ValidationGroups.OnPatchAvailability.class)
    private String kind;

    @NotNull(groups = {ValidationGroups.OnCreateListing.class, ValidationGroups.OnWithdrawAvailability.class})
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startDate;

    @NotNull(groups = {ValidationGroups.OnCreateListing.class, ValidationGroups.OnWithdrawAvailability.class})
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endDate;

    @NotNull(message = "{validation.pricePerDay.notNull}", groups = ValidationGroups.OnCreateListing.class)
    @ListingPricePerDay(groups = ValidationGroups.OnCreateListing.class)
    private BigDecimal dayPrice;

    @NotBlank(message = "{validation.startPointStreet.notBlank}", groups = ValidationGroups.OnCreateListing.class)
    @ListingFormValidationSize(
            kind = ListingFormValidationSize.Kind.ADDRESS_STREET,
            messageKey = "validation.startPointStreet.size",
            groups = ValidationGroups.OnCreateListing.class)
    private String startPointStreet;

    @ListingFormValidationSize(
            kind = ListingFormValidationSize.Kind.ADDRESS_NUMBER,
            messageKey = "validation.startPointNumber.size",
            groups = ValidationGroups.OnCreateListing.class)
    @Pattern(regexp = "^[0-9]*$", message = "{validation.startPointNumber.digitsOnly}", groups = ValidationGroups.OnCreateListing.class)
    private String startPointNumber;

    @NotNull(message = "{validation.neighborhood.notNull}", groups = ValidationGroups.OnCreateListing.class)
    private String neighborhoodUri;

    @NotNull(message = "{validation.checkInTime.notNull}", groups = ValidationGroups.OnCreateListing.class)
    @DateTimeFormat(iso = DateTimeFormat.ISO.TIME)
    private LocalTime checkInTime;

    @NotNull(message = "{validation.checkOutTime.notNull}", groups = ValidationGroups.OnCreateListing.class)
    @DateTimeFormat(iso = DateTimeFormat.ISO.TIME)
    private LocalTime checkOutTime;

    /** {@code POST}: absent check-in / check-out times take the defaults. */
    public void applyCreateDefaults() {
        if (checkInTime == null) {
            checkInTime = CarAvailability.DEFAULT_CHECK_IN_TIME;
        }
        if (checkOutTime == null) {
            checkOutTime = CarAvailability.DEFAULT_CHECK_OUT_TIME;
        }
    }

    /**
     * {@code PATCH}: fields absent from the body keep the current values of the period, so only the
     * fields sent are changed.
     */
    public void fillMissingFrom(final CarAvailability current, final String currentNeighborhoodUri) {
        if (startDate == null) {
            startDate = current.getStartInclusive();
        }
        if (endDate == null) {
            endDate = current.getEndInclusive();
        }
        if (dayPrice == null) {
            dayPrice = current.getDayPrice().orElse(null);
        }
        if (startPointStreet == null) {
            startPointStreet = current.getStartPointStreet();
        }
        if (startPointNumber == null) {
            startPointNumber = current.getStartPointNumber().orElse(null);
        }
        if (neighborhoodUri == null) {
            neighborhoodUri = currentNeighborhoodUri;
        }
        if (checkInTime == null) {
            checkInTime = current.getCheckInTime();
        }
        if (checkOutTime == null) {
            checkOutTime = current.getCheckOutTime();
        }
    }

    /** Whether the body withdraws days instead of offering them. */
    public boolean withdraws() {
        return CarRestEnums.toRestName(CarAvailability.Kind.WITHDRAWN).equals(kind);
    }

    public String getKind() {
        return kind;
    }

    public void setKind(final String kind) {
        this.kind = kind;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public void setStartDate(final LocalDate startDate) {
        this.startDate = startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public void setEndDate(final LocalDate endDate) {
        this.endDate = endDate;
    }

    public BigDecimal getDayPrice() {
        return dayPrice;
    }

    public void setDayPrice(final BigDecimal dayPrice) {
        this.dayPrice = dayPrice;
    }

    public String getStartPointStreet() {
        return startPointStreet;
    }

    public void setStartPointStreet(final String startPointStreet) {
        this.startPointStreet = startPointStreet;
    }

    public String getStartPointNumber() {
        return startPointNumber;
    }

    public void setStartPointNumber(final String startPointNumber) {
        this.startPointNumber = startPointNumber;
    }

    public String getNeighborhoodUri() {
        return neighborhoodUri;
    }

    public void setNeighborhoodUri(final String neighborhoodUri) {
        this.neighborhoodUri = neighborhoodUri;
    }

    @Override
    public LocalTime getCheckInTime() {
        return checkInTime;
    }

    public void setCheckInTime(final LocalTime checkInTime) {
        this.checkInTime = checkInTime;
    }

    @Override
    public LocalTime getCheckOutTime() {
        return checkOutTime;
    }

    public void setCheckOutTime(final LocalTime checkOutTime) {
        this.checkOutTime = checkOutTime;
    }
}
