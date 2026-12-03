package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.dto.MemberSubscriptionResponse;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Staff can set a member's membership expiry by hand, overriding the plan's billing-cycle date. */
@ExtendWith(MockitoExtension.class)
class MemberSubscriptionSetExpiryTest {

    private static final Long GYM_ID = 1L;
    private static final Long MEMBER_ID = 2L;

    @Mock private MemberSubscriptionRepository subscriptionRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private GymService gymService;
    @Mock private MembershipPlanService membershipPlanService;
    @Mock private EventPublisher eventPublisher;
    @InjectMocks private MemberSubscriptionService service;

    private Gym gym;
    private Member member;
    private MembershipPlan plan;

    @BeforeEach
    void setUp() {
        gym = new Gym();
        gym.setId(GYM_ID);
        member = new Member();
        member.setId(MEMBER_ID);
        member.setFirstName("Rahul");
        member.setLastName("Nair");
        plan = new MembershipPlan();
        plan.setId(3L);
        plan.setName("Premium Quarterly");
        plan.setBillingCycle(BillingCycle.QUARTERLY);

        when(gymService.getGymOrThrow(GYM_ID)).thenReturn(gym);
        when(memberRepository.findByIdAndGymId(MEMBER_ID, GYM_ID)).thenReturn(Optional.of(member));
    }

    private MemberSubscription subscription(SubscriptionStatus status, LocalDate start, LocalDate end) {
        MemberSubscription subscription = new MemberSubscription();
        subscription.setId(9L);
        subscription.setGym(gym);
        subscription.setMember(member);
        subscription.setPlan(plan);
        subscription.setStatus(status);
        subscription.setStartDate(start);
        subscription.setCurrentPeriodStart(start);
        subscription.setCurrentPeriodEnd(end);
        return subscription;
    }

    @Test
    void activePlanKeepsItsStartAndEndsOnTheChosenDate() {
        LocalDate start = LocalDate.now().minusDays(10);
        MemberSubscription active = subscription(SubscriptionStatus.ACTIVE, start, start.plusMonths(3));
        when(subscriptionRepository.findByGymIdAndMemberIdAndStatus(GYM_ID, MEMBER_ID, SubscriptionStatus.ACTIVE))
                .thenReturn(Optional.of(active));
        when(subscriptionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        LocalDate expiry = LocalDate.now().plusDays(45);
        MemberSubscriptionResponse response = service.setExpiry(GYM_ID, MEMBER_ID, expiry);

        assertThat(response.currentPeriodEnd()).isEqualTo(expiry);
        assertThat(response.currentPeriodStart()).isEqualTo(start);
        assertThat(response.status()).isEqualTo("ACTIVE");
    }

    @Test
    void planAwaitingPaymentIsActivatedUntilTheChosenDate() {
        MemberSubscription pending = subscription(SubscriptionStatus.PENDING, null, null);
        when(subscriptionRepository.findByGymIdAndMemberIdAndStatus(GYM_ID, MEMBER_ID, SubscriptionStatus.ACTIVE))
                .thenReturn(Optional.empty());
        when(subscriptionRepository.findByGymIdAndMemberIdAndStatus(GYM_ID, MEMBER_ID, SubscriptionStatus.PENDING))
                .thenReturn(Optional.of(pending));
        when(subscriptionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        LocalDate expiry = LocalDate.now().plusDays(20);
        MemberSubscriptionResponse response = service.setExpiry(GYM_ID, MEMBER_ID, expiry);

        assertThat(response.status()).isEqualTo("ACTIVE");
        assertThat(response.currentPeriodStart()).isEqualTo(LocalDate.now());
        assertThat(response.currentPeriodEnd()).isEqualTo(expiry);
    }

    @Test
    void expiryBeforeTheCurrentPeriodStartIsRejected() {
        LocalDate start = LocalDate.now().minusDays(5);
        MemberSubscription active = subscription(SubscriptionStatus.ACTIVE, start, start.plusMonths(3));
        when(subscriptionRepository.findByGymIdAndMemberIdAndStatus(GYM_ID, MEMBER_ID, SubscriptionStatus.ACTIVE))
                .thenReturn(Optional.of(active));

        assertThatThrownBy(() -> service.setExpiry(GYM_ID, MEMBER_ID, start.minusDays(1)))
                .isInstanceOf(BadRequestException.class);
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void memberWithoutAPlanMustBeAssignedOneFirst() {
        when(subscriptionRepository.findByGymIdAndMemberIdAndStatus(GYM_ID, MEMBER_ID, SubscriptionStatus.ACTIVE))
                .thenReturn(Optional.empty());
        when(subscriptionRepository.findByGymIdAndMemberIdAndStatus(GYM_ID, MEMBER_ID, SubscriptionStatus.PENDING))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.setExpiry(GYM_ID, MEMBER_ID, LocalDate.now().plusDays(30)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("assign a plan");
    }
}
