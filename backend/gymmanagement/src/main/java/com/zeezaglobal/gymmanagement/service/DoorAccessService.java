package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.entity.AttendanceDevice;
import com.zeezaglobal.gymmanagement.entity.DeviceCommand;
import com.zeezaglobal.gymmanagement.entity.DeviceCommand.Type;
import com.zeezaglobal.gymmanagement.entity.DeviceFingerprint;
import com.zeezaglobal.gymmanagement.entity.DeviceUser;
import com.zeezaglobal.gymmanagement.entity.DeviceUser.State;
import com.zeezaglobal.gymmanagement.entity.Member;
import com.zeezaglobal.gymmanagement.entity.SubscriptionStatus;
import com.zeezaglobal.gymmanagement.repository.AttendanceDeviceRepository;
import com.zeezaglobal.gymmanagement.repository.DeviceCommandRepository;
import com.zeezaglobal.gymmanagement.repository.DeviceFingerprintRepository;
import com.zeezaglobal.gymmanagement.repository.DeviceUserRepository;
import com.zeezaglobal.gymmanagement.repository.MemberRepository;
import com.zeezaglobal.gymmanagement.repository.MemberSubscriptionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Keeps members without a paid-up plan off the door. The terminal unlocks on its own, so blocking means
 * removing the user from it, and unblocking means putting them back from an encrypted copy.
 * <p>
 * The rule that must never break: a user is only removed after a fresh, readable copy has arrived, and that
 * copy is only discarded once the device confirms the user is back.
 */
@Service
@RequiredArgsConstructor
public class DoorAccessService {

    private static final int COMMANDS_PER_POLL = 10;

    private final AttendanceDeviceRepository deviceRepository;
    private final DeviceUserRepository userRepository;
    private final DeviceFingerprintRepository fingerprintRepository;
    private final DeviceCommandRepository commandRepository;
    private final MemberRepository memberRepository;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final BiometricCipher cipher;

    private final Map<Long, LocalDateTime> lastReconciled = new ConcurrentHashMap<>();

    /** The reply to a device asking for work: pending commands, or "OK". */
    @Transactional
    public String commandsFor(Long deviceId) {
        AttendanceDevice device = deviceRepository.findById(deviceId).orElseThrow();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime last = lastReconciled.get(deviceId);
        if (last == null || last.isBefore(now.minusSeconds(30))) {
            reconcile(device);
            lastReconciled.put(deviceId, now);
        }

        StringBuilder reply = new StringBuilder();
        int count = 0;
        for (DeviceCommand command : commandRepository.findAllByDeviceIdAndDoneAtIsNullOrderByIdAsc(deviceId)) {
            if (count == COMMANDS_PER_POLL) {
                break;
            }
            // Resend if the device never reported back.
            if (command.getSentAt() != null && command.getSentAt().isAfter(now.minusMinutes(2))) {
                continue;
            }
            String text = render(command);
            if (text == null) {
                command.setDoneAt(now);
                command.setReturnCode(-1);
            } else {
                command.setSentAt(now);
                reply.append("C:").append(command.getId()).append(':').append(text).append('\n');
                count++;
            }
            commandRepository.save(command);
        }
        return count == 0 ? "OK" : reply.toString();
    }

    private String render(DeviceCommand command) {
        String pin = "PIN=" + command.getMemberId();
        return switch (command.getType()) {
            case QUERY_USER -> "DATA QUERY USERINFO " + pin;
            case QUERY_FINGERS -> "DATA QUERY FINGERTMP " + pin;
            case DELETE_USER -> "DATA DELETE USERINFO " + pin;
            case RESTORE_USER -> userRepository
                    .findByDeviceIdAndMemberId(command.getDeviceId(), command.getMemberId())
                    .map(user -> "DATA UPDATE USERINFO " + cipher.decrypt(user.getUserData()))
                    .orElse(null);
            case RESTORE_FINGER -> fingerprintRepository
                    .findByDeviceIdAndMemberIdAndFingerId(
                            command.getDeviceId(), command.getMemberId(), command.getFingerId())
                    .map(finger -> "DATA UPDATE FINGERTMP " + cipher.decrypt(finger.getData()))
                    .orElse(null);
        };
    }

    /** The device reporting results, one per line: ID=12&Return=0&CMD=DATA */
    @Transactional
    public void commandResults(Long deviceId, String body) {
        body.lines().forEach(line -> {
            Map<String, String> fields = new HashMap<>();
            for (String pair : line.trim().split("&")) {
                String[] parts = pair.split("=", 2);
                if (parts.length == 2) {
                    fields.put(parts[0], parts[1].trim());
                }
            }
            try {
                long id = Long.parseLong(fields.getOrDefault("ID", ""));
                int result = Integer.parseInt(fields.getOrDefault("Return", ""));
                commandRepository.findById(id)
                        .filter(command -> command.getDeviceId().equals(deviceId))
                        .ifPresent(command -> {
                            command.setDoneAt(LocalDateTime.now());
                            command.setReturnCode(result);
                            commandRepository.save(command);
                        });
            } catch (NumberFormatException ignored) {
                // Not a result line.
            }
        });
    }

