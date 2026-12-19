package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.entity.ActivityType;
import com.zeezaglobal.gymmanagement.entity.Member;
import com.zeezaglobal.gymmanagement.entity.User;
import com.zeezaglobal.gymmanagement.exception.BadRequestException;
import com.zeezaglobal.gymmanagement.messaging.EventPublisher;
import com.zeezaglobal.gymmanagement.repository.MemberRepository;
import com.zeezaglobal.gymmanagement.repository.RefreshTokenRepository;
import com.zeezaglobal.gymmanagement.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The gym dashboard's "Delete member" disables the login and deletes nothing. */
@ExtendWith(MockitoExtension.class)
class MemberRemoveFromGymTest {

    @Mock private MemberRepository memberRepository;
    @Mock private UserRepository userRepository;
    @Mock private RefreshTokenRepository refreshTokenRepository;
    @Mock private EventPublisher eventPublisher;
    @InjectMocks private MemberService service;

    private Member member() {
        Member member = new Member();
        member.setId(9L);
        member.setFirstName("Anu");
        member.setLastName("Joseph");
        when(memberRepository.findByIdAndGymId(9L, 1L)).thenReturn(Optional.of(member));
        return member;
    }

    @Test
    void disablesTheLoginSignsThemOutAndKeepsTheMember() {
        Member member = member();
        User user = new User();
        user.setId(5L);
        user.setEnabled(true);
        user.setMember(member);
        when(userRepository.findByMemberId(9L)).thenReturn(Optional.of(user));

        service.removeFromGym(1L, 9L);

        assertFalse(user.isEnabled());
        verify(userRepository).save(user);
        verify(refreshTokenRepository).deleteAllByUserId(5L);
        verify(eventPublisher).publishActivity(eq(1L), eq(ActivityType.MEMBER_REMOVED), anyString());
        verify(memberRepository, never()).delete(any());
        verify(userRepository, never()).delete(any());
    }

    @Test
    void refusesWhenTheMemberHasNoLogin() {
        member();
        when(userRepository.findByMemberId(9L)).thenReturn(Optional.empty());

        assertThrows(BadRequestException.class, () -> service.removeFromGym(1L, 9L));
        verify(refreshTokenRepository, never()).deleteAllByUserId(anyLong());
    }
}
