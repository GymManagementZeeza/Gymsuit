package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.dto.StaffAttendanceDtos.StaffAttendanceReport;
import com.zeezaglobal.gymmanagement.dto.StaffKind;
import com.zeezaglobal.gymmanagement.entity.Gym;
import com.zeezaglobal.gymmanagement.entity.Manager;
import com.zeezaglobal.gymmanagement.entity.StaffCheckIn;
import com.zeezaglobal.gymmanagement.repository.GymRepository;
import com.zeezaglobal.gymmanagement.repository.StaffCheckInRepository;
import com.zeezaglobal.gymmanagement.repository.TrainerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StaffAttendanceServiceTest {

    private final List<StaffCheckIn> visits = new ArrayList<>();
    private final LocalDateTime start = LocalDateTime.now().minusHours(3).withNano(0);
    private Gym gym;
    private StaffAttendanceService service;

    @BeforeEach
    void setUp() {
        var repo = mock(StaffCheckInRepository.class);
        var gyms = mock(GymRepository.class);
        var trainers = mock(TrainerRepository.class);

        Manager owner = new Manager();
        owner.setId(5L);
        owner.setFirstName("Olive");
        owner.setLastName("Owner");
        gym = new Gym();
        gym.setId(1L);
        gym.setOwner(owner);

        when(gyms.findById(1L)).thenReturn(Optional.of(gym));
        when(trainers.findByIdAndGymId(any(), any())).thenReturn(Optional.empty());
        when(trainers.findAllByGymId(1L)).thenReturn(List.of());
        when(repo.findById(any())).thenAnswer(i -> visits.stream().filter(v -> java.util.Objects.equals(v.getId(), i.getArgument(0))).findFirst());
        when(repo.save(any())).thenAnswer(i -> {
            StaffCheckIn v = i.getArgument(0);
            if (!visits.contains(v)) {
                v.setId((long) visits.size() + 1);
                visits.add(v);
            }
            return v;
        });
        when(repo.findFirstByGymIdAndKindAndStaffIdOrderByCheckInTimeDesc(any(), any(), any()))
                .thenAnswer(i -> visits.stream().max(Comparator.comparing(StaffCheckIn::getCheckInTime)));
        when(repo.findAllByGymIdAndCheckOutTimeIsNullAndCheckInTimeAfterOrderByCheckInTimeAsc(any(), any()))
                .thenAnswer(i -> visits.stream().filter(v -> v.getCheckOutTime() == null).toList());
        when(repo.findAllByGymIdAndCheckInTimeGreaterThanEqualAndCheckInTimeLessThanOrderByCheckInTimeAsc(
                any(), any(), any())).thenAnswer(i -> List.copyOf(visits));
        service = new StaffAttendanceService(repo, gyms, trainers);
    }

    private static final String OWNER_PIN = String.valueOf(DoorAccessService.staffPin(StaffKind.MANAGER, 5L));

    @Test
    void ownerScansCheckInThenOut() {
        assertTrue(service.recordScan(gym, OWNER_PIN, start));
        assertEquals(1, service.presentNow(1L).size());
        assertEquals("Olive Owner", service.presentNow(1L).get(0).name());
        assertEquals("Owner", service.presentNow(1L).get(0).role());

        assertTrue(service.recordScan(gym, OWNER_PIN, start.plusMinutes(90)));
        assertEquals(0, service.presentNow(1L).size());
        assertEquals(start.plusMinutes(90), visits.get(0).getCheckOutTime());
    }

    @Test
    void repeatScanWithinMinutesIsIgnored() {
        service.recordScan(gym, OWNER_PIN, start);
        service.recordScan(gym, OWNER_PIN, start.plusMinutes(1));
        assertEquals(1, visits.size());
        assertNull(visits.get(0).getCheckOutTime());
    }

    @Test
    void memberAndForeignPinsAreNotStaff() {
        assertFalse(service.recordScan(gym, "42", start));
        assertFalse(service.recordScan(gym, String.valueOf(DoorAccessService.staffPin(StaffKind.MANAGER, 99L)), start));
        assertFalse(service.recordScan(gym, String.valueOf(DoorAccessService.staffPin(StaffKind.TRAINER, 3L)), start));
        assertEquals(0, visits.size());
    }

    @Test
    void reportTotalsClosedVisits() {
        service.recordScan(gym, OWNER_PIN, start);
        service.recordScan(gym, OWNER_PIN, start.plusMinutes(90));
        StaffAttendanceReport report = service.report(1L, start.toLocalDate().minusDays(1), LocalDate.now());
        assertEquals(1, report.rows().size());
        assertEquals(90, report.rows().get(0).totalMinutes());
        assertEquals(1, report.rows().get(0).daysPresent());
    }

    @Test
    void forgottenCheckOutCanBeClosedAndAdjusted() {
        service.recordScan(gym, OWNER_PIN, start);
        Long id = visits.get(0).getId();
        service.checkOut(1L, id, start.plusMinutes(60));
        assertEquals(60, service.report(1L, start.toLocalDate().minusDays(1), LocalDate.now())
                .rows().get(0).totalMinutes());
        service.adjust(1L, id, start.minusMinutes(30), start.plusMinutes(60));
        assertEquals(90, service.report(1L, start.toLocalDate().minusDays(1), LocalDate.now())
                .rows().get(0).totalMinutes());
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> service.adjust(1L, id, start, start.minusMinutes(5)));
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> service.checkOut(1L, id, start.plusMinutes(100)));
    }
}
