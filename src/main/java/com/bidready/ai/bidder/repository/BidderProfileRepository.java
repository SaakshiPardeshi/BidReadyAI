package com.bidready.ai.bidder.repository;

import com.bidready.ai.bidder.domain.BidderProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface BidderProfileRepository extends JpaRepository<BidderProfile, UUID> {
    Optional<BidderProfile> findByBidderId(UUID bidderId);
    boolean existsByPanNormalizedAndBidderIdNot(String panNormalized, UUID bidderId);
}
