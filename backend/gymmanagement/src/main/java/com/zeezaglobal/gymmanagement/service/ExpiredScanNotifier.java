package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.entity.Gym;
import com.zeezaglobal.gymmanagement.entity.Member;
import com.zeezaglobal.gymmanagement.entity.Role;
import com.zeezaglobal.gymmanagement.entity.User;
import com.zeezaglobal.gymmanagement.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Pushes a phone notification to a gym's owner and managers when someone without a paid-up plan scans in. */
@Component
@RequiredArgsConstructor
public class ExpiredScanNotifier {

    private final UserRepository userRepository;
    private final PushNotificationService pushNotificationService;

    /** @param planEndedOn when the plan ran out, or null if the member has no active plan at all */
    public void notifyStaff(Gym gym, Member member, LocalDate planEndedOn) {
        List<User> staff = new ArrayList<>(userRepository.findAllByGymId(gym.getId()));
        // An owner of several gyms is linked to only one of them at a time.
        if (gym.getOwner() != null) {
            staff.addAll(userRepository.findAllByManagerId(gym.getOwner().getId()));
        }
        List<Long> userIds = staff.stream()
                .filter(user -> user.getRole() == Role.OWNER || user.getRole() == Role.MANAGER)
                .map(User::getId)
                .distinct()
                .toList();

        String name = (member.getFirstName() + " " + member.getLastName()).trim();
        String body = planEndedOn == null
                ? name + " just scanned in without an active plan."
                : name + " just scanned in. Their plan ended on "
                        + planEndedOn.format(DateTimeFormatter.ofPattern("d MMM yyyy")) + ".";
        Map<String, String> data = Map.of("type", "EXPIRED_MEMBER_SCAN", "memberId", String.valueOf(member.getId()));

        // Sent after the scan is saved, and off the request thread so the device is never kept waiting.
        Runnable send = () -> CompletableFuture.runAsync(() -> userIds.forEach(userId ->
                pushNotificationService.sendToUser(userId, "Membership due at " + gym.getName(), body, data)));
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }
}
