package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.entity.BillingCycle;
import com.zeezaglobal.gymmanagement.entity.Gym;
import com.zeezaglobal.gymmanagement.entity.Member;
import com.zeezaglobal.gymmanagement.entity.MemberSubscription;
import com.zeezaglobal.gymmanagement.entity.MembershipPlan;
import com.zeezaglobal.gymmanagement.entity.SubscriptionStatus;
import com.zeezaglobal.gymmanagement.exception.BadRequestException;
import com.zeezaglobal.gymmanagement.messaging.EventPublisher;
import com.zeezaglobal.gymmanagement.repository.MemberRepository;
import com.zeezaglobal.gymmanagement.repository.MemberSubscriptionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Renewing a member's current plan after taking payment for it. */
@ExtendWith(MockitoExtension.class)
class MemberSubscriptionRenewTest {

    private static final Long GYM_ID = 1L;
    private static final Long MEMBER_ID = 2L;

    @Mock private MemberSubscriptionRepository subscriptionRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private GymService gymService;
    @Mock private MembershipPlanService membershipPlanService;
    @Mock private EventPublisher eventPublisher;
    @InjectMocks private MemberSubscriptionService service;

    private MembershipPlan plan;
    private MemberSubscription active;

    @BeforeEach
    void setUp() {
        Gym gym = new Gym();
        gym.setId(GYM_ID);
        Member member = new Member();
        member.setId(MEMBER_ID);
        plan = new MembershipPlan();
        plan.setId(3L);
        plan.setName("Monthly");
        plan.setBillingCycle(BillingCycle.MONTHLY);
        plan.setActive(true);
        active = new MemberSubscription();
        active.setGym(gym);
        active.setMember(member);
        active.setPlan(plan);
        active.setStatus(SubscriptionStatus.ACTIVE);

        lenient().when(gymService.getGymOrThrow(GYM_ID)).thenReturn(gym);
        lenient().when(memberRepository.findByIdAndGymId(MEMBER_ID, GYM_ID)).thenReturn(Optional.of(member));
        when(subscriptionRepository.findByGymIdAndMemberIdAndStatus(GYM_ID, MEMBER_ID, SubscriptionStatus.ACTIVE))
                .thenReturn(Optional.of(active));
        lenient().when(subscriptionRepository.findByGymIdAndMemberIdAndStatus(GYM_ID, MEMBER_ID, SubscriptionStatus.PENDING))
                .thenReturn(Optional.empty());
        lenient().when(subscriptionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void overduePlanRestartsFromToday() {
        active.setCurrentPeriodStart(LocalDate.now().minusMonths(3));
        active.setCurrentPeriodEnd(LocalDate.now().minusMonths(2));

        MemberSubscription renewed = service.renewActiveSubscription(GYM_ID, MEMBER_ID);

        assertThat(renewed.getCurrentPeriodStart()).isEqualTo(LocalDate.now());
        assertThat(renewed.getCurrentPeriodEnd()).isEqualTo(BillingCycle.MONTHLY.periodEnd(LocalDate.now()));
    }

    @Test
    void runningPlanContinuesFromItsEndDate() {
        LocalDate end = LocalDate.now().plusDays(5);
        active.setCurrentPeriodStart(end.minusMonths(1));
        active.setCurrentPeriodEnd(end);

        MemberSubscription renewed = service.renewActiveSubscription(GYM_ID, MEMBER_ID);

        assertThat(renewed.getCurrentPeriodStart()).isEqualTo(end);
        assertThat(renewed.getCurrentPeriodEnd()).isEqualTo(BillingCycle.MONTHLY.periodEnd(end));
    }

    @Test
    void planNoLongerOfferedIsRejected() {
        active.setCurrentPeriodEnd(LocalDate.now().minusDays(1));
        plan.setActive(false);

        assertThatThrownBy(() -> service.renewActiveSubscription(GYM_ID, MEMBER_ID))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Change plan");
        verify(subscriptionRepository, never()).save(any());
    }
}
