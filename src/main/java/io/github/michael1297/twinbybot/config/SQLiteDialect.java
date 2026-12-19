package io.github.michael1297.twinbybot.config;

import org.hibernate.boot.model.relational.SqlStringGenerationContext;
import org.hibernate.dialect.unique.CreateTableUniqueDelegate;
import org.hibernate.dialect.unique.UniqueDelegate;
import org.hibernate.mapping.Table;

/** Hibernate's SQLite dialect only emits single-column UNIQUE constraints during schema updates. */
public class SQLiteDialect extends org.hibernate.community.dialect.SQLiteDialect {

    private final UniqueDelegate unique = new CreateTableUniqueDelegate(this) {
        @Override
        public String getTableCreationUniqueConstraintsFragment(Table table, SqlStringGenerationContext context) {
            StringBuilder constraints = new StringBuilder();
            table.getUniqueKeys().values().forEach(key -> appendUniqueConstraint(constraints, key));
            return constraints.toString();
        }
    };

    @Override
    public UniqueDelegate getUniqueDelegate() {
        return unique;
    }
}
