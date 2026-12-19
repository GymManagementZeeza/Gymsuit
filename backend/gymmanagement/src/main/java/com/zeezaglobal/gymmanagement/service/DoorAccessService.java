package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.dto.EnrollmentRequest;
import com.zeezaglobal.gymmanagement.dto.EnrolledFingersResponse;
import com.zeezaglobal.gymmanagement.dto.EnrollmentResponse;
import com.zeezaglobal.gymmanagement.dto.StaffEnrollmentRequest;
import com.zeezaglobal.gymmanagement.dto.StaffKind;
import com.zeezaglobal.gymmanagement.entity.Gym;
import com.zeezaglobal.gymmanagement.entity.Member;
import com.zeezaglobal.gymmanagement.exception.BadRequestException;
import com.zeezaglobal.gymmanagement.exception.ResourceNotFoundException;
import com.zeezaglobal.gymmanagement.entity.AttendanceDevice;
import com.zeezaglobal.gymmanagement.entity.DeviceCommand;
import com.zeezaglobal.gymmanagement.entity.DeviceCommand.Type;
import com.zeezaglobal.gymmanagement.entity.DeviceFingerprint;
import com.zeezaglobal.gymmanagement.entity.DeviceUser;
import com.zeezaglobal.gymmanagement.entity.DeviceUser.State;
import com.zeezaglobal.gymmanagement.entity.EnrolledFinger;
import com.zeezaglobal.gymmanagement.entity.SubscriptionStatus;
import com.zeezaglobal.gymmanagement.repository.AttendanceDeviceRepository;
import com.zeezaglobal.gymmanagement.repository.DeviceCommandRepository;
import com.zeezaglobal.gymmanagement.repository.DeviceFingerprintRepository;
import com.zeezaglobal.gymmanagement.repository.DeviceUserRepository;
import com.zeezaglobal.gymmanagement.repository.EnrolledFingerRepository;
import com.zeezaglobal.gymmanagement.repository.GymRepository;
import com.zeezaglobal.gymmanagement.repository.ManagerRepository;
import com.zeezaglobal.gymmanagement.repository.MemberRepository;
import com.zeezaglobal.gymmanagement.repository.MemberSubscriptionRepository;
import com.zeezaglobal.gymmanagement.repository.TrainerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Comparator;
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

    /**
     * Staff PINs on the terminal. Members use their member id as PIN, so staff live in ranges no member
     * id reaches: managers (the owner included) at 800,000,000 + manager id, trainers at
     * 900,000,000 + trainer id. Commands and enrolled-finger rows store the PIN in their member_id
     * column. Staff never get a DeviceUser row, so door blocking never touches them; their access ends
     * only when the person is deleted.
     */
    static final long MANAGER_PIN_BASE = 800_000_000L;
    static final long TRAINER_PIN_BASE = 900_000_000L;

    static long staffPin(StaffKind kind, Long staffId) {
        return (kind == StaffKind.TRAINER ? TRAINER_PIN_BASE : MANAGER_PIN_BASE) + staffId;
    }

    private final AttendanceDeviceRepository deviceRepository;
    private final DeviceUserRepository userRepository;
    private final DeviceFingerprintRepository fingerprintRepository;
    private final DeviceCommandRepository commandRepository;
    private final MemberRepository memberRepository;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final BiometricCipher cipher;
    private final DeviceGreetingService greetingService;
    private final EnrolledFingerRepository enrolledFingerRepository;
    private final GymRepository gymRepository;
    private final ManagerRepository managerRepository;
    private final TrainerRepository trainerRepository;
    /** App logins (not device users): a member whose login is disabled is kept out at the door. */
    private final com.zeezaglobal.gymmanagement.repository.UserRepository accountRepository;

    private final Map<Long, LocalDateTime> lastReconciled = new ConcurrentHashMap<>();

    /** The reply to a device asking for work: pending commands, or "OK". */
    @Transactional
    public String commandsFor(Long deviceId) {
        AttendanceDevice device = deviceRepository.findById(deviceId).orElseThrow();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime last = lastReconciled.get(deviceId);
        if (last == null || last.isBefore(now.minusSeconds(5))) {
            reconcile(device);
            greetingService.reconcile(device);
            lastReconciled.put(deviceId, now);
        }

        StringBuilder reply = new StringBuilder();
        int count = 0;
        for (DeviceCommand command : commandRepository.findAllByDeviceIdAndDoneAtIsNullOrderByIdAsc(deviceId)) {
            if (count == COMMANDS_PER_POLL) {
                break;
            }
            if (command.getType().isEnrollment() || command.getType() == Type.FINGER_CHECK
                    || command.getType() == Type.RAW) {
                LocalDateTime started = command.getSentAt() == null ? command.getCreatedAt() : command.getSentAt();
                if (started.isBefore(now.minusMinutes(2))) {
                    command.setDoneAt(now);
                    command.setReturnCode(-1);
                    commandRepository.save(command);
                    continue;
                }
                if (command.getSentAt() != null) {
                    continue;
                }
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
            case QUERY_FINGERS, FINGER_CHECK -> "DATA QUERY FINGERTMP " + pin;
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
            // Only the name is sent, so an existing user's role, card and password are not overwritten.
            case ENROLL_USER -> nameForPin(command.getMemberId())
                    .map(name -> "DATA UPDATE USERINFO " + pin + "\tName=" + name)
                    .orElse(null);
            case DELETE_FINGERS -> "DATA DELETE FINGERTMP " + pin;
            case GREET_QUERY, GREET_SET -> greetingService.render(command);
            case ENROLL_FINGER -> "ENROLL_FP " + pin + "\tFID=" + command.getFingerId() + "\tRETRY=3\tOVERWRITE=1";
            case RAW -> command.getText() == null || command.getText().isBlank() ? null : command.getText().strip();
        };
    }

    /** The display name for a terminal PIN: a member id, or a staff PIN in the ranges above. */
    private java.util.Optional<String> nameForPin(Long pin) {
        if (pin >= TRAINER_PIN_BASE) {
            return trainerRepository.findById(pin - TRAINER_PIN_BASE)
                    .map(trainer -> DeviceUserRecords.fit(trainer.getFirstName() + " " + trainer.getLastName()));
        }
        if (pin >= MANAGER_PIN_BASE) {
            return managerRepository.findById(pin - MANAGER_PIN_BASE)
                    .map(manager -> DeviceUserRecords.fit(manager.getFirstName() + " " + manager.getLastName()));
        }
        return memberRepository.findById(pin).map(DeviceUserRecords::fullName);
    }

    /** The device reporting results, one per line: ID=12&Return=0&CMD=DATA */
    @Transactional
    public void commandResults(Long deviceId, String body) {
        // Act on the answer at the very next poll.
        lastReconciled.remove(deviceId);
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
                            if (command.getType() == Type.RAW) {
                                command.setResultText(body.length() > 8000 ? body.substring(0, 8000) : body);
                            }
                            commandRepository.save(command);
                            fingersAnswered(command, result);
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
            if (isUser) {
                greetingService.userReceived(deviceId, Long.parseLong(pin), record);
            } else if (fields.getOrDefault("FID", "").matches("\\d")) {
                fingerSeen(deviceId, Long.parseLong(pin), Integer.parseInt(fields.get("FID")));
            }
            DeviceUser user = userRepository.findByDeviceIdAndMemberId(deviceId, Long.parseLong(pin)).orElse(null);
            if (user == null || user.getState() != State.BACKING_UP) {
                return;
            }
            if (isUser) {
                // Never preserve a greeting as someone's name: restore their real one.
                String name = DeviceUserRecords.nameOf(record);
                String kept = name.startsWith("Welcome ") || name.startsWith("Bye ")
                        ? memberRepository.findById(user.getMemberId())
                                .map(member -> DeviceUserRecords.withName(record, DeviceUserRecords.fullName(member)))
                                .orElse(record)
                        : record;
                user.setUserData(cipher.encrypt(kept));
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

    private void fingerSeen(Long deviceId, Long memberId, int fingerId) {
        EnrolledFinger finger = enrolledFingerRepository
                .findByDeviceIdAndMemberIdAndFingerId(deviceId, memberId, fingerId)
                .orElseGet(EnrolledFinger::new);
        finger.setDeviceId(deviceId);
        finger.setMemberId(memberId);
        finger.setFingerId(fingerId);
        finger.setSeenAt(LocalDateTime.now());
        enrolledFingerRepository.save(finger);
    }

    /** Keeps the list of enrolled fingers in step with what the device has just confirmed. */
    private void fingersAnswered(DeviceCommand command, int result) {
        if (result < 0) {
            return;
        }
        List<EnrolledFinger> fingers =
                enrolledFingerRepository.findAllByDeviceIdAndMemberId(command.getDeviceId(), command.getMemberId());
        if (command.getType() == Type.DELETE_FINGERS) {
            enrolledFingerRepository.deleteAll(fingers);
        } else if (command.getType() == Type.FINGER_CHECK || command.getType() == Type.QUERY_FINGERS) {
            // The device sends the fingers before it reports the query done: anything older is gone.
            LocalDateTime asked = command.getSentAt() == null ? command.getCreatedAt() : command.getSentAt();
            enrolledFingerRepository.deleteAll(fingers.stream()
                    .filter(finger -> finger.getSeenAt().isBefore(asked))
                    .toList());
        }
    }

    /** Which fingers the device last reported for the member. */
    public EnrolledFingersResponse enrolledFingers(Long gymId, Long deviceId, Long memberId) {
        deviceRepository.findByIdAndGymId(deviceId, gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Device not found: " + deviceId));
        memberRepository.findByIdAndGymId(memberId, gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Member not found: " + memberId));
        return fingersFor(deviceId, memberId);
    }

    /** Which fingers the device last reported for a staff member (owner, manager or trainer). */
    public EnrolledFingersResponse enrolledStaffFingers(Long gymId, Long deviceId, StaffKind kind, Long staffId) {
        deviceRepository.findByIdAndGymId(deviceId, gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Device not found: " + deviceId));
        staffOrThrow(gymId, kind, staffId);
        return fingersFor(deviceId, staffPin(kind, staffId));
    }

    private EnrolledFingersResponse fingersFor(Long deviceId, Long pin) {
        List<DeviceCommand> checks = commandRepository.findAllByDeviceIdAndMemberIdOrderByIdAsc(deviceId, pin)
                .stream()
                .filter(command -> command.getType() == Type.FINGER_CHECK || command.getType() == Type.QUERY_FINGERS)
                .toList();
        LocalDateTime recent = LocalDateTime.now().minusMinutes(2);
        boolean checking = checks.stream()
                .anyMatch(command -> command.getDoneAt() == null && command.getCreatedAt().isAfter(recent));
        LocalDateTime checkedAt = checks.stream()
                .filter(command -> command.getDoneAt() != null && command.getReturnCode() != null
                        && command.getReturnCode() >= 0)
                .map(DeviceCommand::getDoneAt)
                .max(Comparator.naturalOrder())
                .orElse(null);
        List<Integer> fingerIds = enrolledFingerRepository.findAllByDeviceIdAndMemberId(deviceId, pin).stream()
                .map(EnrolledFinger::getFingerId)
                .sorted()
                .toList();
        return new EnrolledFingersResponse(fingerIds, checking, checkedAt);
    }

    /** Asks the device which fingers the member has. The answer arrives on its next polls. */
    @Transactional
    public EnrolledFingersResponse checkFingers(Long gymId, Long deviceId, Long memberId) {
        onlineDeviceFor(gymId, deviceId, memberId);
        queueFingerCheck(deviceId, memberId);
        return fingersFor(deviceId, memberId);
    }

    /** Asks the device which fingers a staff member has. */
    @Transactional
    public EnrolledFingersResponse checkStaffFingers(Long gymId, Long deviceId, StaffKind kind, Long staffId) {
        onlineDevice(gymId, deviceId);
        staffOrThrow(gymId, kind, staffId);
        long pin = staffPin(kind, staffId);
        queueFingerCheck(deviceId, pin);
        return fingersFor(deviceId, pin);
    }

    private void queueFingerCheck(Long deviceId, Long pin) {
        LocalDateTime recent = LocalDateTime.now().minusMinutes(2);
        boolean pending = commandRepository.findAllByDeviceIdAndMemberIdOrderByIdAsc(deviceId, pin).stream()
                .anyMatch(command -> command.getType() == Type.FINGER_CHECK && command.getDoneAt() == null
                        && command.getCreatedAt().isAfter(recent));
        if (!pending) {
            queue(deviceId, pin, Type.FINGER_CHECK, null);
        }
    }

    /**
     * Compares who should be blocked with who is, and queues whatever closes the gap.
     * Blocked: unpaid members (per the device's blocking mode) plus, whatever the mode,
     * members whose login the super admin disabled — restoring the login lets them back in.
     */
    void reconcile(AttendanceDevice device) {
        Long gymId = device.getGym().getId();
        Set<Long> members = new HashSet<>(memberRepository.findIdsByGymId(gymId));
        LocalDate today = LocalDate.now();
        Set<Long> paidUp = subscriptionRepository.findAllByGymIdAndStatus(gymId, SubscriptionStatus.ACTIVE).stream()
                .filter(s -> s.getCurrentPeriodEnd() == null || !s.getCurrentPeriodEnd().isBefore(today))
                .map(s -> s.getMember().getId())
                .collect(Collectors.toSet());

        String mode = device.getBlockingMode() == null ? "OFF" : device.getBlockingMode();
        Set<Long> unpaid = members.stream()
                .filter(id -> mode.equals("ALL") || (mode.equals("TEST") && id.equals(device.getTestMemberId())))
                .filter(id -> !paidUp.contains(id))
                .collect(Collectors.toCollection(HashSet::new));
        accountRepository.findDisabledMemberIdsByGymId(gymId).stream()
                .filter(members::contains)
                .forEach(unpaid::add);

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
        List<DeviceCommand> commands = doorCommands(deviceId, memberId);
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
        commandRepository.deleteAll(doorCommands(row.getDeviceId(), row.getMemberId()));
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

    private DeviceCommand queue(Long deviceId, Long memberId, Type type, Integer fingerId) {
        DeviceCommand command = new DeviceCommand();
        command.setDeviceId(deviceId);
        command.setMemberId(memberId);
        command.setType(type);
        command.setFingerId(fingerId);
        command.setCreatedAt(LocalDateTime.now());
        return commandRepository.save(command);
    }

    /** Drops everything held about a member on a device, including their fingerprint copies. */
    private void forget(DeviceUser row) {
        commandRepository.deleteAll(doorCommands(row.getDeviceId(), row.getMemberId()));
        fingerprintRepository.deleteAll(
                fingerprintRepository.findAllByDeviceIdAndMemberId(row.getDeviceId(), row.getMemberId()));
        userRepository.delete(row);
    }

    private List<DeviceCommand> doorCommands(Long deviceId, Long memberId) {
        return commandRepository.findAllByDeviceIdAndMemberIdOrderByIdAsc(deviceId, memberId).stream()
                .filter(command -> command.getType().isDoor())
                .toList();
    }

    /** Puts the member on the device and asks it to capture a finger now. */
    @Transactional
    public EnrollmentResponse enroll(Long gymId, Long deviceId, EnrollmentRequest request) {
        AttendanceDevice device = onlineDeviceFor(gymId, deviceId, request.memberId());
        Long memberId = request.memberId();
        boolean blocking = "ALL".equals(device.getBlockingMode())
                || ("TEST".equals(device.getBlockingMode()) && memberId.equals(device.getTestMemberId()));
        boolean paidUp = subscriptionRepository.findByGymIdAndMemberIdAndStatus(gymId, memberId, SubscriptionStatus.ACTIVE)
                .map(s -> s.getCurrentPeriodEnd() == null || !s.getCurrentPeriodEnd().isBefore(LocalDate.now()))
                .orElse(false);
        if (blocking && !paidUp) {
            throw new BadRequestException("Door blocking would remove them again. Give them an active plan first");
        }
        return enrollPin(deviceId, memberId, request.fingerId());
    }

    /**
     * Puts a staff member (owner, manager or trainer) on the device and asks it to capture a finger.
     * Staff have no plan and no door blocking, so nothing here can remove them again.
     */
    @Transactional
    public EnrollmentResponse enrollStaff(Long gymId, Long deviceId, StaffEnrollmentRequest request) {
        onlineDevice(gymId, deviceId);
        staffOrThrow(gymId, request.kind(), request.staffId());
        return enrollPin(deviceId, staffPin(request.kind(), request.staffId()), request.fingerId());
    }

    private EnrollmentResponse enrollPin(Long deviceId, Long pin, int fingerId) {
        clearForNewRequest(deviceId, pin);
        queue(deviceId, pin, Type.ENROLL_USER, null);
        return enrollment(queue(deviceId, pin, Type.ENROLL_FINGER, fingerId));
    }

    /** Removes every fingerprint the member has on the device. The user, card and password stay. */
    @Transactional
    public EnrollmentResponse deleteFingerprints(Long gymId, Long deviceId, Long memberId) {
        onlineDeviceFor(gymId, deviceId, memberId);
        return deleteFingerprintsPin(deviceId, memberId);
    }

    /** Removes every fingerprint a staff member has on the device. The user, card and password stay. */
    @Transactional
    public EnrollmentResponse deleteStaffFingerprints(Long gymId, Long deviceId, StaffKind kind, Long staffId) {
        onlineDevice(gymId, deviceId);
        staffOrThrow(gymId, kind, staffId);
        return deleteFingerprintsPin(deviceId, staffPin(kind, staffId));
    }

    private EnrollmentResponse deleteFingerprintsPin(Long deviceId, Long pin) {
        clearForNewRequest(deviceId, pin);
        return enrollment(queue(deviceId, pin, Type.DELETE_FINGERS, null));
    }

    private AttendanceDevice onlineDeviceFor(Long gymId, Long deviceId, Long memberId) {
        AttendanceDevice device = onlineDevice(gymId, deviceId);
        memberRepository.findByIdAndGymId(memberId, gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Member not found: " + memberId));
        return device;
    }

    private AttendanceDevice onlineDevice(Long gymId, Long deviceId) {
        AttendanceDevice device = deviceRepository.findByIdAndGymId(deviceId, gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Device not found: " + deviceId));
        if (device.getLastSeenAt() == null || device.getLastSeenAt().isBefore(LocalDateTime.now().minusMinutes(3))) {
            throw new BadRequestException("The device is offline");
        }
        return device;
    }

    /** The staff person must belong to this gym: the owner or an assigned manager, or one of its trainers. */
    private void staffOrThrow(Long gymId, StaffKind kind, Long staffId) {
        boolean belongs = switch (kind) {
            case MANAGER -> {
                Gym gym = gymRepository.findById(gymId)
                        .orElseThrow(() -> new ResourceNotFoundException("Gym not found: " + gymId));
                yield (gym.getOwner() != null && staffId.equals(gym.getOwner().getId()))
                        || gym.getManagers().stream().anyMatch(manager -> staffId.equals(manager.getId()));
            }
            case TRAINER -> trainerRepository.findByIdAndGymId(staffId, gymId).isPresent();
        };
        if (!belongs) {
            throw new ResourceNotFoundException(
                    (kind == StaffKind.TRAINER ? "Trainer" : "Manager") + " not found: " + staffId);
        }
    }

    private void clearForNewRequest(Long deviceId, Long memberId) {
        userRepository.findByDeviceIdAndMemberId(deviceId, memberId).ifPresent(row -> {
            if (row.getState() == State.BLOCKED || row.getState() == State.RESTORING) {
                throw new BadRequestException("This member is blocked or being restored. "
                        + "Give them an active plan and wait a minute");
            }
            forget(row);
        });
        // A newer request replaces one the device hasn't finished.
        commandRepository.deleteAll(commandRepository.findAllByDeviceIdAndMemberIdOrderByIdAsc(deviceId, memberId)
                .stream().filter(command -> command.getType().isEnrollment()).toList());
    }

    public EnrollmentResponse enrollmentStatus(Long gymId, Long deviceId, Long commandId) {
        deviceRepository.findByIdAndGymId(deviceId, gymId)
                .orElseThrow(() -> new ResourceNotFoundException("Device not found: " + deviceId));
        return commandRepository.findById(commandId)
                .filter(c -> c.getDeviceId().equals(deviceId) && (c.getType() == Type.ENROLL_FINGER || c.getType() == Type.DELETE_FINGERS))
                .map(DoorAccessService::enrollment)
                .orElseThrow(() -> new ResourceNotFoundException("Enrollment not found: " + commandId));
    }

    private static EnrollmentResponse enrollment(DeviceCommand command) {
        String state;
        if (command.getDoneAt() != null) {
            state = command.getReturnCode() < 0 ? "FAILED" : "DONE";
        } else if (command.getCreatedAt().isBefore(LocalDateTime.now().minusMinutes(3))) {
            state = "FAILED";
        } else {
            state = command.getSentAt() == null ? "WAITING" : "ON_DEVICE";
        }
        return new EnrollmentResponse(command.getId(), state, command.getReturnCode());
    }

    /** A member deleted from the gym loses door access and their stored fingerprints. */
    @Transactional
    public void memberDeleted(Long gymId, Long memberId) {
        for (AttendanceDevice device : deviceRepository.findAllByGymIdOrderByIdAsc(gymId)) {
            userRepository.findByDeviceIdAndMemberId(device.getId(), memberId).ifPresent(this::forget);
            enrolledFingerRepository.deleteAll(enrolledFingerRepository.findAllByDeviceIdAndMemberId(device.getId(), memberId));
            // A pending rename would write the deleted member back onto the device.
            greetingService.forget(device.getId(), memberId);
            if ("ALL".equals(device.getBlockingMode())
                    || ("TEST".equals(device.getBlockingMode()) && memberId.equals(device.getTestMemberId()))) {
                queue(device.getId(), memberId, Type.DELETE_USER, null);
            }
        }
    }

    /**
     * A staff member removed from the gym loses door access on every device. Unlike members there is
     * no blocking mode to check: staff access ends only here, when the person is deleted.
     */
    @Transactional
    public void staffDeleted(Long gymId, StaffKind kind, Long staffId) {
        long pin = staffPin(kind, staffId);
        for (AttendanceDevice device : deviceRepository.findAllByGymIdOrderByIdAsc(gymId)) {
            enrolledFingerRepository.deleteAll(enrolledFingerRepository.findAllByDeviceIdAndMemberId(device.getId(), pin));
            greetingService.forget(device.getId(), pin);
            // A pending enrollment would write the deleted person back onto the device.
            commandRepository.deleteAll(commandRepository.findAllByDeviceIdAndMemberIdOrderByIdAsc(device.getId(), pin)
                    .stream().filter(command -> command.getType().isEnrollment()).toList());
            queue(device.getId(), pin, Type.DELETE_USER, null);
        }
    }

    /** A manager record deleted outright loses door access at every gym they owned or managed. */
    @Transactional
    public void managerDeletedEverywhere(Long managerId) {
        for (Gym gym : gymRepository.findAll()) {
            boolean theirs = (gym.getOwner() != null && managerId.equals(gym.getOwner().getId()))
                    || gym.getManagers().stream().anyMatch(manager -> managerId.equals(manager.getId()));
            if (theirs) {
                staffDeleted(gym.getId(), StaffKind.MANAGER, managerId);
            }
        }
    }
}
