package com.zeezaglobal.gymmanagement.controller;

import com.zeezaglobal.gymmanagement.dto.MemberSubscriptionResponse;
import com.zeezaglobal.gymmanagement.dto.SubscribeRequest;
import com.zeezaglobal.gymmanagement.dto.SetExpiryRequest;
import com.zeezaglobal.gymmanagement.dto.SubscribeWithExpiryRequest;
import com.zeezaglobal.gymmanagement.service.MemberSubscriptionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/gyms/{gymId}/members/{memberId}/subscriptions")
@RequiredArgsConstructor
public class MemberSubscriptionController {

    private final MemberSubscriptionService subscriptionService;

    @GetMapping
    @PreAuthorize("@security.canManageMemberBilling(#gymId, #memberId)")
    public List<MemberSubscriptionResponse> history(@PathVariable Long gymId, @PathVariable Long memberId) {
        return subscriptionService.history(gymId, memberId);
    }

    @GetMapping("/current")
    @PreAuthorize("@security.canManageMemberBilling(#gymId, #memberId)")
    public MemberSubscriptionResponse current(@PathVariable Long gymId, @PathVariable Long memberId) {
        return subscriptionService.current(gymId, memberId);
    }

    @PostMapping
    @PreAuthorize("@security.canManageMemberBilling(#gymId, #memberId)")
    public ResponseEntity<MemberSubscriptionResponse> subscribe(
            @PathVariable Long gymId, @PathVariable Long memberId, @Valid @RequestBody SubscribeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(subscriptionService.subscribe(gymId, memberId, request));
    }

    /**
     * Adds an existing member straight onto an active plan that ends on the date the gym sets —
     * for members who joined before the gym moved to GymSuit and already paid elsewhere.
     */
    @PostMapping("/existing")
    @PreAuthorize("@security.canManageMemberBilling(#gymId, #memberId)")
    public ResponseEntity<MemberSubscriptionResponse> subscribeExisting(
            @PathVariable Long gymId, @PathVariable Long memberId,
            @Valid @RequestBody SubscribeWithExpiryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                subscriptionService.subscribeWithExpiry(gymId, memberId, request.planId(), request.expiryDate()));
    }

    @PutMapping("/current/cancel")
    @PreAuthorize("@security.canManageMemberBilling(#gymId, #memberId)")
    public MemberSubscriptionResponse cancel(@PathVariable Long gymId, @PathVariable Long memberId) {
        return subscriptionService.cancel(gymId, memberId);
    }

    /**
     * Sets the membership's expiry date by hand, overriding the date the plan's billing cycle
     * worked out. A plan still awaiting payment is activated until that date.
     */
    @PutMapping("/current/expiry")
    @PreAuthorize("@security.canManageMemberBilling(#gymId, #memberId)")
    public MemberSubscriptionResponse setExpiry(
            @PathVariable Long gymId, @PathVariable Long memberId, @Valid @RequestBody SetExpiryRequest request) {
        return subscriptionService.setExpiry(gymId, memberId, request.expiryDate());
    }

    @PutMapping("/current/change-plan")
    @PreAuthorize("@security.canManageMemberBilling(#gymId, #memberId)")
    public MemberSubscriptionResponse changePlan(
            @PathVariable Long gymId, @PathVariable Long memberId, @Valid @RequestBody SubscribeRequest request) {
        return subscriptionService.changePlan(gymId, memberId, request);
    }
}
