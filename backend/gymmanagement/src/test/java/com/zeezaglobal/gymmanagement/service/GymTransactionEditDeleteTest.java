package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.dto.TransactionRequest;
import com.zeezaglobal.gymmanagement.dto.TransactionResponse;
import com.zeezaglobal.gymmanagement.entity.Gym;
import com.zeezaglobal.gymmanagement.entity.GymTransaction;
import com.zeezaglobal.gymmanagement.entity.PaymentMethod;
import com.zeezaglobal.gymmanagement.entity.Trainer;
import com.zeezaglobal.gymmanagement.entity.TransactionDirection;
import com.zeezaglobal.gymmanagement.exception.ResourceNotFoundException;
import com.zeezaglobal.gymmanagement.messaging.EventPublisher;
import com.zeezaglobal.gymmanagement.repository.GymTransactionRepository;
import com.zeezaglobal.gymmanagement.repository.MemberRepository;
import com.zeezaglobal.gymmanagement.repository.TrainerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GymTransactionEditDeleteTest {

    @Mock private GymTransactionRepository transactionRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private TrainerRepository trainerRepository;
    @Mock private GymService gymService;
    @Mock private ManagerService managerService;
    @Mock private EventPublisher eventPublisher;
    @InjectMocks private GymTransactionService service;

    private final Gym gym = new Gym();
    private final LocalDateTime created = LocalDateTime.of(2026, 12, 1, 10, 0);
    private GymTransaction existing;

    @BeforeEach
    void setUp() {
        gym.setId(1L);
        when(gymService.getGymOrThrow(1L)).thenReturn(gym);
        existing = new GymTransaction();
        existing.setId(5L);
        existing.setGym(gym);
        existing.setDirection(TransactionDirection.EXPENSE);
        existing.setDescription("Plumbing");
        existing.setAmount(new BigDecimal("500"));
        existing.setCurrency("INR");
        existing.setPaymentMethod(PaymentMethod.CASH);
        existing.setOccurredOn(LocalDate.of(2026, 12, 1));
        existing.setCreatedAt(created);
    }

    private static TransactionRequest request(Long trainerId) {
        return new TransactionRequest(TransactionDirection.INCOME, "Day pass", new BigDecimal("250.50"), "INR",
                PaymentMethod.UPI, null, trainerId, null, LocalDate.of(2026, 12, 5), "fixed typo");
    }

    @Test
    void updateReplacesTheFieldsKeepsCreatedAtAndKeepsAStaffLinkSentBack() {
        Trainer trainer = new Trainer();
        trainer.setId(3L);
        when(transactionRepository.findByIdAndGymId(5L, 1L)).thenReturn(Optional.of(existing));
        when(trainerRepository.findByIdAndGymId(3L, 1L)).thenReturn(Optional.of(trainer));
        when(transactionRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        TransactionResponse response = service.update(1L, 5L, request(3L));

        assertEquals(TransactionDirection.INCOME, existing.getDirection());
        assertEquals("Day pass", existing.getDescription());
        assertEquals(0, new BigDecimal("250.50").compareTo(existing.getAmount()));
        assertEquals(LocalDate.of(2026, 12, 5), existing.getOccurredOn());
        assertSame(trainer, existing.getTrainer());
        assertEquals(created, existing.getCreatedAt());
        assertEquals(5L, response.id());
    }

    @Test
    void updateAndDeleteRefuseAnEntryFromAnotherGym() {
        when(transactionRepository.findByIdAndGymId(5L, 1L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.update(1L, 5L, request(null)));
        assertThrows(ResourceNotFoundException.class, () -> service.delete(1L, 5L));
        verify(transactionRepository, never()).save(any());
        verify(transactionRepository, never()).delete(any());
    }

    @Test
    void deleteRemovesTheEntry() {
        when(transactionRepository.findByIdAndGymId(5L, 1L)).thenReturn(Optional.of(existing));

        service.delete(1L, 5L);

        verify(transactionRepository).delete(existing);
    }
}
