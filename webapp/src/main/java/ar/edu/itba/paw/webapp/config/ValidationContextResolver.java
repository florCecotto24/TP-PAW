package ar.edu.itba.paw.webapp.config;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.validation.MessageInterpolator;
import javax.validation.ParameterNameProvider;
import javax.validation.Validation;
import javax.ws.rs.CookieParam;
import javax.ws.rs.FormParam;
import javax.ws.rs.HeaderParam;
import javax.ws.rs.MatrixParam;
import javax.ws.rs.PathParam;
import javax.ws.rs.QueryParam;
import javax.ws.rs.ext.ContextResolver;
import javax.ws.rs.ext.Provider;

import org.glassfish.jersey.media.multipart.FormDataParam;
import org.glassfish.jersey.server.validation.ValidationConfig;
import org.hibernate.validator.messageinterpolation.ResourceBundleMessageInterpolator;
import org.hibernate.validator.resourceloading.PlatformResourceBundleLocator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.validation.beanvalidation.SpringConstraintValidatorFactory;

/**
 * Localized Bean Validation messages for JAX-RS ({@code messages*.properties} keys on forms), and one validator
 * instance per constraint: Jersey's default factory would hand every constraint the Spring singleton of a
 * {@code @Component} validator, so the {@code initialize} of one constraint would overwrite another's settings.
 */
@Provider
public final class ValidationContextResolver implements ContextResolver<ValidationConfig> {

    private final AutowireCapableBeanFactory beanFactory;

    @Autowired
    public ValidationContextResolver(final AutowireCapableBeanFactory beanFactory) {
        this.beanFactory = beanFactory;
    }

    @Override
    public ValidationConfig getContext(final Class<?> type) {
        final ValidationConfig config = new ValidationConfig();
        config.constraintValidatorFactory(new SpringConstraintValidatorFactory(beanFactory));
        config.messageInterpolator(new LocaleAwareMessageInterpolator());
        config.parameterNameProvider(new ContractParameterNameProvider());
        return config;
    }

    private static final class ContractParameterNameProvider implements ParameterNameProvider {

        @Override
        public List<String> getParameterNames(final Constructor<?> constructor) {
            return names(constructor.getParameters());
        }

        @Override
        public List<String> getParameterNames(final Method method) {
            return names(method.getParameters());
        }

        private static List<String> names(final Parameter[] parameters) {
            final List<String> names = new ArrayList<>(parameters.length);
            for (final Parameter parameter : parameters) {
                names.add(contractName(parameter));
            }
            return names;
        }

        private static String contractName(final Parameter parameter) {
            if (parameter.isAnnotationPresent(QueryParam.class)) {
                return parameter.getAnnotation(QueryParam.class).value();
            }
            if (parameter.isAnnotationPresent(PathParam.class)) {
                return parameter.getAnnotation(PathParam.class).value();
            }
            if (parameter.isAnnotationPresent(FormDataParam.class)) {
                return parameter.getAnnotation(FormDataParam.class).value();
            }
            if (parameter.isAnnotationPresent(FormParam.class)) {
                return parameter.getAnnotation(FormParam.class).value();
            }
            if (parameter.isAnnotationPresent(HeaderParam.class)) {
                return parameter.getAnnotation(HeaderParam.class).value();
            }
            if (parameter.isAnnotationPresent(CookieParam.class)) {
                return parameter.getAnnotation(CookieParam.class).value();
            }
            if (parameter.isAnnotationPresent(MatrixParam.class)) {
                return parameter.getAnnotation(MatrixParam.class).value();
            }
            // JAX-RS: the parameter without an annotation is the request body.
            return "body";
        }
    }

    private static final class LocaleAwareMessageInterpolator implements MessageInterpolator {

        private final MessageInterpolator delegate;

        private LocaleAwareMessageInterpolator() {
            delegate = Validation.byDefaultProvider()
                    .configure()
                    .messageInterpolator(new ResourceBundleMessageInterpolator(
                            new PlatformResourceBundleLocator("messages/messages")))
                    .buildValidatorFactory()
                    .getMessageInterpolator();
        }

        @Override
        public String interpolate(final String messageTemplate, final Context context) {
            return delegate.interpolate(messageTemplate, context, LocaleContextHolder.getLocale());
        }

        @Override
        public String interpolate(final String messageTemplate, final Context context, final Locale locale) {
            return delegate.interpolate(messageTemplate, context, LocaleContextHolder.getLocale());
        }
    }
}
