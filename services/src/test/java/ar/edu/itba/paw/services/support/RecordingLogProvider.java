package ar.edu.itba.paw.services.support;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.slf4j.ILoggerFactory;
import org.slf4j.IMarkerFactory;
import org.slf4j.Marker;
import org.slf4j.event.Level;
import org.slf4j.helpers.BasicMarkerFactory;
import org.slf4j.helpers.LegacyAbstractLogger;
import org.slf4j.helpers.MessageFormatter;
import org.slf4j.helpers.NOPMDCAdapter;
import org.slf4j.spi.MDCAdapter;
import org.slf4j.spi.SLF4JServiceProvider;

/**
 * SLF4J backend of the {@code services} tests, registered in {@code META-INF/services}: keeps what the
 * application logs in memory, each entry with its stack trace, as a log file would show it.
 */
public final class RecordingLogProvider implements SLF4JServiceProvider {

    private static final List<String> ENTRIES = new CopyOnWriteArrayList<>();

    private final IMarkerFactory markerFactory = new BasicMarkerFactory();
    private final MDCAdapter mdcAdapter = new NOPMDCAdapter();

    public static List<String> entries() {
        return List.copyOf(ENTRIES);
    }

    public static void clear() {
        ENTRIES.clear();
    }

    @Override
    public ILoggerFactory getLoggerFactory() {
        return RecordingLogger::new;
    }

    @Override
    public IMarkerFactory getMarkerFactory() {
        return markerFactory;
    }

    @Override
    public MDCAdapter getMDCAdapter() {
        return mdcAdapter;
    }

    @Override
    public String getRequestedApiVersion() {
        return "2.0.99";
    }

    @Override
    public void initialize() {
    }

    private static final class RecordingLogger extends LegacyAbstractLogger {

        private static final long serialVersionUID = 1L;

        private final boolean enabled;

        private RecordingLogger(final String name) {
            this.name = name;
            this.enabled = name.startsWith("ar.edu.itba.paw.");
        }

        @Override
        public boolean isTraceEnabled() {
            return enabled;
        }

        @Override
        public boolean isDebugEnabled() {
            return enabled;
        }

        @Override
        public boolean isInfoEnabled() {
            return enabled;
        }

        @Override
        public boolean isWarnEnabled() {
            return enabled;
        }

        @Override
        public boolean isErrorEnabled() {
            return enabled;
        }

        @Override
        protected String getFullyQualifiedCallerName() {
            return null;
        }

        @Override
        protected void handleNormalizedLoggingCall(
                final Level level, final Marker marker, final String pattern,
                final Object[] arguments, final Throwable throwable) {
            final StringWriter entry = new StringWriter();
            entry.append(level.name()).append(' ').append(MessageFormatter.basicArrayFormat(pattern, arguments));
            if (throwable != null) {
                entry.append(System.lineSeparator());
                throwable.printStackTrace(new PrintWriter(entry, true));
            }
            ENTRIES.add(entry.toString());
        }
    }
}
