package com.opspilot.repository;

import com.opspilot.model.Incident;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IncidentRepository extends JpaRepository<Incident, UUID> {
    @Query(value="SELECT id FROM incidents WHERE next_escalation_at <= now() AND status IN ('CONFIRMED','INVESTIGATING') ORDER BY next_escalation_at FOR UPDATE SKIP LOCKED LIMIT 50",nativeQuery=true)
    List<UUID> lockDueForEscalation();

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    Optional<Incident> findLockedByIdAndTenantId(UUID id,UUID tenantId);
    @EntityGraph(attributePaths={"service","confirmedBy"})
    Optional<Incident> findByIdAndTenantId(UUID id, UUID tenantId);

    @Query(value="""
        SELECT i.id FROM incidents i
        WHERE i.tenant_id=:tenantId
          AND (cast(:status as text) IS NULL OR i.status=cast(:status as text))
          AND (cast(:severity as text) IS NULL OR i.severity=cast(:severity as text))
          AND (:search='' OR position(:search in lower(i.title))>0 OR position(:search in lower(i.description))>0)
          AND (:privileged OR EXISTS (
              SELECT 1 FROM incident_tickets it JOIN tickets t ON t.tenant_id=it.tenant_id AND t.id=it.ticket_id
              WHERE it.tenant_id=i.tenant_id AND it.incident_id=i.id AND
                (t.assigned_user_id=:userId OR EXISTS (SELECT 1 FROM team_members tm WHERE tm.tenant_id=t.tenant_id AND tm.team_id=t.assigned_team_id AND tm.user_id=:userId))
          ))
        ORDER BY
          CASE WHEN :sort='created-asc' THEN i.created_at END ASC,
          CASE WHEN :sort='created-desc' THEN i.created_at END DESC,
          CASE WHEN :sort='severity-desc' THEN CASE i.severity WHEN 'CRITICAL' THEN 4 WHEN 'HIGH' THEN 3 WHEN 'MEDIUM' THEN 2 ELSE 1 END END DESC,
          i.created_at DESC, i.id
        """, countQuery="""
        SELECT count(*) FROM incidents i WHERE i.tenant_id=:tenantId
          AND (cast(:status as text) IS NULL OR i.status=cast(:status as text))
          AND (cast(:severity as text) IS NULL OR i.severity=cast(:severity as text))
          AND (:search='' OR position(:search in lower(i.title))>0 OR position(:search in lower(i.description))>0)
          AND (:privileged OR EXISTS (
              SELECT 1 FROM incident_tickets it JOIN tickets t ON t.tenant_id=it.tenant_id AND t.id=it.ticket_id
              WHERE it.tenant_id=i.tenant_id AND it.incident_id=i.id AND
                (t.assigned_user_id=:userId OR EXISTS (SELECT 1 FROM team_members tm WHERE tm.tenant_id=t.tenant_id AND tm.team_id=t.assigned_team_id AND tm.user_id=:userId))
          ))
        """, nativeQuery=true)
    Page<UUID> findPageIds(@Param("tenantId") UUID tenantId, @Param("userId") UUID userId,
            @Param("privileged") boolean privileged, @Param("status") String status,
            @Param("severity") String severity, @Param("search") String search,
            @Param("sort") String sort, Pageable pageable);

    @EntityGraph(attributePaths={"service","confirmedBy"})
    List<Incident> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    @Query(value="""
        SELECT DISTINCT i.* FROM incidents i JOIN incident_tickets it
          ON it.tenant_id=i.tenant_id AND it.incident_id=i.id
        WHERE i.tenant_id=:tenantId AND it.ticket_id IN (:ticketIds)
          AND i.status IN ('SUGGESTED','CONFIRMED','INVESTIGATING')
        ORDER BY i.created_at DESC
        """, nativeQuery=true)
    List<Incident> findActiveContainingAny(@Param("tenantId") UUID tenantId, @Param("ticketIds") Collection<UUID> ticketIds);

    @Query(value="SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended(cast(:tenantId as text), 0))) locked", nativeQuery=true)
    Integer lockTenant(@Param("tenantId") UUID tenantId);
}
