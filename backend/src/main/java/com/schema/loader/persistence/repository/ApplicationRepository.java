package com.schema.loader.persistence.repository;

import com.schema.loader.persistence.entity.ApplicationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ApplicationRepository extends JpaRepository<ApplicationEntity, UUID> {

    boolean existsByNameIgnoreCase(String name);

    @Query("""
            SELECT a.id AS id,
                   a.name AS name,
                   a.description AS description,
                   a.category AS category,
                   COUNT(s.id) AS pageCount,
                   CASE
                       WHEN MAX(s.updatedAt) IS NULL OR a.updatedAt >= MAX(s.updatedAt)
                       THEN a.updatedAt
                       ELSE MAX(s.updatedAt)
                   END AS lastUpdated
            FROM ApplicationEntity a
            LEFT JOIN PageSchemaEntity s ON s.application = a
            GROUP BY a.id, a.name, a.description, a.category, a.updatedAt
            ORDER BY lastUpdated DESC
            """)
    List<ApplicationSummaryProjection> findAllSummaries();

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE ApplicationEntity a SET a.updatedAt = CURRENT_TIMESTAMP WHERE a.id = :id")
    int touchUpdatedAt(@Param("id") UUID id);
}
