package com.bidready.ai.bidder.repository;

import com.bidready.ai.bidder.domain.BidderRegistration;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface BidderRegistrationRepository extends JpaRepository<BidderRegistration, UUID> {
    List<BidderRegistration> findByBidderProfileIdOrderByExpiryDateAsc(UUID bidderProfileId);
}
