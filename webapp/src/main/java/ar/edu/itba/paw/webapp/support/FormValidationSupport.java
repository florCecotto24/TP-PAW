package ar.edu.itba.paw.webapp.support;

import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.validation.ConstraintViolation;
import javax.validation.ConstraintViolationException;
import javax.validation.ElementKind;
import javax.validation.Path;
import javax.validation.Validator;
import javax.validation.metadata.ConstraintDescriptor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.context.NoSuchMessageException;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;

/**
 * Runs Bean Validation with explicit groups on REST request bodies, then optional Spring {@link org.springframework.validation.Validator}s
 * (same cross-field rules as legacy MVC forms).
 */
@Component
public final class FormValidationSupport {

    private final Validator validator;
    private final List<org.springframework.validation.Validator> springValidators;
    private final MessageSource messageSource;

    @Autowired
    public FormValidationSupport(
            final Validator validator,
            final List<org.springframework.validation.Validator> springValidators,
            final MessageSource messageSource) {
        this.validator = validator;
        this.springValidators = springValidators;
        this.messageSource = messageSource;
    }

    public <T> void validate(final T form, final Class<?>... groups) {
        final Set<ConstraintViolation<T>> violations = groups.length == 0
                ? validator.validate(form)
                : validator.validate(form, groups);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }
        validateWithSpringValidators(form);
    }

    private <T> void validateWithSpringValidators(final T form) {
        final BindingResult errors = new BeanPropertyBindingResult(form, form.getClass().getSimpleName());
        for (final org.springframework.validation.Validator springValidator : springValidators) {
            if (springValidator.supports(form.getClass())) {
                springValidator.validate(form, errors);
            }
        }
        if (errors.hasErrors()) {
            throw toConstraintViolationException(errors);
        }
    }

    private ConstraintViolationException toConstraintViolationException(final BindingResult errors) {
        final Set<ConstraintViolation<?>> violations = new LinkedHashSet<>();
        for (final FieldError fieldError : errors.getFieldErrors()) {
            violations.add(new SpringFieldConstraintViolation(
                    fieldError.getField(),
                    message(fieldError),
                    errors.getTarget()));
        }
        return new ConstraintViolationException(violations);
    }

    /**
     * A Spring validator rejects with a message code ({@code rejectValue(field, code)}), so it has no default
     * text: resolve it in the request's language, falling back to the code itself.
     */
    private String message(final FieldError fieldError) {
        try {
            return messageSource.getMessage(fieldError, LocaleContextHolder.getLocale());
        } catch (final NoSuchMessageException ex) {
            return fieldError.getCode();
        }
    }

    private static final class SpringFieldConstraintViolation implements ConstraintViolation<Object> {

        private final String field;
        private final String message;
        private final Object rootBean;

        private SpringFieldConstraintViolation(final String field, final String message, final Object rootBean) {
            this.field = field;
            this.message = message;
            this.rootBean = rootBean;
        }

        @Override
        public String getMessage() {
            return message;
        }

        @Override
        public String getMessageTemplate() {
            return message;
        }

        @Override
        public Object getRootBean() {
            return rootBean;
        }

        @Override
        public Class<Object> getRootBeanClass() {
            @SuppressWarnings("unchecked") // getClass() of an Object is a Class<?>, and the interface asks for Class<Object>
            final Class<Object> type = (Class<Object>) rootBean.getClass();
            return type;
        }

        @Override
        public Object getLeafBean() {
            return rootBean;
        }

        @Override
        public Object[] getExecutableParameters() {
            return null;
        }

        @Override
        public Object getExecutableReturnValue() {
            return null;
        }

        @Override
        public Path getPropertyPath() {
            return new FieldPath(field);
        }

        @Override
        public Object getInvalidValue() {
            return null;
        }

        @Override
        public ConstraintDescriptor<?> getConstraintDescriptor() {
            return null;
        }

        @Override
        public <U> U unwrap(final Class<U> type) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class FieldPath implements Path {

        private final String field;

        private FieldPath(final String field) {
            this.field = field;
        }

        @Override
        public Iterator<Path.Node> iterator() {
            return List.<Path.Node>of(new FieldNode(field)).iterator();
        }

        @Override
        public String toString() {
            return field;
        }
    }

    private static final class FieldNode implements Path.Node {

        private final String name;

        private FieldNode(final String name) {
            this.name = name;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public boolean isInIterable() {
            return false;
        }

        @Override
        public Integer getIndex() {
            return null;
        }

        @Override
        public Object getKey() {
            return null;
        }

        @Override
        public ElementKind getKind() {
            return ElementKind.PROPERTY;
        }

        @Override
        public <T extends Path.Node> T as(final Class<T> nodeType) {
            return nodeType.cast(this);
        }

        @Override
        public String toString() {
            return name;
        }
    }
}
