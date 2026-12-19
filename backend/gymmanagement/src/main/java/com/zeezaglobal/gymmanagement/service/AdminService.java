package com.zeezaglobal.gymmanagement.service;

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
import com.zeezaglobal.gymmanagement.entity.Challenge;
import com.zeezaglobal.gymmanagement.entity.Gym;
import com.zeezaglobal.gymmanagement.entity.GymPlan;
import com.zeezaglobal.gymmanagement.entity.Manager;
import com.zeezaglobal.gymmanagement.entity.Member;
import com.zeezaglobal.gymmanagement.entity.Role;
import com.zeezaglobal.gymmanagement.entity.Trainer;
import com.zeezaglobal.gymmanagement.entity.User;
import com.zeezaglobal.gymmanagement.exception.BadRequestException;
import com.zeezaglobal.gymmanagement.exception.ResourceNotFoundException;
import com.zeezaglobal.gymmanagement.repository.ChallengeDailyProgressRepository;
import com.zeezaglobal.gymmanagement.repository.ChallengeInviteRepository;
import com.zeezaglobal.gymmanagement.repository.ChallengeParticipantRepository;
import com.zeezaglobal.gymmanagement.repository.ChallengeRepository;
import com.zeezaglobal.gymmanagement.repository.DailyHealthRecordRepository;
import com.zeezaglobal.gymmanagement.repository.FoodIntakeRepository;
import com.zeezaglobal.gymmanagement.repository.GymActivityRepository;
import com.zeezaglobal.gymmanagement.repository.GymManagerAccessRepository;
import com.zeezaglobal.gymmanagement.repository.GymRepository;
import com.zeezaglobal.gymmanagement.repository.GymTransactionRepository;
import com.zeezaglobal.gymmanagement.repository.HealthCanonicalRecordRepository;
import com.zeezaglobal.gymmanagement.repository.HealthDeviceRepository;
import com.zeezaglobal.gymmanagement.repository.HealthRawRecordRepository;
import com.zeezaglobal.gymmanagement.repository.HealthRecordTombstoneRepository;
import com.zeezaglobal.gymmanagement.repository.HealthSourcePreferenceRepository;
import com.zeezaglobal.gymmanagement.repository.HealthUserSyncStateRepository;
import com.zeezaglobal.gymmanagement.repository.ManagerCompensationRepository;
import com.zeezaglobal.gymmanagement.repository.ManagerRepository;
import com.zeezaglobal.gymmanagement.repository.MemberRepository;
import com.zeezaglobal.gymmanagement.repository.MembershipPlanRepository;
import com.zeezaglobal.gymmanagement.repository.OtpCodeRepository;
import com.zeezaglobal.gymmanagement.repository.PaymentRepository;
import com.zeezaglobal.gymmanagement.repository.RefreshTokenRepository;
import com.zeezaglobal.gymmanagement.repository.SessionRequestRepository;
import com.zeezaglobal.gymmanagement.repository.StepBadgeRepository;
import com.zeezaglobal.gymmanagement.repository.TrainerCompensationRepository;
import com.zeezaglobal.gymmanagement.repository.TrainerInviteRepository;
import com.zeezaglobal.gymmanagement.repository.TrainerRepository;
import com.zeezaglobal.gymmanagement.repository.TrainerWorkoutSuggestionRepository;
import com.zeezaglobal.gymmanagement.repository.TrainingSessionRepository;
import com.zeezaglobal.gymmanagement.repository.UserPointTransactionRepository;
import com.zeezaglobal.gymmanagement.repository.UserRepository;
import com.zeezaglobal.gymmanagement.repository.WorkoutRecordRepository;
import com.zeezaglobal.gymmanagement.security.SecurityService;
import com.zeezaglobal.gymmanagement.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Platform administration for the super admin (athul.6560@gmail.com). Every method here is
 * reached only through {@code AdminController}, which is gated by
 * {@code @security.isSuperAdmin()} — no gym owner, manager or admin can call any of it.
 */
@Service
@RequiredArgsConstructor
public class AdminService {

    private static final Logger log = LoggerFactory.getLogger(AdminService.class);

