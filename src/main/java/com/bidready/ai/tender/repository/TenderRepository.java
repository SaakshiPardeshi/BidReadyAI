package com.bidready.ai.tender.repository;

import com.bidready.ai.tender.domain.ProcurementCategory;
import com.bidready.ai.tender.domain.Tender;
import com.bidready.ai.tender.domain.TenderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenderRepository extends JpaRepository<Tender, UUID> {

    boolean existsByTenderReferenceNoIgnoreCase(String tenderReferenceNo);

    @EntityGraph(attributePaths = {"procuringOrg"})
    Optional<Tender> findWithOrgById(UUID id);

    @EntityGraph(attributePaths = {"procuringOrg"})
    @Query("""
            SELECT t FROM Tender t
            WHERE (:search IS NULL OR :search = ''
                   OR LOWER(t.title) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(t.tenderReferenceNo) LIKE LOWER(CONCAT('%', :search, '%')))
              AND (:category IS NULL OR t.procurementCategory = :category)
              AND (:statuses IS NULL OR t.status IN :statuses)
            """)
    Page<Tender> searchTenders(
            @Param("search") String search,
            @Param("category") ProcurementCategory category,
            @Param("statuses") List<TenderStatus> statuses,
            Pageable pageable);
}