    /** Stores the "USER" and "FP" records a device sends in answer to a query. Anything unasked for is dropped. */
    @Transactional
    public void receiveUserData(Long deviceId, String body) {
        body.lines().forEach(line -> {
            boolean isUser = line.startsWith("USER ");
            if (!isUser && !line.startsWith("FP ")) {
                return;
            }
            String record = line.substring(line.indexOf(' ') + 1).strip();
            Map<String, String> fields = fields(record);
            String pin = fields.getOrDefault("PIN", "");
            if (!pin.matches("\\d{1,18}")) {
                return;
            }
            DeviceUser user = userRepository.findByDeviceIdAndMemberId(deviceId, Long.parseLong(pin)).orElse(null);
            if (user == null || user.getState() != State.BACKING_UP) {
                return;
            }
            if (isUser) {
                user.setUserData(cipher.encrypt(record));
                user.setBackedUpAt(LocalDateTime.now());
                userRepository.save(user);
            } else if (fields.getOrDefault("FID", "").matches("\\d") && !fields.getOrDefault("TMP", "").isEmpty()) {
                int fingerId = Integer.parseInt(fields.get("FID"));
                DeviceFingerprint finger = fingerprintRepository
                        .findByDeviceIdAndMemberIdAndFingerId(deviceId, user.getMemberId(), fingerId)
                        .orElseGet(DeviceFingerprint::new);
                finger.setDeviceId(deviceId);
                finger.setMemberId(user.getMemberId());
                finger.setFingerId(fingerId);
                finger.setData(cipher.encrypt(record));
                finger.setBackedUpAt(LocalDateTime.now());
                fingerprintRepository.save(finger);
            }
        });
    }

    private static Map<String, String> fields(String record) {
        Map<String, String> fields = new HashMap<>();
        for (String field : record.split("\t")) {
            String[] parts = field.split("=", 2);
            if (parts.length == 2) {
                fields.put(parts[0], parts[1]);
            }
        }
        return fields;
    }

    /** Compares who should be blocked with who is, and queues whatever closes the gap. */
    void reconcile(AttendanceDevice device) {
        Long gymId = device.getGym().getId();
        Set<Long> members = memberRepository.findAllByGymId(gymId).stream()
                .map(Member::getId)
                .collect(Collectors.toSet());
        LocalDate today = LocalDate.now();
        Set<Long> paidUp = subscriptionRepository.findAllByGymIdAndStatus(gymId, SubscriptionStatus.ACTIVE).stream()
                .filter(s -> s.getCurrentPeriodEnd() == null || !s.getCurrentPeriodEnd().isBefore(today))
                .map(s -> s.getMember().getId())
                .collect(Collectors.toSet());

        String mode = device.getBlockingMode() == null ? "OFF" : device.getBlockingMode();
        Set<Long> unpaid = members.stream()
                .filter(id -> mode.equals("ALL") || (mode.equals("TEST") && id.equals(device.getTestMemberId())))
                .filter(id -> !paidUp.contains(id))
                .collect(Collectors.toSet());

        Map<Long, DeviceUser> rows = userRepository.findAllByDeviceId(device.getId()).stream()
                .collect(Collectors.toMap(DeviceUser::getMemberId, row -> row));
        Set<Long> ids = new HashSet<>(unpaid);
        ids.addAll(rows.keySet());
        ids.forEach(id -> step(device.getId(), id, rows.get(id), unpaid.contains(id)));
    }

    private void step(Long deviceId, Long memberId, DeviceUser row, boolean shouldBlock) {
        LocalDateTime now = LocalDateTime.now();
        if (row == null) {
            row = new DeviceUser();
            row.setDeviceId(deviceId);
            row.setMemberId(memberId);
            move(row, State.BACKING_UP, "Waiting for the device");
            queue(deviceId, memberId, Type.QUERY_USER, null);
            queue(deviceId, memberId, Type.QUERY_FINGERS, null);
            return;
        }
        List<DeviceCommand> commands = commandRepository.findAllByDeviceIdAndMemberIdOrderByIdAsc(deviceId, memberId);
        boolean waiting = commands.stream().anyMatch(command -> command.getDoneAt() == null);

        switch (row.getState()) {
            case BACKING_UP -> {
                if (!shouldBlock) {
                    forget(row);
                } else if (!waiting) {
                    remove(row);
                }
            }
            case BLOCKED -> {
                if (!shouldBlock) {
                    restore(row);
                } else if (!waiting && !commands.isEmpty()
                        && commands.get(commands.size() - 1).getReturnCode() < 0
                        && row.getRequestedAt().isBefore(now.minusHours(1))) {
                    move(row, State.BLOCKED, "Device refused to remove them; trying again");
                    queue(deviceId, memberId, Type.DELETE_USER, null);
                }
            }
            case RESTORING -> {
                if (!waiting) {
                    LocalDateTime since = row.getRequestedAt();
                    boolean failed = commands.stream()
                            .filter(command -> !command.getCreatedAt().isBefore(since))
                            .anyMatch(command -> command.getReturnCode() < 0);
                    if (failed) {
                        move(row, State.BLOCKED, "Restoring failed; trying again");
                    } else {
                        forget(row);
                    }
                }
            }
            case SKIPPED -> {
                // Look again later: they may have been enrolled since.
                if (!shouldBlock || row.getRequestedAt().isBefore(now.minusHours(6))) {
                    forget(row);
                }
            }
        }
    }

