package com.bidready.ai.bidder.web;

import com.bidready.ai.bidder.service.BidderDigitalTwinService;
import com.bidready.ai.bidder.web.BidderDtos.AddFinancialYearRequest;
import com.bidready.ai.bidder.web.BidderDtos.AddRegistrationRequest;
import com.bidready.ai.bidder.web.BidderDtos.BidderDigitalTwinDto;
import com.bidready.ai.bidder.web.BidderDtos.BidderSummaryDto;
import com.bidready.ai.bidder.web.BidderDtos.CreateBidderRequest;
import com.bidready.ai.bidder.web.BidderDtos.FinancialYearDto;
import com.bidready.ai.bidder.web.BidderDtos.RegistrationDto;
import com.bidready.ai.bidder.web.BidderDtos.UpdateDigitalTwinRequest;
import com.bidready.ai.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/bidders")
public class BidderController {

    private final BidderDigitalTwinService bidderService;

    public BidderController(BidderDigitalTwinService bidderService) {
        this.bidderService = bidderService;
    }

    @GetMapping
    public ApiResponse<Page<BidderSummaryDto>> listBidders(
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20) Pageable pageable) {
        return ApiResponse.ok(bidderService.listBidders(search, pageable));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<BidderDigitalTwinDto> createBidder(@Valid @RequestBody CreateBidderRequest req) {
        return ApiResponse.created(bidderService.createBidder(req), "Bidder Digital Twin created");
    }

    @GetMapping("/my-profile")
    public ApiResponse<BidderDigitalTwinDto> myProfile() {
        return ApiResponse.ok(bidderService.getMyDigitalTwin());
    }

    @GetMapping("/{id}")
    public ApiResponse<BidderDigitalTwinDto> getBidder(@PathVariable UUID id) {
        return ApiResponse.ok(bidderService.getDigitalTwin(id));
    }

    @PutMapping("/{id}")
    public ApiResponse<BidderDigitalTwinDto> updateDigitalTwin(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateDigitalTwinRequest req) {
        return ApiResponse.ok(bidderService.updateDigitalTwin(id, req));
    }

    @PostMapping("/{id}/registrations")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<RegistrationDto> addRegistration(
            @PathVariable UUID id,
            @Valid @RequestBody AddRegistrationRequest req) {
        return ApiResponse.created(bidderService.addRegistration(id, req), "Registration added");
    }

    @PostMapping("/{id}/financials")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<FinancialYearDto> addFinancialYear(
            @PathVariable UUID id,
            @Valid @RequestBody AddFinancialYearRequest req) {
        return ApiResponse.created(bidderService.addFinancialYear(id, req), "Financial year added");
    }
}
