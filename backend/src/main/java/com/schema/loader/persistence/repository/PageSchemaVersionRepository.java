package com.schema.loader.persistence.repository;

import com.schema.loader.persistence.entity.PageSchemaVersionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PageSchemaVersionRepository extends JpaRepository<PageSchemaVersionEntity, UUID> {

    @Query("""
            SELECT v.id AS id,
                   v.versionNumber AS versionNumber,
                   v.pageName AS pageName,
                   v.changeSummary AS changeSummary,
                   v.createdAt AS createdAt
            FROM PageSchemaVersionEntity v
            WHERE v.schema.id = :schemaId
            ORDER BY v.versionNumber DESC
            """)
    List<PageSchemaVersionSummaryProjection> findSummariesBySchemaId(@Param("schemaId") UUID schemaId);

    Optional<PageSchemaVersionEntity> findBySchemaIdAndVersionNumber(UUID schemaId, Integer versionNumber);
}
