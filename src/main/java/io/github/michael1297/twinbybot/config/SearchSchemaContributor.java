package io.github.michael1297.twinbybot.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import org.hibernate.boot.ResourceStreamLocator;
import org.hibernate.boot.model.relational.SimpleAuxiliaryDatabaseObject;
import org.hibernate.boot.spi.AdditionalMappingContributions;
import org.hibernate.boot.spi.AdditionalMappingContributor;
import org.hibernate.boot.spi.InFlightMetadataCollector;
import org.hibernate.boot.spi.MetadataBuildingContext;
import org.springframework.core.io.ClassPathResource;

/** Run SQLite FTS5 DDL and backfill after Hibernate creates or updates the mapped tables. */
public class SearchSchemaContributor implements AdditionalMappingContributor {

    @Override
    public void contribute(AdditionalMappingContributions contributions, InFlightMetadataCollector metadata,
            ResourceStreamLocator resources, MetadataBuildingContext context) {
        try {
            String sql = new ClassPathResource("search-schema.sql").getContentAsString(StandardCharsets.UTF_8);
            // Trigger bodies contain semicolons. Never drop the search index during schema updates.
            contributions.contributeAuxiliaryDatabaseObject(new SimpleAuxiliaryDatabaseObject(
                    metadata.getDatabase().getDefaultNamespace(), sql.split("(?m)^@@$"),
                    new String[0], Set.of()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
