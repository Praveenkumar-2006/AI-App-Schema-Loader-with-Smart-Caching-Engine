package com.schema.loader.persistence.repository;

import com.schema.loader.persistence.entity.PageSchemaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface PageSchemaRepository extends JpaRepository<PageSchemaEntity, UUID> {

    @Query("""
            SELECT s.id AS id,
                   s.pageName AS pageName,
                   s.pageOrder AS pageOrder,
                   s.version AS version,
                   s.updatedAt AS updatedAt
            FROM PageSchemaEntity s
            WHERE s.application.id = :applicationId
            ORDER BY s.pageOrder ASC
            """)
    List<PageSchemaSummaryProjection> findSummariesByApplicationId(@Param("applicationId") UUID applicationId);

    @Query("SELECT s.id FROM PageSchemaEntity s WHERE s.application.id = :applicationId ORDER BY s.pageOrder ASC")
    List<UUID> findIdsByApplicationId(@Param("applicationId") UUID applicationId);

    long countByApplicationId(UUID applicationId);

    boolean existsByApplicationIdAndPageNameAndIdNot(UUID applicationId, String pageName, UUID id);
}
