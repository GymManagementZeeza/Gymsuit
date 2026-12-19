package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.dto.EnrollmentRequest;
import com.zeezaglobal.gymmanagement.entity.*;
import com.zeezaglobal.gymmanagement.exception.BadRequestException;
import com.zeezaglobal.gymmanagement.entity.DeviceUser.State;
import com.zeezaglobal.gymmanagement.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Plays the part of the terminal: collects commands, uploads records and reports results. */
class DoorAccessServiceTest {

    private static final String USER = "USER PIN=42\tName=A\tPri=0\tPasswd=\tCard=\tGrp=1";
    private static final String FINGER = "FP PIN=42\tFID=6\tSize=8\tValid=1\tTMP=SECRETFP";

    private final List<DeviceUser> users = new ArrayList<>();
    private final List<DeviceFingerprint> fingers = new ArrayList<>();
    private final List<DeviceCommand> commands = new ArrayList<>();
    private final List<EnrolledFinger> enrolled = new ArrayList<>();
    private final List<MemberSubscription> subscriptions = new ArrayList<>();
    private final AttendanceDevice device = new AttendanceDevice();
    private final List<Long> disabledMembers = new ArrayList<>();
    private DoorAccessService service;
    private long nextId;

    @BeforeEach
    void setUp() throws Exception {
        var devices = mock(AttendanceDeviceRepository.class);
        var userRepo = mock(DeviceUserRepository.class);
        var fingerRepo = mock(DeviceFingerprintRepository.class);
        var commandRepo = mock(DeviceCommandRepository.class);
        var members = mock(MemberRepository.class);
        var subscriptionRepo = mock(MemberSubscriptionRepository.class);

        Gym gym = new Gym();
        gym.setId(1L);
        device.setId(9L);
        device.setGym(gym);
        device.setBlockingMode("ALL");
        Member member = new Member();
        member.setId(42L);
        member.setFirstName("Asha");
        member.setLastName("K");
        when(members.findById(42L)).thenReturn(Optional.of(member));
        when(members.findByIdAndGymId(42L, 1L)).thenReturn(Optional.of(member));
        when(devices.findByIdAndGymId(9L, 1L)).thenReturn(Optional.of(device));
        when(subscriptionRepo.findByGymIdAndMemberIdAndStatus(1L, 42L, SubscriptionStatus.ACTIVE))
                .thenReturn(Optional.empty());
        when(members.findIdsByGymId(1L)).thenReturn(List.of(member.getId()));
        when(subscriptionRepo.findAllByGymIdAndStatus(1L, SubscriptionStatus.ACTIVE)).thenReturn(subscriptions);

        when(userRepo.save(any())).thenAnswer(i -> keep(users, i.getArgument(0)));
        when(userRepo.findAllByDeviceId(9L)).thenAnswer(i -> List.copyOf(users));
        when(userRepo.findByDeviceIdAndMemberId(any(), any())).thenAnswer(i -> users.stream().findFirst());
        doAnswer(i -> users.remove((DeviceUser) i.getArgument(0))).when(userRepo).delete(any());

        when(fingerRepo.save(any())).thenAnswer(i -> keep(fingers, i.getArgument(0)));
        when(fingerRepo.findAllByDeviceIdAndMemberId(any(), any())).thenAnswer(i -> List.copyOf(fingers));
        when(fingerRepo.findByDeviceIdAndMemberIdAndFingerId(any(), any(), anyInt())).thenAnswer(i ->
                fingers.stream().filter(f -> f.getFingerId() == (int) i.getArgument(2)).findFirst());
        doAnswer(i -> fingers.removeAll(list(i.getArgument(0)))).when(fingerRepo).deleteAll(any());

        when(commandRepo.save(any())).thenAnswer(i -> {
            DeviceCommand c = i.getArgument(0);
            if (c.getId() == null) {
                c.setId(++nextId);
            }
            return keep(commands, c);
        });
        when(commandRepo.findAllByDeviceIdAndDoneAtIsNullOrderByIdAsc(9L))
                .thenAnswer(i -> commands.stream().filter(c -> c.getDoneAt() == null).toList());
        when(commandRepo.findAllByDeviceIdAndMemberIdOrderByIdAsc(any(), any()))
                .thenAnswer(i -> List.copyOf(commands));
        when(commandRepo.findById(any())).thenAnswer(i ->
                commands.stream().filter(c -> c.getId().equals(i.getArgument(0))).findFirst());
        doAnswer(i -> commands.removeAll(list(i.getArgument(0)))).when(commandRepo).deleteAll(any());

        var enrolledRepo = mock(EnrolledFingerRepository.class);
        when(enrolledRepo.save(any())).thenAnswer(i -> keep(enrolled, i.getArgument(0)));
        when(enrolledRepo.findAllByDeviceIdAndMemberId(any(), any())).thenAnswer(i -> List.copyOf(enrolled));
        when(enrolledRepo.findByDeviceIdAndMemberIdAndFingerId(any(), any(), anyInt())).thenAnswer(i ->
                enrolled.stream().filter(f -> f.getFingerId() == (int) i.getArgument(2)).findFirst());
        doAnswer(i -> enrolled.removeAll(list(i.getArgument(0)))).when(enrolledRepo).deleteAll(any());

        when(devices.findById(9L)).thenReturn(Optional.of(device));
        var accounts = mock(UserRepository.class);
        when(accounts.findDisabledMemberIdsByGymId(1L)).thenAnswer(i -> List.copyOf(disabledMembers));
        service = new DoorAccessService(devices, userRepo, fingerRepo, commandRepo, members, subscriptionRepo,
                new BiometricCipher("", "test-secret"), mock(DeviceGreetingService.class), enrolledRepo,
                mock(com.zeezaglobal.gymmanagement.repository.GymRepository.class),
                mock(com.zeezaglobal.gymmanagement.repository.ManagerRepository.class),
                mock(com.zeezaglobal.gymmanagement.repository.TrainerRepository.class), accounts);
    }

