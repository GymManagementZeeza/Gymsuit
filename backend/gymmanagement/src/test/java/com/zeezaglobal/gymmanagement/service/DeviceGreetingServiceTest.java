package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.entity.*;
import com.zeezaglobal.gymmanagement.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DeviceGreetingServiceTest {

    private static final String USER = "PIN=42\tName=Asha K\tPri=0\tPasswd=\tCard=123\tGrp=1";

    private final List<DeviceGreeting> greetings = new ArrayList<>();
    private final List<DeviceCommand> commands = new ArrayList<>();
    private final List<CheckIn> open = new ArrayList<>();
    private final List<DeviceUser> door = new ArrayList<>();
    private final AttendanceDevice device = new AttendanceDevice();
    private final Member member = new Member();
    private DeviceGreetingService service;

    @BeforeEach
    void setUp() throws Exception {
        var greetingRepo = mock(DeviceGreetingRepository.class);
        var commandRepo = mock(DeviceCommandRepository.class);
        var userRepo = mock(DeviceUserRepository.class);
        var members = mock(MemberRepository.class);
        var checkIns = mock(CheckInRepository.class);

        Gym gym = new Gym();
        gym.setId(1L);
        device.setId(9L);
        device.setGym(gym);
        device.setGreetingMode("TEST");
        device.setGreetingTestMemberId(42L);
        member.setId(42L);
        member.setFirstName("Asha");
        member.setLastName("K");

        when(members.findByIdAndGymId(42L, 1L)).thenReturn(Optional.of(member));
        when(checkIns.findAllByGymIdAndCheckOutTimeIsNullOrderByCheckInTimeDesc(1L)).thenReturn(open);
        when(userRepo.findAllByDeviceId(9L)).thenReturn(door);
        when(userRepo.findByDeviceIdAndMemberId(any(), any())).thenAnswer(i -> door.stream().findFirst());
        when(greetingRepo.findAllByDeviceId(9L)).thenAnswer(i -> List.copyOf(greetings));
        when(greetingRepo.findByDeviceIdAndMemberId(any(), any())).thenAnswer(i -> greetings.stream().findFirst());
        when(greetingRepo.save(any())).thenAnswer(i -> {
            if (!greetings.contains(i.<DeviceGreeting>getArgument(0))) {
                greetings.add(i.getArgument(0));
            }
            return i.getArgument(0);
        });
        doAnswer(i -> greetings.remove(i.<DeviceGreeting>getArgument(0))).when(greetingRepo).delete(any());
        when(commandRepo.save(any())).thenAnswer(i -> {
            commands.add(i.getArgument(0));
            return i.getArgument(0);
        });
        when(commandRepo.findAllByDeviceIdAndMemberIdOrderByIdAsc(any(), any())).thenAnswer(i -> List.copyOf(commands));
        doAnswer(i -> {
            Iterable<DeviceCommand> gone = i.getArgument(0);
            gone.forEach(commands::remove);
            return null;
        }).when(commandRepo).deleteAll(any());

        service = new DeviceGreetingService(greetingRepo, commandRepo, mock(DevicePunchRepository.class), userRepo,
                members, checkIns, new BiometricCipher("", "test-secret"));
    }

    private void finish(DeviceCommand command) {
        command.setDoneAt(LocalDateTime.now());
        command.setReturnCode(0);
    }

    /** Reconcile, answer the query with the user record, and return what gets written. */
    private String rename() {
        service.reconcile(device);
        assertEquals("DATA QUERY USERINFO PIN=42", service.render(commands.get(0)));
        service.userReceived(9L, 42L, USER);
        DeviceCommand set = commands.get(1);
        String written = service.render(set);
        commands.forEach(this::finish);
        service.reconcile(device);
        return written;
    }

    @Test
    void greetsByWhatTheNextScanWillBeAndKeepsOtherFields() {
        assertEquals("DATA UPDATE USERINFO PIN=42\tName=Welcome Asha\tPri=0\tPasswd=\tCard=123\tGrp=1", rename());

        CheckIn visit = new CheckIn();
        visit.setMember(member);
        open.add(visit);
        assertTrue(rename().contains("Name=Bye Asha\t"));
    }

    @Test
    void turningOffPutsTheRealNameBack() {
        rename();
        device.setGreetingMode("OFF");
        assertTrue(rename().contains("Name=Asha K\t"));
        assertTrue(greetings.isEmpty());
    }

    @Test
    void neverWritesAUserTheDeviceDidNotReturn() {
        service.reconcile(device);
        commands.forEach(this::finish);
        service.reconcile(device);
        assertTrue(commands.isEmpty(), "no write, and no immediate retry");
    }

    @Test
    void leavesBlockedMembersAlone() {
        service.reconcile(device);
        service.userReceived(9L, 42L, USER);
        DeviceUser blocked = new DeviceUser();
        blocked.setMemberId(42L);
        blocked.setState(DeviceUser.State.BLOCKED);
        door.add(blocked);
        assertNull(service.render(commands.get(1)));
        service.reconcile(device);
        assertTrue(commands.isEmpty());
    }
}
