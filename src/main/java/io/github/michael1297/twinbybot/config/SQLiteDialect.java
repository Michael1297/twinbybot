package io.github.michael1297.twinbybot.config;

import org.hibernate.boot.Metadata;
import org.hibernate.boot.model.relational.SqlStringGenerationContext;
import org.hibernate.dialect.unique.CreateTableUniqueDelegate;
import org.hibernate.dialect.unique.UniqueDelegate;
import org.hibernate.engine.jdbc.dialect.spi.DialectResolutionInfo;
import org.hibernate.mapping.Table;
import org.hibernate.mapping.UniqueKey;

/** Hibernate's SQLite dialect only emits single-column UNIQUE constraints during schema updates. */
public class SQLiteDialect extends org.hibernate.community.dialect.SQLiteDialect {

    private final UniqueDelegate unique = new CreateTableUniqueDelegate(this) {
        @Override
        public String getTableCreationUniqueConstraintsFragment(Table table, SqlStringGenerationContext context) {
            if (!context.isMigration()) {
                return super.getTableCreationUniqueConstraintsFragment(table, context);
            }
            StringBuilder constraints = new StringBuilder();
            table.getUniqueKeys().values().forEach(key -> appendUniqueConstraint(constraints, key));
            return constraints.toString();
        }

        // SQLite cannot add or drop UNIQUE constraints with ALTER TABLE.
        @Override
        public String getAlterTableToAddUniqueKeyCommand(UniqueKey key, Metadata metadata,
                SqlStringGenerationContext context) {
            return "";
        }

        @Override
        public String getAlterTableToDropUniqueKeyCommand(UniqueKey key, Metadata metadata,
                SqlStringGenerationContext context) {
            return "";
        }
    };

    public SQLiteDialect() {
    }

    public SQLiteDialect(DialectResolutionInfo info) {
        super(info);
    }

    @Override
    public UniqueDelegate getUniqueDelegate() {
        return unique;
    }
}
