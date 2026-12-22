package ar.edu.itba.paw.webapp.validation.car;

import java.time.LocalDate;
import java.time.YearMonth;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.webapp.form.car.CarListQueryForm;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarListRanges;

public final class ValidCarListRangesValidator implements ConstraintValidator<ValidCarListRanges, CarListQueryForm> {

    private static final int MAX_YEAR = 9999;

    @Override
    public boolean isValid(final CarListQueryForm form, final ConstraintValidatorContext context) {
        context.disableDefaultConstraintViolation();
        final LocalDate from = form.getFrom();
        final LocalDate until = form.getUntil();
        final YearMonth month = form.getFlexMonth();
        boolean valid = check(from == null || isSearchable(from.getYear()),
                context, "from", "{validation.carSearch.date.invalid}");
        valid &= check(until == null || isSearchable(until.getYear()),
                context, "until", "{validation.carSearch.date.invalid}");
        valid &= check(month == null || isSearchable(month.getYear()),
                context, "flexMonth", "{validation.yearMonth.invalid}");
        valid &= check(from == null || until == null || !from.isAfter(until),
                context, "until", "{validation.carSearch.dates.order}");
        valid &= check(form.getPriceMin() == null || form.getPriceMax() == null
                        || form.getPriceMin().compareTo(form.getPriceMax()) <= 0,
                context, "priceMax", "{validation.carSearch.prices.order}");
        valid &= check(!form.isFlexible() || month != null,
                context, "flexMonth", "{validation.carSearch.flexMonth.required}");
        valid &= check(month == null || form.getFlexDays() == null || form.getFlexDays() <= month.lengthOfMonth(),
                context, "flexDays", "{validation.carSearch.flexDays.range}");
        return valid;
    }

    /** ISO dates admit a signed year of nine digits, which the database cannot compare with. */
    private static boolean isSearchable(final int year) {
        return year >= 1 && year <= MAX_YEAR;
    }

    private static boolean check(
            final boolean valid,
            final ConstraintValidatorContext context,
            final String field,
            final String message) {
        if (!valid) {
            context.buildConstraintViolationWithTemplate(message).addPropertyNode(field).addConstraintViolation();
        }
        return valid;
    }
}
