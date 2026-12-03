package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.dto.AdminGymResponse;
import com.zeezaglobal.gymmanagement.dto.AdminStatsResponse;
import com.zeezaglobal.gymmanagement.dto.CashPaymentRequest;
import com.zeezaglobal.gymmanagement.dto.MemberPaymentResponse;
import com.zeezaglobal.gymmanagement.dto.PaymentRequest;
import com.zeezaglobal.gymmanagement.dto.PaymentResponse;
import com.zeezaglobal.gymmanagement.dto.PaymentStatusUpdateRequest;
import com.zeezaglobal.gymmanagement.dto.UserResponse;
import com.zeezaglobal.gymmanagement.entity.Gym;
import com.zeezaglobal.gymmanagement.entity.GymPlan;
import com.zeezaglobal.gymmanagement.entity.Role;
import com.zeezaglobal.gymmanagement.entity.User;
import com.zeezaglobal.gymmanagement.exception.BadRequestException;
import com.zeezaglobal.gymmanagement.exception.ResourceNotFoundException;
import com.zeezaglobal.gymmanagement.repository.GymRepository;
import com.zeezaglobal.gymmanagement.repository.MemberRepository;
import com.zeezaglobal.gymmanagement.repository.TrainerRepository;
import com.zeezaglobal.gymmanagement.repository.UserRepository;
import com.zeezaglobal.gymmanagement.security.SecurityService;
import com.zeezaglobal.gymmanagement.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Platform administration for the super admin (athul.6560@gmail.com). Every method here is
 * reached only through {@code AdminController}, which is gated by
 * {@code @security.isSuperAdmin()} — no gym owner, manager or admin can call any of it.
 */
@Service
@RequiredArgsConstructor
public class AdminService {

    private final GymRepository gymRepository;
    private final UserRepository userRepository;
    private final MemberRepository memberRepository;
    private final TrainerRepository trainerRepository;
    private final GymService gymService;
    private final PaymentService paymentService;
    private final MemberPaymentService memberPaymentService;
    private final SecurityService securityService;

    /** Platform totals: gyms (premium vs free), gym owners, members, trainers, users by role. */
    public AdminStatsResponse stats() {
        long totalGyms = gymRepository.count();
        long premiumGyms = gymRepository.countByPlan(GymPlan.PREMIUM);
        Map<String, Long> usersByRole = Arrays.stream(Role.values())
                .collect(Collectors.toMap(
                        Role::name,
                        userRepository::countByRole,
                        (a, b) -> a,
                        LinkedHashMap::new));
        return new AdminStatsResponse(
                totalGyms,
                premiumGyms,
                totalGyms - premiumGyms,
                userRepository.countByRole(Role.OWNER),
                memberRepository.count(),
                trainerRepository.count(),
                userRepository.count(),
                usersByRole);
    }

    /** Every gym with its plan, owner and headcounts. */
    public List<AdminGymResponse> listGyms() {
        return gymRepository.findAll().stream()
                .map(this::toAdminGym)
                .toList();
    }

    public AdminGymResponse getGym(Long gymId) {
        return toAdminGym(gymService.getGymOrThrow(gymId));
    }

    private AdminGymResponse toAdminGym(Gym gym) {
        return AdminGymResponse.fromEntity(
                gym,
                memberRepository.countByGymId(gym.getId()),
                trainerRepository.countByGymId(gym.getId()));
    }

    /** All users, or only one role (e.g. OWNER to list every gym owner). */
    public List<UserResponse> listUsers(Role role) {
        List<User> users = role == null ? userRepository.findAll() : userRepository.findAllByRole(role);
        return users.stream()
                .map(UserResponse::fromEntity)
                .toList();
    }

    /**
     * Revokes (enabled=false) or restores (enabled=true) a user's access. A disabled user
     * cannot log in again — web login, OTP login and token refresh all check {@code enabled} —
     * so this is the revoke switch. The super admin cannot revoke his own access.
     */
    public UserResponse setUserEnabled(Long userId, boolean enabled) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
        UserPrincipal current = securityService.currentUser();
        if (!enabled && current != null && user.getId().equals(current.getUserId())) {
            throw new BadRequestException("You cannot revoke your own access");
        }
        user.setEnabled(enabled);
        return UserResponse.fromEntity(userRepository.save(user));
    }

    /**
     * Permanently deletes a user login. The gym, its members and all its data stay —
     * only the login is removed. The super admin cannot delete his own account.
     */
    public void deleteUser(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
        UserPrincipal current = securityService.currentUser();
        if (current != null && user.getId().equals(current.getUserId())) {
            throw new BadRequestException("You cannot delete your own account");
        }
        userRepository.delete(user);
    }

    /** Records a trainer/manager payment for any gym, on the super admin's authority. */
    public PaymentResponse createPayment(Long gymId, PaymentRequest request) {
        return paymentService.create(gymId, request);
    }

    /** Changes a trainer/manager payment's status (e.g. mark PAID) for any gym. */
    public PaymentResponse updatePaymentStatus(Long gymId, Long paymentId, PaymentStatusUpdateRequest request) {
        return paymentService.updateStatus(gymId, paymentId, request);
    }

    /** Records a member's cash payment for any gym, on the super admin's authority. */
    public MemberPaymentResponse recordCashPayment(Long gymId, Long memberId, CashPaymentRequest request) {
        return memberPaymentService.recordCashPayment(gymId, memberId, request);
    }
}
