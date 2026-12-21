package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.dto.StaffAttendanceDtos.PresentStaff;
import com.zeezaglobal.gymmanagement.dto.StaffAttendanceDtos.StaffAttendanceReport;
import com.zeezaglobal.gymmanagement.dto.StaffAttendanceDtos.StaffReportRow;
import com.zeezaglobal.gymmanagement.dto.StaffAttendanceDtos.Visit;
import com.zeezaglobal.gymmanagement.dto.StaffKind;
import com.zeezaglobal.gymmanagement.entity.Gym;
import com.zeezaglobal.gymmanagement.entity.Manager;
import com.zeezaglobal.gymmanagement.entity.StaffCheckIn;
import com.zeezaglobal.gymmanagement.entity.Trainer;
import com.zeezaglobal.gymmanagement.repository.GymRepository;
import com.zeezaglobal.gymmanagement.repository.StaffCheckInRepository;
import com.zeezaglobal.gymmanagement.repository.TrainerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

/**
 * Staff (owner, managers, trainers) scan on the same door terminal as members, under their staff PIN
 * (see {@link DoorAccessService}). The first scan of a visit checks in, the next one checks out.
 */
@Service
@RequiredArgsConstructor
public class StaffAttendanceService {

    /** A second scan this soon after the last one is the same person scanning twice. */
    static final long REPEAT_SCAN_MINUTES = 3;
    /** A visit with no check-out scan is closed after this long, and no longer counts as present. */
    static final long MAX_VISIT_HOURS = 16;
    private static final long MAX_REPORT_DAYS = 366;

    private final StaffCheckInRepository checkInRepository;
    private final GymRepository gymRepository;
    private final TrainerRepository trainerRepository;

    private record StaffRef(StaffKind kind, Long id) {
    }

    /** The staff person a terminal PIN belongs to in this gym, if it is a staff PIN at all. */
    private Optional<StaffRef> resolve(Gym gym, String pin) {
        if (pin == null || !pin.matches("\\d{1,18}")) {
            return Optional.empty();
        }
        long value = Long.parseLong(pin);
        if (value < DoorAccessService.MANAGER_PIN_BASE) {
            return Optional.empty();
        }
        StaffKind kind = value >= DoorAccessService.TRAINER_PIN_BASE ? StaffKind.TRAINER : StaffKind.MANAGER;
        long id = value - (kind == StaffKind.TRAINER ? DoorAccessService.TRAINER_PIN_BASE
                : DoorAccessService.MANAGER_PIN_BASE);
        boolean belongs = switch (kind) {
            case MANAGER -> (gym.getOwner() != null && gym.getOwner().getId().equals(id))
                    || gym.getManagers().stream().anyMatch(m -> m.getId().equals(id));
            case TRAINER -> trainerRepository.findByIdAndGymId(id, gym.getId()).isPresent();
        };
        return belongs ? Optional.of(new StaffRef(kind, id)) : Optional.empty();
    }

    /**
     * Applies one scan. Returns false when the PIN is not a staff member of this gym, so the caller can
     * carry on treating it as a member scan.
     */
    @Transactional
    public boolean recordScan(Gym gym, String pin, LocalDateTime time) {
        StaffRef staff = resolve(gym, pin).orElse(null);
        if (staff == null) {
            return false;
        }
        StaffCheckIn last = checkInRepository
                .findFirstByGymIdAndKindAndStaffIdOrderByCheckInTimeDesc(gym.getId(), staff.kind(), staff.id())
                .orElse(null);

        if (last != null) {
            if (time.isBefore(last.getCheckInTime().plusMinutes(REPEAT_SCAN_MINUTES))) {
                return true;
            }
            LocalDateTime autoClose = last.getCheckInTime().plusHours(MAX_VISIT_HOURS);
            LocalDateTime out = last.getCheckOutTime();
            if (out == null && time.isBefore(autoClose)) {
                last.setCheckOutTime(time);
                checkInRepository.save(last);
                return true;
            }
            if (out == null) {
                last.setCheckOutTime(autoClose);
                checkInRepository.save(last);
            } else if (time.isBefore(out.plusMinutes(REPEAT_SCAN_MINUTES))) {
                return true;
            }
        }

        StaffCheckIn visit = new StaffCheckIn();
        visit.setGymId(gym.getId());
        visit.setKind(staff.kind());
        visit.setStaffId(staff.id());
        visit.setCheckInTime(time);
        checkInRepository.save(visit);
        return true;
    }

    private record Person(StaffKind kind, Long id, String name, String role) {
    }

    private Map<String, Person> people(Gym gym) {
        Map<String, Person> people = new LinkedHashMap<>();
        Manager owner = gym.getOwner();
        if (owner != null) {
            people.put(key(StaffKind.MANAGER, owner.getId()),
                    new Person(StaffKind.MANAGER, owner.getId(), name(owner), "Owner"));
        }
        for (Manager manager : gym.getManagers()) {
            people.putIfAbsent(key(StaffKind.MANAGER, manager.getId()),
                    new Person(StaffKind.MANAGER, manager.getId(), name(manager), "Staff"));
        }
        for (Trainer trainer : trainerRepository.findAllByGymId(gym.getId())) {
            people.put(key(StaffKind.TRAINER, trainer.getId()),
                    new Person(StaffKind.TRAINER, trainer.getId(),
                            trainer.getFirstName() + " " + trainer.getLastName(), "Trainer"));
        }
        return people;
    }

