package ar.edu.itba.paw.webapp.integration;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.sql.DataSource;

import org.springframework.jdbc.datasource.DelegatingDataSource;

/** A pool of one that fails at once instead of waiting: a second connection while the first is taken is an error. */
final class OneConnectionDataSource extends DelegatingDataSource {

    private final AtomicBoolean taken = new AtomicBoolean();

    OneConnectionDataSource(final DataSource target) {
        super(target);
    }

    @Override
    public Connection getConnection() throws SQLException {
        if (!taken.compareAndSet(false, true)) {
            throw new SQLException("A second connection was requested while the first one is taken");
        }
        final Connection connection = super.getConnection();
        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(), new Class<?>[] {Connection.class}, (proxy, method, args) -> {
                    if ("close".equals(method.getName())) {
                        taken.set(false);
                    }
                    try {
                        return method.invoke(connection, args);
                    } catch (final InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }
}
