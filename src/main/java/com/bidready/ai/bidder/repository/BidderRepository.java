package com.bidready.ai.bidder.repository;

import com.bidready.ai.bidder.domain.Bidder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface BidderRepository extends JpaRepository<Bidder, UUID> {

    @EntityGraph(attributePaths = {"organization"})
    Optional<Bidder> findByOrganizationId(UUID organizationId);

    @EntityGraph(attributePaths = {"organization"})
    Optional<Bidder> findWithOrgById(UUID id);

    @EntityGraph(attributePaths = {"organization"})
    @Query("""
            SELECT b FROM Bidder b
            WHERE (:search IS NULL OR :search = ''
                   OR LOWER(b.legalName) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(COALESCE(b.tradeName, '')) LIKE LOWER(CONCAT('%', :search, '%')))
            """)
    Page<Bidder> searchBidders(@Param("search") String search, Pageable pageable);
}