    private final GymRepository gymRepository;
    private final UserRepository userRepository;
    private final MemberRepository memberRepository;
    private final TrainerRepository trainerRepository;
    private final ManagerRepository managerRepository;
    private final PaymentRepository paymentRepository;
    private final SessionRequestRepository sessionRequestRepository;
    private final TrainingSessionRepository trainingSessionRepository;
    private final TrainerCompensationRepository trainerCompensationRepository;
    private final TrainerInviteRepository trainerInviteRepository;
    private final ManagerCompensationRepository managerCompensationRepository;
    private final GymManagerAccessRepository gymManagerAccessRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final OtpCodeRepository otpCodeRepository;
    private final FoodIntakeRepository foodIntakeRepository;
    private final WorkoutRecordRepository workoutRecordRepository;
    private final DailyHealthRecordRepository dailyHealthRecordRepository;
    private final HealthCanonicalRecordRepository healthCanonicalRecordRepository;
    private final HealthRawRecordRepository healthRawRecordRepository;
    private final HealthDeviceRepository healthDeviceRepository;
    private final HealthRecordTombstoneRepository healthRecordTombstoneRepository;
    private final HealthSourcePreferenceRepository healthSourcePreferenceRepository;
    private final HealthUserSyncStateRepository healthUserSyncStateRepository;
    private final ChallengeDailyProgressRepository challengeDailyProgressRepository;
    private final ChallengeParticipantRepository challengeParticipantRepository;
    private final ChallengeRepository challengeRepository;
    private final ChallengeInviteRepository challengeInviteRepository;
    private final GymActivityRepository gymActivityRepository;
    private final GymTransactionRepository gymTransactionRepository;
    private final MembershipPlanRepository membershipPlanRepository;
    private final TrainerWorkoutSuggestionRepository trainerWorkoutSuggestionRepository;
    private final StepBadgeRepository stepBadgeRepository;
    private final UserPointTransactionRepository userPointTransactionRepository;
    private final GymService gymService;
    private final AttendanceDeviceService attendanceDeviceService;
    private final MemberService memberService;
    private final GymCache gymCache;
    private final TransactionTemplate transactionTemplate;
    private final OtpService otpService;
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
        User saved = userRepository.save(user);
        if (!enabled) {
            // Kill the session too: no refresh, and the JWT filter rejects
            // disabled users, so the current access token stops working now.
            refreshTokenRepository.deleteAllByUserId(userId);
        }
        return UserResponse.fromEntity(saved);
    }

    /**
     * Permanently deletes a user login, plus its auth artifacts (refresh tokens, OTP
     * codes — those are what used to block a delete with a 409). The person's member /
     * trainer / manager profile and all their data stay — use {@link #purge} for a full
     * wipe. The super admin cannot delete his own account.
     */
    public void deleteUser(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
        UserPrincipal current = securityService.currentUser();
        if (current != null && user.getId().equals(current.getUserId())) {
            throw new BadRequestException("You cannot delete your own account");
        }
        refreshTokenRepository.deleteAllByUserId(userId);
        otpCodeRepository.deleteAllByEmail(user.getEmail());
        deleteCreatedChallenges(userId);
        userRepository.deleteById(userId);
    }

    /**
     * Deletes a gym and everything inside it: members (and their logins and data),
     * trainers, sessions, requests, payments, plans, transactions, invites and activity,
     * plus any logins still tied to the gym. The super admin's own login is never
     * deleted — it is unlinked from the gym instead. The gym's manager records stay
     * (the purge removes person records); the gym itself is gone either way.
     */
    public GymDeleteResult deleteGym(Long gymId, String otp, String adminEmail) {
        requireDeleteOtp(adminEmail, otp);
        Gym gym = gymService.getGymOrThrow(gymId);
        String gymName = gym.getName();
        try {
            // One transaction for the whole wipe: a half-deleted gym is worse than a failed one.
            return transactionTemplate.execute(status -> {
                List<String> deleted = new ArrayList<>();
                List<String> failed = new ArrayList<>();
                deleteGymInTx(gymId, gym, deleted, failed);
                if (!failed.isEmpty()) {
                    throw new IllegalStateException(String.join("; ", failed));
                }
                log.info("Gym delete {}: deleted={}", gymName, deleted);
                return new GymDeleteResult(gymId, gymName, deleted, failed);
            });
        } catch (Exception e) {
            return new GymDeleteResult(gymId, gymName, List.of(),
                    List.of("gym delete failed: " + rootMessage(e)));
        }
    }

    private void deleteGymInTx(Long gymId, Gym gym, List<String> deleted, List<String> failed) {
        String gymName = gym.getName();
        log.info("Super admin deleting gym {} ({}) with all its data", gymId, gymName);

        for (Member member : memberRepository.findAllByGymId(gymId)) {
            deleteGymMember(gym, member, deleted, failed);
        }
        for (Trainer trainer : trainerRepository.findAllByGymId(gymId)) {
            purgeTrainer(trainer, deleted, failed);
        }

        try {
            trainingSessionRepository.deleteAll(trainingSessionRepository.findAllByGymId(gymId));
            sessionRequestRepository.deleteAll(sessionRequestRepository.findAllByGymId(gymId));
            paymentRepository.deleteAll(paymentRepository.findAllByGymIdOrderByPeriodStartDesc(gymId));
            gymTransactionRepository.deleteAll(
                    gymTransactionRepository.findAllByGymIdOrderByOccurredOnDescCreatedAtDesc(gymId));
            membershipPlanRepository.deleteAll(membershipPlanRepository.findAllByGymId(gymId));
            trainerInviteRepository.deleteAll(trainerInviteRepository.findAllByGymId(gymId));
            gymActivityRepository.deleteAllByGymId(gymId);
            attendanceDeviceService.removeAll(gymId);
            trainerWorkoutSuggestionRepository.deleteAllByGymId(gymId);
            gymManagerAccessRepository.deleteAll(gymManagerAccessRepository.findAllByGymId(gymId));
            Set<Manager> managers = new HashSet<>();
            if (gym.getOwner() != null) {
                managers.add(gym.getOwner());
            }
            managers.addAll(gym.getManagers());
            for (Manager manager : managers) {
                managerCompensationRepository.findByGymIdAndManagerId(gymId, manager.getId())
                        .ifPresent(managerCompensationRepository::delete);
            }
            deleted.add("gym contents: sessions, requests, payments, transactions, plans, invites, activity");
        } catch (Exception e) {
            failed.add("gym contents: " + rootMessage(e));
        }

        for (User user : userRepository.findAllByGymId(gymId)) {
            if (securityService.isSuperAdminEmail(user.getEmail())) {
                user.setGym(null);
                user.setMember(null);
                user.setTrainer(null);
                user.setManager(null);
                userRepository.save(user);
                deleted.add("kept super admin login (unlinked from gym)");
                continue;
            }
            // An owner who runs other gyms keeps their login: re-home them to their next gym.
            Gym otherOwnedGym = user.getRole() == Role.OWNER && user.getManager() != null
                    ? gymRepository.findAllByOwnerIdOrderByIdAsc(user.getManager().getId()).stream()
                            .filter(g -> !g.getId().equals(gymId))
                            .findFirst().orElse(null)
                    : null;
            if (otherOwnedGym != null) {
                user.setGym(otherOwnedGym);
                userRepository.save(user);
                deleted.add("kept owner login " + user.getEmail() + " (moved to " + otherOwnedGym.getName() + ")");
                continue;
            }
            try {
                deleteUserKeyedRows(user.getId());
                userRepository.deleteById(user.getId());
                deleted.add("user " + user.getEmail());
            } catch (Exception e) {
                failed.add("user " + user.getEmail() + ": " + rootMessage(e));
            }
        }

        try {
            gymRepository.deleteById(gymId);
            gymCache.evict(gymId);
            deleted.add("gym " + gymName);
        } catch (Exception e) {
            failed.add("gym " + gymName + ": " + rootMessage(e));
        }
    }

    private void deleteGymMember(Gym gym, Member member, List<String> deleted, List<String> failed) {
        try {
            userRepository.findByMemberId(member.getId()).ifPresent(user -> {
                deleteUserKeyedRows(user.getId());
                if (securityService.isSuperAdminEmail(user.getEmail())) {
                    // Keep the super admin's login: unlink it first so the member delete leaves it alone.
                    user.setMember(null);
                    user.setGym(null);
                    userRepository.save(user);
                    deleted.add("kept super admin login (unlinked from member)");
                }
            });
            memberService.delete(gym.getId(), member.getId());
            deleted.add("member " + member.getId());
        } catch (Exception e) {
            failed.add("member " + member.getId() + ": " + rootMessage(e));
        }
    }

    /**
     * Deletes everything belonging to the given accounts: their member/trainer/manager
     * records plus all linked data (payments, subscriptions, food, workouts, health
     * records, challenges, badges, points, refresh tokens, OTP codes). Built to clean
     * up after a login was already deleted — each target is matched by email, and the
     * deleted login's user id (when known) clears the user-keyed rows.
     *
     * <p>Each target is attempted independently and its result reported; a failure on
     * one (e.g. a linked row refusing the delete) never stops the rest. There is no
     * wrapping transaction — each repository call commits on its own — so a target can
     * end up partially purged, and its result says exactly what happened. The super
     * admin's own account can be purged too — it deletes the login itself along
     * with all its data.
     */
    /** Verifies a fresh OTP for the super admin's own email — one code, one permanent delete. */
    private void requireDeleteOtp(String adminEmail, String otp) {
        otpService.verify(adminEmail, otp.trim());
    }

    /**
     * Purges everything belonging to ONE account — member/trainer/manager records
     * plus all linked data. One account per call, no bulk delete. Needs a fresh OTP
     * from the super admin (5 minutes, single-use). The super admin's own account
     * can be purged too — it deletes the login itself along with all its data.
     */
    public PurgeResult purge(AdminPurgeRequest request, String adminEmail) {
        requireDeleteOtp(adminEmail, request.otp());
        log.info("Super admin purge requested for {}", request.email());
        List<String> deleted = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        try {
            // The purge runs in its own transaction: entity deletes (remove) need a
            // real transaction, and a failure rolls back the whole purge.
            transactionTemplate.executeWithoutResult(status -> purgeOne(request, deleted, failed));
        } catch (Exception e) {
            // The purge's transaction rolled back, so nothing it reported as deleted persisted.
            deleted.clear();
            failed.add("purge failed: " + rootMessage(e));
        }
        log.info("Purge {}: deleted={} failed={}", request.email(), deleted, failed);
        return new PurgeResult(request.email(), deleted, failed);
    }

    private void purgeOne(AdminPurgeRequest request, List<String> deleted, List<String> failed) {
        String email = request.email();
        // The super admin account can be purged too (owner's call, Dec 2026):
        // purging it deletes the login itself along with all its data.
        final Long userId = request.userId() != null
                ? request.userId()
                : userRepository.findByEmail(email).map(User::getId).orElse(null);
        if (userId != null) {
            deleteUserKeyedRows(userId);
            deleted.add("login data (userId " + userId
                    + "): refresh tokens, food, workouts, health records, challenges, badges, points");
        }
        otpCodeRepository.deleteAllByEmail(email);

        for (Gym gym : gymRepository.findAll()) {
            memberRepository.findByGymIdAndEmail(gym.getId(), email).ifPresent(member -> {
                try {
                    memberService.delete(gym.getId(), member.getId());
                    deleted.add("member " + member.getId() + " (" + gym.getName() + ")");
                } catch (Exception e) {
                    failed.add("member " + member.getId() + ": " + rootMessage(e));
                }
            });
        }

        trainerRepository.findByEmail(email).ifPresent(trainer -> purgeTrainer(trainer, deleted, failed));
        managerRepository.findByEmail(email).ifPresent(manager -> purgeManager(manager, deleted, failed));

        if (userId != null) {
            userRepository.findById(userId).ifPresent(user -> {
                try {
                    userRepository.deleteById(user.getId());
                    deleted.add("user " + userId);
                } catch (Exception e) {
                    failed.add("user " + userId + ": " + rootMessage(e));
                }
            });
        }
    }

    /** Challenges a user created, with their invites, participants and daily progress. */
    private void deleteCreatedChallenges(Long userId) {
        for (Challenge challenge : challengeRepository.findAllByCreatedBy_Id(userId)) {
            Long challengeId = challenge.getId();
            challengeInviteRepository.deleteAllByChallengeId(challengeId);
            challengeParticipantRepository.deleteAllByChallengeId(challengeId);
            challengeDailyProgressRepository.deleteAllByChallengeId(challengeId);
            challengeRepository.deleteById(challengeId);
        }
    }

    /** Every row keyed by a user id: auth tokens, food, workouts, health, challenges, badges, points. */
    private void deleteUserKeyedRows(Long userId) {
        refreshTokenRepository.deleteAllByUserId(userId);
        foodIntakeRepository.deleteAllByUserId(userId);
        workoutRecordRepository.deleteAllByUserId(userId);
        dailyHealthRecordRepository.deleteAllByUserId(userId);
        healthCanonicalRecordRepository.deleteAllByUserId(userId);
        healthRawRecordRepository.deleteAllByUserId(userId);
        healthDeviceRepository.deleteAllByUserId(userId);
        healthRecordTombstoneRepository.deleteAllByUserId(userId);
        healthSourcePreferenceRepository.deleteAllByUserId(userId);
        healthUserSyncStateRepository.deleteAllByUserId(userId);
        challengeDailyProgressRepository.deleteAllByUserId(userId);
        challengeParticipantRepository.deleteAllByUserId(userId);
        stepBadgeRepository.deleteAllByUserId(userId);
        userPointTransactionRepository.deleteAllByUserId(userId);
        deleteCreatedChallenges(userId);
    }

    private void purgeTrainer(Trainer trainer, List<String> deleted, List<String> failed) {
        Long trainerId = trainer.getId();
        Long gymId = trainer.getGym().getId();
        try {
            List<Member> assigned = memberRepository.findAllByTrainerId(trainerId);
            assigned.forEach(member -> member.setTrainer(null));
            memberRepository.saveAll(assigned);
            trainerCompensationRepository.findByTrainerId(trainerId)
                    .ifPresent(comp -> trainerCompensationRepository.deleteById(comp.getId()));
            trainingSessionRepository.deleteAll(trainingSessionRepository.findAllByTrainerId(trainerId));
            sessionRequestRepository.deleteAll(
                    sessionRequestRepository.findAllByGymIdAndTrainerId(gymId, trainerId));
            paymentRepository.deleteAll(
                    paymentRepository.findAllByGymIdAndTrainerIdOrderByPeriodStartDesc(gymId, trainerId));
            trainerInviteRepository.deleteAll(
                    trainerInviteRepository.findAllByGymIdAndTrainerIdOrderByCreatedAtDesc(gymId, trainerId));
            trainerRepository.deleteById(trainerId);
            deleted.add("trainer " + trainerId + " (" + trainer.getGym().getName() + ")");
        } catch (Exception e) {
            failed.add("trainer " + trainerId + ": " + rootMessage(e));
        }
    }

    private void purgeManager(Manager manager, List<String> deleted, List<String> failed) {
        Long managerId = manager.getId();
        try {
            for (Gym gym : gymRepository.findAll()) {
                boolean changed = false;
                if (gym.getOwner() != null && gym.getOwner().getId().equals(managerId)) {
                    gym.setOwner(null);
                    changed = true;
                }
                if (gym.getManagers().removeIf(m -> m.getId().equals(managerId))) {
                    changed = true;
                }
                if (changed) {
                    gymRepository.save(gym);
                    gymCache.evict(gym.getId());
                }
                gymManagerAccessRepository.deleteAllByGymIdAndManagerId(gym.getId(), managerId);
                managerCompensationRepository.findByGymIdAndManagerId(gym.getId(), managerId)
                        .ifPresent(comp -> managerCompensationRepository.deleteById(comp.getId()));
                paymentRepository.deleteAll(
                        paymentRepository.findAllByGymIdAndManagerIdOrderByPeriodStartDesc(gym.getId(), managerId));
            }
            managerRepository.deleteById(managerId);
            deleted.add("manager " + managerId);
        } catch (Exception e) {
            failed.add("manager " + managerId + ": " + rootMessage(e));
        }
    }

    private String rootMessage(Exception e) {
        Throwable t = e;
        while (t.getCause() != null) {
            t = t.getCause();
        }
        String message = t.getMessage() != null ? t.getMessage() : e.getClass().getSimpleName();
        return message.length() > 200 ? message.substring(0, 200) + "..." : message;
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