    private static <T> T keep(List<T> list, T item) {
        if (!list.contains(item)) {
            list.add(item);
        }
        return item;
    }

    private static List<Object> list(Iterable<?> items) {
        List<Object> out = new ArrayList<>();
        items.forEach(out::add);
        return out;
    }

    /** One round: reconcile, then the device collects its commands and reports each with the given result. */
    private String round(int result, String... uploads) {
        service.reconcile(device);
        StringBuilder sent = new StringBuilder();
        // commandsFor also reconciles on its first call; the second reconcile finds nothing new to do.
        String reply = service.commandsFor(9L);
        if (!reply.equals("OK")) {
            sent.append(reply);
            for (String upload : uploads) {
                service.receiveUserData(9L, upload);
            }
            var ids = Pattern.compile("C:(\\d+):").matcher(reply);
            while (ids.find()) {
                service.commandResults(9L, "ID=" + ids.group(1) + "&Return=" + result + "&CMD=DATA");
            }
        }
        return sent.toString();
    }

    private void pay() {
        Member member = new Member();
        member.setId(42L);
        MemberSubscription subscription = new MemberSubscription();
        subscription.setMember(member);
        subscription.setCurrentPeriodEnd(LocalDate.now().plusMonths(1));
        subscriptions.add(subscription);
    }

    @Test
    void blocksOnlyAfterACopyArrivesAndRestoresOnPayment() {
        String query = round(0, USER, FINGER);
        assertTrue(query.contains("DATA QUERY USERINFO PIN=42"));
        assertFalse(query.contains("DELETE"));
        assertFalse(fingers.get(0).getData().contains("SECRETFP"), "stored encrypted");

        assertTrue(round(0).contains("DATA DELETE USERINFO PIN=42"));
        assertEquals(State.BLOCKED, users.get(0).getState());

        pay();
        String restore = round(0);
        assertTrue(restore.contains("DATA UPDATE USERINFO PIN=42\tName=A"));
        assertTrue(restore.contains("DATA UPDATE FINGERTMP PIN=42\tFID=6"));
        assertTrue(restore.contains("TMP=SECRETFP"));
        round(0);
        assertTrue(users.isEmpty());
        assertTrue(fingers.isEmpty(), "copy discarded once they are back");
    }

    @Test
    void keepsADisabledLoginOutEvenWithBlockingOffAndLetsThemBackWhenRestored() {
        device.setBlockingMode("OFF");
        pay();
        assertEquals("", round(0), "paid up and blocking off: nothing to do");

        disabledMembers.add(42L);
        assertTrue(round(0, USER, FINGER).contains("DATA QUERY USERINFO PIN=42"));
        assertTrue(round(0).contains("DATA DELETE USERINFO PIN=42"));
        assertEquals(State.BLOCKED, users.get(0).getState());

        disabledMembers.clear();
        assertTrue(round(0).contains("DATA UPDATE FINGERTMP PIN=42\tFID=6"));
        round(0);
        assertTrue(users.isEmpty());
    }