    /** Removes a user from the device, but only if the copy we hold is complete and readable. */
    private void remove(DeviceUser row) {
        if (row.getBackedUpAt() == null || row.getBackedUpAt().isBefore(row.getRequestedAt())) {
            move(row, State.SKIPPED, "Not found on the device");
            return;
        }
        Map<String, String> user = fields(cipher.decrypt(row.getUserData()));
        if (!user.getOrDefault("Pri", "0").equals("0")) {
            move(row, State.SKIPPED, "Device admin, never removed");
            return;
        }
        List<DeviceFingerprint> fingers =
                fingerprintRepository.findAllByDeviceIdAndMemberId(row.getDeviceId(), row.getMemberId());
        List<DeviceFingerprint> fresh = fingers.stream()
                .filter(finger -> !finger.getBackedUpAt().isBefore(row.getRequestedAt()))
                .toList();
        // Without a template (or a card) there would be no way to let them back in.
        if (fresh.isEmpty() && user.getOrDefault("Card", "").replaceAll("[\\[\\]0]", "").isEmpty()) {
            move(row, State.SKIPPED, "No fingerprint copy received, left on the device");
            return;
        }
        fresh.forEach(finger -> cipher.decrypt(finger.getData()));
        fingerprintRepository.deleteAll(fingers.stream().filter(finger -> !fresh.contains(finger)).toList());
        move(row, State.BLOCKED, null);
        queue(row.getDeviceId(), row.getMemberId(), Type.DELETE_USER, null);
    }

    private void restore(DeviceUser row) {
        // An unacknowledged removal would be resent later and undo the restore.
        commandRepository.deleteAll(
                commandRepository.findAllByDeviceIdAndMemberIdOrderByIdAsc(row.getDeviceId(), row.getMemberId()));
        move(row, State.RESTORING, null);
        queue(row.getDeviceId(), row.getMemberId(), Type.RESTORE_USER, null);
        fingerprintRepository.findAllByDeviceIdAndMemberId(row.getDeviceId(), row.getMemberId())
                .forEach(finger -> queue(row.getDeviceId(), row.getMemberId(), Type.RESTORE_FINGER,
                        finger.getFingerId()));
    }

    private void move(DeviceUser row, State state, String note) {
        row.setState(state);
        row.setNote(note);
        row.setRequestedAt(LocalDateTime.now());
        userRepository.save(row);
    }

    private void queue(Long deviceId, Long memberId, Type type, Integer fingerId) {
        DeviceCommand command = new DeviceCommand();
        command.setDeviceId(deviceId);
        command.setMemberId(memberId);
        command.setType(type);
        command.setFingerId(fingerId);
        command.setCreatedAt(LocalDateTime.now());
        commandRepository.save(command);
    }

    /** Drops everything held about a member on a device, including their fingerprint copies. */
    private void forget(DeviceUser row) {
        commandRepository.deleteAll(
                commandRepository.findAllByDeviceIdAndMemberIdOrderByIdAsc(row.getDeviceId(), row.getMemberId()));
        fingerprintRepository.deleteAll(
                fingerprintRepository.findAllByDeviceIdAndMemberId(row.getDeviceId(), row.getMemberId()));
        userRepository.delete(row);
    }

    /** A member deleted from the gym loses door access and their stored fingerprints. */
    @Transactional
    public void memberDeleted(Long gymId, Long memberId) {
        for (AttendanceDevice device : deviceRepository.findAllByGymIdOrderByIdAsc(gymId)) {
            userRepository.findByDeviceIdAndMemberId(device.getId(), memberId).ifPresent(this::forget);
            if ("ALL".equals(device.getBlockingMode())
                    || ("TEST".equals(device.getBlockingMode()) && memberId.equals(device.getTestMemberId()))) {
                queue(device.getId(), memberId, Type.DELETE_USER, null);
            }
        }
    }
}
