package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.entity.AttendanceDevice;
import com.zeezaglobal.gymmanagement.entity.DeviceCommand;
import com.zeezaglobal.gymmanagement.entity.DeviceCommand.Type;
import com.zeezaglobal.gymmanagement.entity.DeviceGreeting;
import com.zeezaglobal.gymmanagement.entity.DeviceUser;
import com.zeezaglobal.gymmanagement.entity.Member;
import com.zeezaglobal.gymmanagement.repository.CheckInRepository;
import com.zeezaglobal.gymmanagement.repository.DeviceCommandRepository;
import com.zeezaglobal.gymmanagement.repository.DeviceGreetingRepository;
import com.zeezaglobal.gymmanagement.repository.DevicePunchRepository;
import com.zeezaglobal.gymmanagement.repository.DeviceUserRepository;
import com.zeezaglobal.gymmanagement.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The terminal shows a user's name when it accepts a scan, so GymSuit renames members to say what that scan
 * will mean: "Welcome X" while they are outside, "Bye X" while they are in.
 * <p>
 * Every rename first reads the user back from the device and changes only the name. A user the device doesn't
 * return is never written, so renaming can't re-create someone who was removed.
 */
@Service
@RequiredArgsConstructor
public class DeviceGreetingService {

    private final DeviceGreetingRepository greetingRepository;
    private final DeviceCommandRepository commandRepository;
    private final DevicePunchRepository punchRepository;
    private final DeviceUserRepository deviceUserRepository;
    private final MemberRepository memberRepository;
    private final CheckInRepository checkInRepository;
    private final BiometricCipher cipher;

    void reconcile(AttendanceDevice device) {
        String mode = device.getGreetingMode() == null ? "OFF" : device.getGreetingMode();
        Map<Long, DeviceGreeting> rows = greetingRepository.findAllByDeviceId(device.getId()).stream()
                .collect(Collectors.toMap(DeviceGreeting::getMemberId, row -> row));

        Set<Long> enabled = new HashSet<>();
        if (mode.equals("ALL")) {
            // Only people who have used this device, so we never ask about members who aren't on it.
            enabled.addAll(punchRepository.findMemberIdsByDeviceId(device.getId()));
        } else if (mode.equals("TEST") && device.getGreetingTestMemberId() != null) {
            enabled.add(device.getGreetingTestMemberId());
        }
        Set<Long> ids = new HashSet<>(enabled);
        ids.addAll(rows.keySet());
        if (ids.isEmpty()) {
            return;
        }

        Set<Long> inside = checkInRepository
                .findAllByGymIdAndCheckOutTimeIsNullOrderByCheckInTimeDesc(device.getGym().getId()).stream()
                .map(checkIn -> checkIn.getMember().getId())
                .collect(Collectors.toSet());
        // Anyone the door is handling is left alone: writing them could undo a block.
        Set<Long> atDoor = deviceUserRepository.findAllByDeviceId(device.getId()).stream()
                .filter(user -> user.getState() != DeviceUser.State.SKIPPED)
                .map(DeviceUser::getMemberId)
                .collect(Collectors.toSet());

        for (Long id : ids) {
            DeviceGreeting row = rows.get(id);
            Member member = memberRepository.findByIdAndGymId(id, device.getGym().getId()).orElse(null);
            if (member == null || atDoor.contains(id)) {
                forget(device.getId(), id);
                continue;
            }
            step(device.getId(), member, row, enabled.contains(id), inside.contains(id));
        }
    }

    private void step(Long deviceId, Member member, DeviceGreeting row, boolean enabled, boolean inside) {
        if (row == null) {
            row = new DeviceGreeting();
            row.setDeviceId(deviceId);
            row.setMemberId(member.getId());
        }
        List<DeviceCommand> commands = commands(deviceId, member.getId());
        if (commands.stream().anyMatch(command -> command.getDoneAt() == null)) {
            return;
        }
        if (!commands.isEmpty()) {
            DeviceCommand last = commands.get(commands.size() - 1);
            if (last.getType() == Type.GREET_SET && last.getReturnCode() >= 0) {
                row.setShownName(row.getWantedName());
            }
            commandRepository.deleteAll(commands);
            row.setUserData(null);
            greetingRepository.save(row);
        }

        String wanted = enabled
                ? DeviceUserRecords.fit((inside ? "Bye " : "Welcome ") + member.getFirstName())
                : DeviceUserRecords.fullName(member);
        boolean done = wanted.equals(row.getShownName());
        // Turned off and nothing of ours left on the device.
        if (!enabled && (done || row.getShownName() == null)) {
            forget(deviceId, member.getId());
            return;
        }
        if (done) {
            return;
        }
        // The same change failed recently (usually: not on the device). Don't ask over and over.
        if (wanted.equals(row.getWantedName()) && row.getAskedAt() != null
                && row.getAskedAt().isAfter(LocalDateTime.now().minusHours(1))) {
            return;
        }
        row.setWantedName(wanted);
        row.setAskedAt(LocalDateTime.now());
        greetingRepository.save(row);
        queue(deviceId, member.getId(), Type.GREET_QUERY);
    }

    /** The device returned a user; if we asked in order to rename them, queue the write. */
    void userReceived(Long deviceId, Long memberId, String record) {
        greetingRepository.findByDeviceIdAndMemberId(deviceId, memberId).ifPresent(row -> {
            List<DeviceCommand> commands = commands(deviceId, memberId);
            boolean asked = commands.stream().anyMatch(command -> command.getType() == Type.GREET_QUERY);
            boolean writing = commands.stream().anyMatch(command -> command.getType() == Type.GREET_SET);
            if (asked && !writing) {
                row.setUserData(cipher.encrypt(DeviceUserRecords.withName(record, row.getWantedName())));
                greetingRepository.save(row);
                queue(deviceId, memberId, Type.GREET_SET);
            }
        });
    }

    /** The command text, or null if it must no longer be sent. */
    String render(DeviceCommand command) {
        if (command.getType() == Type.GREET_QUERY) {
            return "DATA QUERY USERINFO PIN=" + command.getMemberId();
        }
        boolean atDoor = deviceUserRepository
                .findByDeviceIdAndMemberId(command.getDeviceId(), command.getMemberId())
                .filter(user -> user.getState() != DeviceUser.State.SKIPPED)
                .isPresent();
        if (atDoor) {
            return null;
        }
        return greetingRepository.findByDeviceIdAndMemberId(command.getDeviceId(), command.getMemberId())
                .filter(row -> row.getUserData() != null)
                .map(row -> "DATA UPDATE USERINFO " + cipher.decrypt(row.getUserData()))
                .orElse(null);
    }

    void forget(Long deviceId, Long memberId) {
        commandRepository.deleteAll(commands(deviceId, memberId));
        greetingRepository.findByDeviceIdAndMemberId(deviceId, memberId).ifPresent(greetingRepository::delete);
    }

    private List<DeviceCommand> commands(Long deviceId, Long memberId) {
        return commandRepository.findAllByDeviceIdAndMemberIdOrderByIdAsc(deviceId, memberId).stream()
                .filter(command -> command.getType().isGreeting())
                .toList();
    }

    private void queue(Long deviceId, Long memberId, Type type) {
        DeviceCommand command = new DeviceCommand();
        command.setDeviceId(deviceId);
        command.setMemberId(memberId);
        command.setType(type);
        command.setCreatedAt(LocalDateTime.now());
        commandRepository.save(command);
    }
}