    @Test
    void neverRemovesSomeoneWithoutAFingerprintCopy() {
        round(0, USER);
        assertFalse(round(0).contains("DELETE"));
        assertEquals(State.SKIPPED, users.get(0).getState());
    }

    @Test
    void neverRemovesADeviceAdmin() {
        round(0, USER.replace("Pri=0", "Pri=14"), FINGER);
        assertFalse(round(0).contains("DELETE"));
        assertEquals(State.SKIPPED, users.get(0).getState());
    }

    @Test
    void keepsTheCopyWhenRestoringFails() {
        round(0, USER, FINGER);
        round(0);
        pay();
        round(-1);
        service.reconcile(device);
        assertFalse(fingers.isEmpty());
        assertNotEquals(State.SKIPPED, users.get(0).getState());
    }

    @Test
    void enrollmentIsSentOnceAndReportsTheResult() {
        device.setBlockingMode(null);
        device.setLastSeenAt(LocalDateTime.now());
        var started = service.enroll(1L, 9L, new EnrollmentRequest(42L, 6));
        assertEquals("WAITING", started.state());

        String sent = service.commandsFor(9L);
        assertTrue(sent.contains("DATA UPDATE USERINFO PIN=42\tName=Asha K"));
        assertTrue(sent.contains("ENROLL_FP PIN=42\tFID=6"));
        assertEquals("OK", service.commandsFor(9L), "not prompted twice");
        assertEquals("ON_DEVICE", service.enrollmentStatus(1L, 9L, started.id()).state());

        service.commandResults(9L, "ID=" + started.id() + "&Return=-4&CMD=ENROLL_FP");
        assertEquals("FAILED", service.enrollmentStatus(1L, 9L, started.id()).state());
    }

    @Test
    void deletesFingerprintsOnce() {
        device.setLastSeenAt(LocalDateTime.now());
        var started = service.deleteFingerprints(1L, 9L, 42L);
        assertTrue(service.commandsFor(9L).contains("DATA DELETE FINGERTMP PIN=42"));
        service.commandResults(9L, "ID=" + started.id() + "&Return=0&CMD=DATA");
        assertEquals("DONE", service.enrollmentStatus(1L, 9L, started.id()).state());
    }

    @Test
    void showsWhichFingersTheDeviceHolds() {
        device.setBlockingMode(null);
        device.setLastSeenAt(LocalDateTime.now());
        EnrolledFinger gone = new EnrolledFinger();
        gone.setFingerId(3);
        gone.setSeenAt(LocalDateTime.now().minusDays(1));
        enrolled.add(gone);

        assertTrue(service.checkFingers(1L, 9L, 42L).checking());
        String reply = service.commandsFor(9L);
        assertTrue(reply.contains("DATA QUERY FINGERTMP PIN=42"));
        service.receiveUserData(9L, FINGER + "\n" + FINGER.replace("FID=6", "FID=5"));
        var id = Pattern.compile("C:(\\d+):").matcher(reply);
        assertTrue(id.find());
        service.commandResults(9L, "ID=" + id.group(1) + "&Return=0&CMD=DATA");

        var fingersNow = service.enrolledFingers(1L, 9L, 42L);
        assertEquals(List.of(5, 6), fingersNow.fingerIds());
        assertFalse(fingersNow.checking());
        assertNotNull(fingersNow.checkedAt());
        // Only finger numbers are kept, never the template.
        assertTrue(fingers.isEmpty());
    }

    @Test
    void refusesToEnrollSomeoneBlockingWouldRemove() {
        device.setLastSeenAt(LocalDateTime.now());
        assertThrows(BadRequestException.class, () -> service.enroll(1L, 9L, new EnrollmentRequest(42L, 6)));
    }

    @Test
    void leavesMembersAloneWhenOffOrPaid() {
        device.setBlockingMode(null);
        assertEquals("", round(0));
        device.setBlockingMode("ALL");
        pay();
        assertEquals("", round(0));
    }
}
