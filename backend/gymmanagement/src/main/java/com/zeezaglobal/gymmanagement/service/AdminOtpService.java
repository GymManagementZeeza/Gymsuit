package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.dto.AdminOtpResponse;
import com.zeezaglobal.gymmanagement.entity.Gym;
import com.zeezaglobal.gymmanagement.entity.Manager;
import com.zeezaglobal.gymmanagement.entity.Member;
import com.zeezaglobal.gymmanagement.entity.OtpCode;
import com.zeezaglobal.gymmanagement.entity.Role;
import com.zeezaglobal.gymmanagement.entity.Trainer;
import com.zeezaglobal.gymmanagement.entity.User;
import com.zeezaglobal.gymmanagement.repository.OtpCodeRepository;
import com.zeezaglobal.gymmanagement.repository.UserRepository;
import com.zeezaglobal.gymmanagement.security.SecurityService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Lets the super admin read recent login codes so they can phone a user whose OTP
 * email never arrived. Only the newest code per email is returned (older ones can
 * no longer be used: verify always checks the newest unconsumed code).
 *
 * <p>The super admin's own codes are never returned: they confirm permanent deletes
 * (purge, gym delete), and showing them here would let anyone holding a stolen super
 * admin session approve those deletes too.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AdminOtpService {

    /** Codes that expired up to this long ago are still listed, marked EXPIRED. */
    static final long RECENT_MINUTES = 30;

    private final OtpCodeRepository otpCodeRepository;
    private final UserRepository userRepository;
    private final SecurityService securityService;

    @Transactional(readOnly = true)
    public List<AdminOtpResponse> recentCodes(String viewerEmail) {
        Instant now = Instant.now();
        List<OtpCode> recent = otpCodeRepository.findAllByExpiresAtAfterOrderByIdDesc(
                now.minus(RECENT_MINUTES, ChronoUnit.MINUTES));

        // Newest first, so the first code seen for an email is the one that counts.
        Map<String, OtpCode> latestByEmail = new LinkedHashMap<>();
        for (OtpCode otp : recent) {
            latestByEmail.putIfAbsent(otp.getEmail().toLowerCase(Locale.ROOT), otp);
        }

        Map<String, User> usersByEmail = latestByEmail.isEmpty()
                ? Map.of()
                : userRepository.findAllByEmailIn(latestByEmail.values().stream().map(OtpCode::getEmail).toList())
                        .stream()
                        .collect(Collectors.toMap(u -> u.getEmail().toLowerCase(Locale.ROOT), Function.identity(),
                                (a, b) -> a));

        List<AdminOtpResponse> result = new ArrayList<>();
        latestByEmail.forEach((key, otp) -> {
            User user = usersByEmail.get(key);
            if (securityService.isSuperAdminEmail(otp.getEmail())
                    || (user != null && user.getRole() == Role.SUPER_ADMIN)) {
                return;
            }
            result.add(toResponse(otp, user, now));
        });

        log.info("Super admin {} viewed {} recent login code(s)", viewerEmail, result.size());
        return result;
    }

    private AdminOtpResponse toResponse(OtpCode otp, User user, Instant now) {
        String status = otp.isConsumed() ? "USED" : otp.getExpiresAt().isBefore(now) ? "EXPIRED" : "ACTIVE";
        if (user == null) {
            return new AdminOtpResponse(otp.getEmail(), otp.getCode(), status, otp.getExpiresAt(),
                    null, null, null, null, null);
        }

        String name = user.getFullName();
        String phone = null;
        Gym gym = user.getGym();
        Member member = user.getMember();
        Trainer trainer = user.getTrainer();
        Manager manager = user.getManager();
        if (member != null) {
            name = fullName(member.getFirstName(), member.getLastName());
            phone = member.getPhone();
            if (gym == null) gym = member.getGym();
        } else if (trainer != null) {
            name = fullName(trainer.getFirstName(), trainer.getLastName());
            phone = trainer.getPhone();
            if (gym == null) gym = trainer.getGym();
        } else if (manager != null) {
            name = fullName(manager.getFirstName(), manager.getLastName());
            phone = manager.getPhone();
        }

        return new AdminOtpResponse(otp.getEmail(), otp.getCode(), status, otp.getExpiresAt(),
                user.getId(), user.getRole().name(), name, phone, gym != null ? gym.getName() : null);
    }

    private static String fullName(String first, String last) {
        String joined = ((first == null ? "" : first) + " " + (last == null ? "" : last)).trim();
        return joined.isEmpty() ? null : joined;
    }
}
