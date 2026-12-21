package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.entity.AttendanceDevice;
import com.zeezaglobal.gymmanagement.entity.CheckIn;
import com.zeezaglobal.gymmanagement.entity.DevicePunch;
import com.zeezaglobal.gymmanagement.entity.Gym;
import com.zeezaglobal.gymmanagement.entity.Member;
import com.zeezaglobal.gymmanagement.entity.MemberSubscription;
import com.zeezaglobal.gymmanagement.entity.SubscriptionStatus;
import com.zeezaglobal.gymmanagement.repository.AttendanceDeviceRepository;
import com.zeezaglobal.gymmanagement.repository.CheckInRepository;
import com.zeezaglobal.gymmanagement.repository.DevicePunchRepository;
import com.zeezaglobal.gymmanagement.repository.MemberRepository;
import com.zeezaglobal.gymmanagement.repository.MemberSubscriptionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** The server side of ADMS ("iclock" push): turns a device's scans into check-ins and check-outs. */
@Service
@RequiredArgsConstructor
public class AdmsService {

    /** A second scan this soon after the last one is the same person scanning twice. */
    static final long REPEAT_SCAN_MINUTES = 3;

    private static final DateTimeFormatter DEVICE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final AttendanceDeviceRepository deviceRepository;
    private final DevicePunchRepository punchRepository;
    private final CheckInRepository checkInRepository;
    private final MemberRepository memberRepository;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final ExpiredScanNotifier expiredScanNotifier;
    private final StaffAttendanceService staffAttendanceService;

    /** Looks up a registered device and records that it is alive. Empty for unknown serial numbers. */
    @Transactional
    public Optional<AttendanceDevice> contact(String serialNumber) {
        Optional<AttendanceDevice> device = deviceRepository.findBySerialNumber(serialNumber);
        LocalDateTime now = LocalDateTime.now();
        device.ifPresent(d -> {
            // Devices poll every few seconds; one write a minute is enough for "last seen".
            if (d.getLastSeenAt() == null || d.getLastSeenAt().isBefore(now.minusMinutes(1))) {
                d.setLastSeenAt(now);
                deviceRepository.save(d);
            }
        });
        return device;
    }

    /**
     * Applies an ATTLOG upload: one scan per line, tab separated, starting with user ID and time.
     *
     * @return the number of lines received, which the device expects to be acknowledged
     */
    @Transactional
    public int receiveAttendance(String serialNumber, String body, String stamp) {
        AttendanceDevice device = deviceRepository.findBySerialNumber(serialNumber).orElseThrow();
        List<String> lines = body.lines().filter(line -> !line.isBlank()).toList();

        List<Scan> scans = new ArrayList<>();
        for (String line : lines) {
            String[] fields = line.split("\\t");
            if (fields.length < 2 || fields[0].isBlank() || fields[0].length() > 32) {
                continue;
            }
            try {
                scans.add(new Scan(fields[0].trim(), LocalDateTime.parse(fields[1].trim(), DEVICE_TIME)));
            } catch (DateTimeParseException ignored) {
                // A garbled line must not make the device resend the whole batch forever.
            }
        }
        // A device that was offline uploads a backlog; in/out only makes sense in time order.
        scans.sort(Comparator.comparing(Scan::time));

        LocalDateTime latestPlausible = LocalDateTime.now().plusMinutes(10);
        for (Scan scan : scans) {
            if (scan.time().isBefore(device.getCreatedAt())
                    || scan.time().isAfter(latestPlausible)
                    || punchRepository.existsByDeviceIdAndPinAndPunchTime(device.getId(), scan.pin(), scan.time())) {
                continue;
            }
            // Staff (owner, managers, trainers) scan under a staff PIN: log the scan, record their visit.
            if (staffAttendanceService.recordScan(device.getGym(), scan.pin(), scan.time())) {
                DevicePunch staffPunch = new DevicePunch();
                staffPunch.setDeviceId(device.getId());
                staffPunch.setPin(scan.pin());
                staffPunch.setPunchTime(scan.time());
                punchRepository.save(staffPunch);
                continue;
            }
            Member member = findMember(scan.pin(), device.getGym().getId()).orElse(null);

            DevicePunch punch = new DevicePunch();
            punch.setDeviceId(device.getId());
            punch.setPin(scan.pin());
            punch.setPunchTime(scan.time());
            punch.setMemberId(member == null ? null : member.getId());
            if (member != null) {
                checkMembership(punch, device.getGym(), member);
            }
            punchRepository.save(punch);

            if (member != null) {
                toggle(device, member, scan.time());
            }
        }

        if (stamp != null && !stamp.isBlank()) {
            device.setAttLogStamp(stamp);
            deviceRepository.save(device);
        }
        return lines.size();
    }

    /** Flags a scan by a member without a paid-up plan, and alerts staff the first time each day. */
    private void checkMembership(DevicePunch punch, Gym gym, Member member) {
        LocalDate day = punch.getPunchTime().toLocalDate();
        MemberSubscription active = subscriptionRepository
                .findByGymIdAndMemberIdAndStatus(gym.getId(), member.getId(), SubscriptionStatus.ACTIVE)
                .orElse(null);
        LocalDate end = active == null ? null : active.getCurrentPeriodEnd();
        // The end date itself still counts as paid.
        if (active != null && (end == null || !end.isBefore(day))) {
            return;
        }
        boolean alreadyFlagged = punchRepository.existsByMemberIdAndMembershipIssueNotNullAndPunchTimeBetween(
                member.getId(), day.atStartOfDay(), day.plusDays(1).atStartOfDay().minusSeconds(1));

        punch.setMembershipIssue(active == null ? "NO_PLAN" : "EXPIRED");
        punch.setPlanEndedOn(end);

        // A backlog from an offline device is flagged, but isn't news worth a notification.
        if (!alreadyFlagged && day.equals(LocalDate.now())) {
            expiredScanNotifier.notifyStaff(gym, member, end);
        }
    }

    private Optional<Member> findMember(String pin, Long gymId) {
        if (!pin.matches("\\d{1,18}")) {
            return Optional.empty();
        }
        return memberRepository.findByIdAndGymId(Long.parseLong(pin), gymId);
    }

    /** First scan checks in, the next one checks out. */
    private void toggle(AttendanceDevice device, Member member, LocalDateTime time) {
        CheckIn last = checkInRepository
                .findFirstByGymIdAndMemberIdOrderByCheckInTimeDesc(device.getGym().getId(), member.getId())
                .orElse(null);

        if (last != null) {
            if (time.isBefore(last.getCheckInTime().plusMinutes(REPEAT_SCAN_MINUTES))) {
                return;
            }
            LocalDateTime autoClose = last.getCheckInTime().plusHours(CheckInService.MAX_VISIT_HOURS);
            LocalDateTime out = last.getCheckOutTime();
            // Still inside, or auto-closed before this (delayed) check-out scan reached us.
            if (time.isBefore(autoClose) && (out == null || (out.equals(autoClose)))) {
                last.setCheckOutTime(time);
                checkInRepository.save(last);
                return;
            }
            if (out == null) {
                last.setCheckOutTime(autoClose);
                checkInRepository.save(last);
            } else if (time.isBefore(out.plusMinutes(REPEAT_SCAN_MINUTES))) {
                return;
            }
        }

        CheckIn checkIn = new CheckIn();
        checkIn.setGym(device.getGym());
        checkIn.setMember(member);
        checkIn.setCheckInTime(time);
        checkInRepository.save(checkIn);
    }

    private record Scan(String pin, LocalDateTime time) {
    }
}
