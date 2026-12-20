package ar.edu.itba.paw.persistence.config;

import java.sql.Types;

import org.hibernate.dialect.HSQLDialect;
import org.hibernate.type.StandardBasicTypes;

/**
 * HSQLDB dialect for the tests. The test schema declares {@code TIMESTAMP WITH TIME ZONE} like PostgreSQL,
 * but Hibernate's HSQLDB dialect has no mapping for that JDBC type in native queries. PostgreSQL reports it
 * as a plain {@code TIMESTAMP}, so the tests map it the same way and get a {@link java.sql.Timestamp} back.
 */
public class HsqlTimestampTzDialect extends HSQLDialect {

    public HsqlTimestampTzDialect() {
        super();
        registerHibernateType(Types.TIMESTAMP_WITH_TIMEZONE, StandardBasicTypes.TIMESTAMP.getName());
    }
}
