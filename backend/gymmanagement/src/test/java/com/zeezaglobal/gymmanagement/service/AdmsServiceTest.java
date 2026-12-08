package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.controller.AdmsController;
import com.zeezaglobal.gymmanagement.entity.AttendanceDevice;
import com.zeezaglobal.gymmanagement.entity.CheckIn;
import com.zeezaglobal.gymmanagement.entity.DevicePunch;
import com.zeezaglobal.gymmanagement.entity.Gym;
import com.zeezaglobal.gymmanagement.entity.Member;
import com.zeezaglobal.gymmanagement.repository.AttendanceDeviceRepository;
import com.zeezaglobal.gymmanagement.repository.CheckInRepository;
import com.zeezaglobal.gymmanagement.repository.DevicePunchRepository;
import com.zeezaglobal.gymmanagement.repository.MemberRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Drives the ADMS endpoints with the requests a terminal sends, over in-memory repositories. */
class AdmsServiceTest {

    private final List<CheckIn> checkIns = new ArrayList<>();
    private final List<DevicePunch> punches = new ArrayList<>();
    private final LocalDateTime start = LocalDateTime.now().minusHours(20).truncatedTo(ChronoUnit.SECONDS);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        var devices = mock(AttendanceDeviceRepository.class);
        var punchRepo = mock(DevicePunchRepository.class);
        var checkInRepo = mock(CheckInRepository.class);
        var members = mock(MemberRepository.class);

        Gym gym = new Gym();
        gym.setId(1L);
        AttendanceDevice device = new AttendanceDevice();
        device.setId(9L);
        device.setGym(gym);
        device.setSerialNumber("SN1");
        device.setCreatedAt(start);
        Member member = new Member();
        member.setId(42L);

        when(devices.findBySerialNumber("SN1")).thenReturn(Optional.of(device));
        when(members.findByIdAndGymId(42L, 1L)).thenReturn(Optional.of(member));
        when(punchRepo.existsByDeviceIdAndPinAndPunchTime(any(), any(), any())).thenAnswer(i -> punches.stream()
                .anyMatch(p -> p.getPin().equals(i.getArgument(1)) && p.getPunchTime().equals(i.getArgument(2))));
        when(punchRepo.save(any())).thenAnswer(i -> {
            punches.add(i.getArgument(0));
            return i.getArgument(0);
        });
        when(checkInRepo.findFirstByGymIdAndMemberIdOrderByCheckInTimeDesc(1L, 42L))
                .thenAnswer(i -> checkIns.stream().max(Comparator.comparing(CheckIn::getCheckInTime)));
        when(checkInRepo.save(any())).thenAnswer(i -> {
            CheckIn c = i.getArgument(0);
            if (!checkIns.contains(c)) {
                checkIns.add(c);
            }
            return c;
        });

        mvc = MockMvcBuilders.standaloneSetup(
                new AdmsController(new AdmsService(devices, punchRepo, checkInRepo, members))).build();
    }

    private LocalDateTime at(long minutes) {
        return start.plusMinutes(minutes);
    }

    private void scan(String pin, long... minutes) throws Exception {
        StringBuilder body = new StringBuilder();
        for (long m : minutes) {
            body.append(pin).append('\t')
                    .append(at(m).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")))
                    .append("\t0\t1\t0\t0\n");
        }
        mvc.perform(post("/iclock/cdata?SN=SN1&table=ATTLOG&Stamp=5")
                        .contentType("application/x-www-form-urlencoded").content(body.toString()))
                .andExpect(status().isOk())
                .andExpect(content().string("OK: " + minutes.length));
    }

    @Test
    void firstScanChecksInAndSecondChecksOut() throws Exception {
        scan("42", 10);
        scan("42", 11); // double scan
        assertNull(checkIns.get(0).getCheckOutTime());
        scan("42", 70);
        scan("42", 71); // double scan
        assertEquals(1, checkIns.size());
        assertEquals(at(70), checkIns.get(0).getCheckOutTime());
    }

    @Test
    void resentLogsAreAppliedOnce() throws Exception {
        scan("42", 10, 70);
        scan("42", 10, 70);
        assertEquals(1, checkIns.size());
        assertEquals(2, punches.size());
    }

    @Test
    void forgottenCheckOutStartsANewVisit() throws Exception {
        scan("42", 10);
        scan("42", 600);
        assertEquals(2, checkIns.size());
        assertEquals(at(250), checkIns.get(0).getCheckOutTime());
        assertNull(checkIns.get(1).getCheckOutTime());
    }

    @Test
    void lateCheckOutReplacesTheAutoCheckOut() throws Exception {
        scan("42", 10);
        checkIns.get(0).setCheckOutTime(at(250));
        scan("42", 70);
        assertEquals(1, checkIns.size());
        assertEquals(at(70), checkIns.get(0).getCheckOutTime());
    }

    @Test
    void ignoresHistoryFromBeforeRegistrationAndUnknownUsers() throws Exception {
        scan("42", -60);
        scan("999", 10);
        assertEquals(0, checkIns.size());
        assertEquals(1, punches.size());
        assertNull(punches.get(0).getMemberId());
    }

    @Test
    void handshakeAndPollOnlyForRegisteredDevices() throws Exception {
        mvc.perform(get("/iclock/cdata?SN=SN1&options=all")).andExpect(status().isOk());
        mvc.perform(get("/iclock/getrequest?SN=SN1")).andExpect(content().string("OK"));
        mvc.perform(get("/iclock/getrequest?SN=NOPE")).andExpect(status().isForbidden());
        mvc.perform(get("/iclock/getrequest")).andExpect(status().isBadRequest());
    }
}
