package ar.edu.itba.paw.webapp.filter;

import java.io.IOException;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;

import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.web.filter.GenericFilterBean;

import ar.edu.itba.paw.webapp.i18n.RydenLocaleResolver;

/**
 * Populates {@link LocaleContextHolder} from {@link RydenLocaleResolver} for the request. {@code web.xml} runs it
 * twice: before Spring Security (so the 401s of the security chain speak the request's language) and after it
 * (when the signed-in user is known).
 */
public final class RydenLocaleFilter extends GenericFilterBean {

    private final RydenLocaleResolver localeResolver;

    public RydenLocaleFilter(final RydenLocaleResolver localeResolver) {
        this.localeResolver = localeResolver;
    }

    @Override
    public void doFilter(final ServletRequest request, final ServletResponse response,
                         final FilterChain filterChain) throws ServletException, IOException {
        LocaleContextHolder.setLocale(localeResolver.resolveLocale((HttpServletRequest) request));
        try {
            filterChain.doFilter(request, response);
        } finally {
            LocaleContextHolder.resetLocaleContext();
        }
    }
}
