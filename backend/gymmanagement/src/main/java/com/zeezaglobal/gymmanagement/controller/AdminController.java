package com.zeezaglobal.gymmanagement.controller;

import com.zeezaglobal.gymmanagement.dto.AdminGymResponse;
import com.zeezaglobal.gymmanagement.dto.AdminPurgeRequest;
import com.zeezaglobal.gymmanagement.dto.AdminStatsResponse;
import com.zeezaglobal.gymmanagement.dto.CashPaymentRequest;
import com.zeezaglobal.gymmanagement.dto.GymDeleteResult;
import com.zeezaglobal.gymmanagement.dto.MemberPaymentResponse;
import com.zeezaglobal.gymmanagement.dto.PaymentRequest;
import com.zeezaglobal.gymmanagement.dto.PaymentResponse;
import com.zeezaglobal.gymmanagement.dto.PaymentStatusUpdateRequest;
import com.zeezaglobal.gymmanagement.dto.PurgeResult;
import com.zeezaglobal.gymmanagement.dto.UserResponse;
import com.zeezaglobal.gymmanagement.entity.Role;
import com.zeezaglobal.gymmanagement.exception.BadRequestException;
import com.zeezaglobal.gymmanagement.service.AdminService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Super admin APIs — platform administration for the GymSuit owner only. Every endpoint
 * here requires the super admin token (athul.6560@gmail.com); any other token gets 403.
 * The Premium switch itself lives in {@code GymController#setPlan} under the same rule.
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@PreAuthorize("@security.isSuperAdmin()")
public class AdminController {

    private final AdminService adminService;

    /** Platform totals: gyms (premium vs free), gym owners, members, trainers, users by role. */
    @GetMapping("/stats")
    public AdminStatsResponse stats() {
        return adminService.stats();
    }

    /** Every gym with its plan, owner, member count and trainer count. */
    @GetMapping("/gyms")
    public List<AdminGymResponse> gyms() {
        return adminService.listGyms();
    }

    /** One gym with its plan, owner, member count and trainer count. */
    @GetMapping("/gyms/{gymId}")
    public AdminGymResponse gym(@PathVariable Long gymId) {
        return adminService.getGym(gymId);
    }

    /** All users, or only one role — e.g. {@code ?role=OWNER} lists every gym owner. */
    @GetMapping("/users")
    public List<UserResponse> users(@RequestParam(required = false) String role) {
        return adminService.listUsers(parseRole(role));
    }

    /** Revokes a user's access: they cannot log in again (web, OTP and token refresh all check it). */
    @PostMapping("/users/{userId}/disable")
    public UserResponse disableUser(@PathVariable Long userId) {
        return adminService.setUserEnabled(userId, false);
    }

    /** Restores a revoked user's access. */
    @PostMapping("/users/{userId}/enable")
    public UserResponse enableUser(@PathVariable Long userId) {
        return adminService.setUserEnabled(userId, true);
    }

    /** Permanently deletes a user's login. The gym and its data stay — only the login is removed. */
    @DeleteMapping("/users/{userId}")
    public ResponseEntity<Void> deleteUser(@PathVariable Long userId) {
        adminService.deleteUser(userId);
        return ResponseEntity.noContent().build();
    }

    /**
     * Purges everything belonging to the given accounts — member/trainer/manager records
     * plus all linked data. For cleaning up after a login was already deleted: each
     * target carries the email the records were created with, and the deleted login's
     * user id when known. The super admin's own account can never be purged.
     */
    @PostMapping("/purge")
    public List<PurgeResult> purge(@Valid @RequestBody AdminPurgeRequest request) {
        return adminService.purge(request.targets());
    }

    /**
     * Deletes a gym and everything inside it: members, trainers, sessions, payments,
     * plans, transactions, invites, activity, and the logins tied to it. The super
     * admin's own login is never deleted, only unlinked from the gym. The gym's
     * manager records stay (the purge removes person records).
     */
    @DeleteMapping("/gyms/{gymId}")
    public GymDeleteResult deleteGym(@PathVariable Long gymId) {
        return adminService.deleteGym(gymId);
    }

    /** Records a trainer/manager payment for any gym (same body as the gym's own payment endpoint). */
    @PostMapping("/gyms/{gymId}/payments")
    public ResponseEntity<PaymentResponse> createPayment(
            @PathVariable Long gymId, @Valid @RequestBody PaymentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.createPayment(gymId, request));
    }

    /** Changes a trainer/manager payment's status (e.g. mark PAID) for any gym. */
    @PutMapping("/gyms/{gymId}/payments/{paymentId}/status")
    public PaymentResponse updatePaymentStatus(
            @PathVariable Long gymId, @PathVariable Long paymentId,
            @Valid @RequestBody PaymentStatusUpdateRequest request) {
        return adminService.updatePaymentStatus(gymId, paymentId, request);
    }

    /** Records a member's cash payment for any gym (same body as the gym's own cash endpoint). */
    @PostMapping("/gyms/{gymId}/members/{memberId}/payments/cash")
    public ResponseEntity<MemberPaymentResponse> recordCashPayment(
            @PathVariable Long gymId, @PathVariable Long memberId,
            @Valid @RequestBody CashPaymentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(adminService.recordCashPayment(gymId, memberId, request));
    }

    private Role parseRole(String role) {
        if (role == null) {
            return null;
        }
        try {
            return Role.valueOf(role.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Unknown role: " + role);
        }
    }
}
