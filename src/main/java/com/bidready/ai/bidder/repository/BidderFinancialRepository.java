package com.bidready.ai.bidder.repository;

import com.bidready.ai.bidder.domain.BidderFinancial;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface BidderFinancialRepository extends JpaRepository<BidderFinancial, UUID> {
    List<BidderFinancial> findByBidderProfileIdOrderByFinancialYearDesc(UUID bidderProfileId);
    boolean existsByBidderProfileIdAndFinancialYear(UUID bidderProfileId, String financialYear);
}
