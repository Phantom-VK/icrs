package com.college.icrs.repository;

import com.college.icrs.model.Grievance;
import com.college.icrs.model.Status;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface GrievanceRepository extends JpaRepository<Grievance, Long> {

    @EntityGraph(attributePaths = {"category", "subcategory", "student", "assignedTo"})
    List<Grievance> findByStudentIdOrderByCreatedAtDesc(Long studentId);

    @EntityGraph(attributePaths = {"category", "subcategory", "student", "assignedTo"})
    Page<Grievance> findByStatus(Status status, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"category", "subcategory", "student", "assignedTo"})
    Page<Grievance> findAll(Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"category", "subcategory", "student", "assignedTo", "statusHistory", "statusHistory.actor"})
    java.util.Optional<Grievance> findById(Long id);

    /** Row lock for the triage write. No entity graph: Postgres rejects FOR UPDATE across outer joins. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from Grievance g where g.id = :id")
    java.util.Optional<Grievance> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            select g.id from Grievance g
            where g.id > :afterId and g.createdAt >= :createdAfter and g.status in :statuses and g.aiDecisionAt is null
                and (g.aiDecisionSource is null or g.aiDecisionSource <> :staffRouting)
            order by g.id
            """)
    List<Long> findUnprocessedIds(@Param("afterId") long afterId,
                                  @Param("createdAfter") LocalDateTime createdAfter, @Param("statuses") List<Status> statuses,
                                  @Param("staffRouting") String staffRouting, Pageable page);

    long countByStatus(Status status);

    long countByAiResolvedTrue();
}
