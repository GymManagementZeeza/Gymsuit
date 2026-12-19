package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.dto.AdminOtpResponse;
import com.zeezaglobal.gymmanagement.entity.Gym;
import com.zeezaglobal.gymmanagement.entity.Member;
import com.zeezaglobal.gymmanagement.entity.OtpCode;
import com.zeezaglobal.gymmanagement.entity.Role;
import com.zeezaglobal.gymmanagement.entity.User;
import com.zeezaglobal.gymmanagement.repository.OtpCodeRepository;
import com.zeezaglobal.gymmanagement.repository.UserRepository;
import com.zeezaglobal.gymmanagement.security.SecurityService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminOtpServiceTest {

    private static final String ADMIN = "boss@example.com";

    @Mock private OtpCodeRepository otpCodeRepository;
    @Mock private UserRepository userRepository;
    @Mock private SecurityService securityService;
    @InjectMocks private AdminOtpService service;

    private static OtpCode otp(long id, String email, String code, Instant expiresAt, boolean consumed) {
        OtpCode o = new OtpCode();
        o.setId(id);
        o.setEmail(email);
        o.setCode(code);
        o.setExpiresAt(expiresAt);
        o.setConsumed(consumed);
        return o;
    }

    private void stubAdminEmail() {
        lenient().when(securityService.isSuperAdminEmail(anyString())).thenReturn(false);
        lenient().when(securityService.isSuperAdminEmail(eq(ADMIN))).thenReturn(true);
    }

    @Test
    void listsOnlyTheNewestCodePerEmailWithStatusAndPerson() {
        stubAdminEmail();
        Instant now = Instant.now();
        Gym gym = new Gym();
        gym.setName("Iron Temple");
        Member member = new Member();
        member.setFirstName("Anu");
        member.setLastName("Joseph");
        member.setPhone("+91 90000 00000");
        member.setGym(gym);
        User user = new User();
        user.setId(7L);
        user.setEmail("anu@example.com");
        user.setRole(Role.MEMBER);
        user.setMember(member);

        when(otpCodeRepository.findAllByExpiresAtAfterOrderByIdDesc(any())).thenReturn(List.of(
                otp(30, "anu@example.com", "111111", now.plus(4, ChronoUnit.MINUTES), false),
                otp(20, "anu@example.com", "222222", now.plus(1, ChronoUnit.MINUTES), false),
                otp(10, "new@example.com", "333333", now.minus(2, ChronoUnit.MINUTES), false)));
        when(userRepository.findAllByEmailIn(anyCollection())).thenReturn(List.of(user));

        List<AdminOtpResponse> codes = service.recentCodes(ADMIN);

        assertEquals(2, codes.size());
        AdminOtpResponse anu = codes.get(0);
        assertEquals("111111", anu.code());
        assertEquals("ACTIVE", anu.status());
        assertEquals("Anu Joseph", anu.name());
        assertEquals("+91 90000 00000", anu.phone());
        assertEquals("Iron Temple", anu.gymName());
        assertEquals("MEMBER", anu.role());

        AdminOtpResponse signup = codes.get(1);
        assertEquals("EXPIRED", signup.status());
        assertNull(signup.userId());
    }

    @Test
    void neverShowsTheSuperAdminsOwnCodes() {
        stubAdminEmail();
        Instant later = Instant.now().plus(3, ChronoUnit.MINUTES);
        User superAdmin = new User();
        superAdmin.setEmail("second-admin@example.com");
        superAdmin.setRole(Role.SUPER_ADMIN);

        when(otpCodeRepository.findAllByExpiresAtAfterOrderByIdDesc(any())).thenReturn(List.of(
                otp(3, ADMIN, "999999", later, false),
                otp(2, "second-admin@example.com", "888888", later, false),
                otp(1, "used@example.com", "777777", later, true)));
        when(userRepository.findAllByEmailIn(anyCollection())).thenReturn(List.of(superAdmin));

        List<AdminOtpResponse> codes = service.recentCodes(ADMIN);

        assertEquals(1, codes.size());
        assertEquals("used@example.com", codes.get(0).email());
        assertEquals("USED", codes.get(0).status());
        assertTrue(codes.stream().noneMatch(c -> c.code().equals("999999") || c.code().equals("888888")));
    }
}