    private static String key(StaffKind kind, Long id) {
        return kind + ":" + id;
    }

    private static String name(Manager manager) {
        return (manager.getFirstName() + " " + manager.getLastName()).trim();
    }

    private Gym gym(Long gymId) {
        return gymRepository.findById(gymId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Gym not found: " + gymId));
    }

    /** Staff who have checked in and not out, ignoring visits old enough to have been forgotten. */
    @Transactional(readOnly = true)
    public List<PresentStaff> presentNow(Long gymId) {
        Gym gym = gym(gymId);
        Map<String, Person> people = people(gym);
        LocalDateTime cutoff = LocalDateTime.now().minusHours(MAX_VISIT_HOURS);
        List<PresentStaff> present = new ArrayList<>();
        for (StaffCheckIn visit : checkInRepository
                .findAllByGymIdAndCheckOutTimeIsNullAndCheckInTimeAfterOrderByCheckInTimeAsc(gymId, cutoff)) {
            Person person = people.get(key(visit.getKind(), visit.getStaffId()));
            if (person != null) {
                present.add(new PresentStaff(visit.getId(), person.kind(), person.id(), person.name(), person.role(),
                        visit.getCheckInTime()));
            }
        }
        return present;
    }

    /** Every staff person's visits between two dates, both included. */
    @Transactional(readOnly = true)
    public StaffAttendanceReport report(Long gymId, LocalDate from, LocalDate to) {
        if (to.isBefore(from) || Duration.between(from.atStartOfDay(), to.atStartOfDay()).toDays() > MAX_REPORT_DAYS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pick a period of up to a year.");
        }
        Gym gym = gym(gymId);
        Map<String, Person> people = people(gym);
        Map<String, List<StaffCheckIn>> byPerson = new LinkedHashMap<>();
        people.keySet().forEach(k -> byPerson.put(k, new ArrayList<>()));
        for (StaffCheckIn visit : checkInRepository
                .findAllByGymIdAndCheckInTimeGreaterThanEqualAndCheckInTimeLessThanOrderByCheckInTimeAsc(
                        gymId, from.atStartOfDay(), to.plusDays(1).atStartOfDay())) {
            List<StaffCheckIn> list = byPerson.get(key(visit.getKind(), visit.getStaffId()));
            if (list != null) {
                list.add(visit);
            }
        }

        List<StaffReportRow> rows = new ArrayList<>();
        byPerson.forEach((k, visits) -> {
            Person person = people.get(k);
            TreeSet<LocalDate> days = new TreeSet<>();
            long total = 0;
            List<Visit> out = new ArrayList<>();
            for (StaffCheckIn visit : visits) {
                days.add(visit.getCheckInTime().toLocalDate());
                long minutes = visit.getCheckOutTime() == null ? 0
                        : Math.max(0, Duration.between(visit.getCheckInTime(), visit.getCheckOutTime()).toMinutes());
                total += minutes;
                out.add(new Visit(visit.getId(), visit.getCheckInTime(), visit.getCheckOutTime(), minutes));
            }
            rows.add(new StaffReportRow(person.kind(), person.id(), person.name(), person.role(), days.size(),
                    total, out));
        });
        rows.sort(Comparator.comparing(StaffReportRow::name, String.CASE_INSENSITIVE_ORDER));
        return new StaffAttendanceReport(from, to, rows);
    }

    private StaffCheckIn visit(Long gymId, Long visitId) {
        return checkInRepository.findById(visitId)
                .filter(v -> v.getGymId().equals(gymId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Visit not found: " + visitId));
    }

    /** Fixes the times of a visit, for example when someone scanned late or forgot to scan out. */
    @Transactional
    public Visit adjust(Long gymId, Long visitId, LocalDateTime in, LocalDateTime out) {
        StaffCheckIn visit = visit(gymId, visitId);
        LocalDateTime latest = LocalDateTime.now().plusMinutes(10);
        if (in.isAfter(latest) || (out != null && (out.isAfter(latest) || !out.isAfter(in)))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Check-out must be after check-in, and neither can be in the future.");
        }
        visit.setCheckInTime(in);
        visit.setCheckOutTime(out);
        checkInRepository.save(visit);
        return toVisit(visit);
    }

    /** Checks out someone who forgot to scan out: at the given time, or now. */
    @Transactional
    public Visit checkOut(Long gymId, Long visitId, LocalDateTime at) {
        StaffCheckIn visit = visit(gymId, visitId);
        if (visit.getCheckOutTime() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This visit is already checked out.");
        }
        LocalDateTime out = at == null ? LocalDateTime.now() : at;
        if (!out.isAfter(visit.getCheckInTime()) || out.isAfter(LocalDateTime.now().plusMinutes(10))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Check-out must be after check-in and not in the future.");
        }
        visit.setCheckOutTime(out);
        checkInRepository.save(visit);
        return toVisit(visit);
    }

    private static Visit toVisit(StaffCheckIn visit) {
        long minutes = visit.getCheckOutTime() == null ? 0
                : Math.max(0, Duration.between(visit.getCheckInTime(), visit.getCheckOutTime()).toMinutes());
        return new Visit(visit.getId(), visit.getCheckInTime(), visit.getCheckOutTime(), minutes);
    }
}
