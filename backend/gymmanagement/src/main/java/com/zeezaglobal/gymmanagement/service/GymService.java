package com.zeezaglobal.gymmanagement.service;

import com.zeezaglobal.gymmanagement.dto.GymRequest;
import com.zeezaglobal.gymmanagement.dto.GymResponse;
import com.zeezaglobal.gymmanagement.dto.GymSearchResult;
import com.zeezaglobal.gymmanagement.dto.StaffKind;
import com.zeezaglobal.gymmanagement.entity.Gym;
import com.zeezaglobal.gymmanagement.entity.GymPlan;
import com.zeezaglobal.gymmanagement.entity.Manager;
import com.zeezaglobal.gymmanagement.entity.Role;
import com.zeezaglobal.gymmanagement.exception.BadRequestException;
import com.zeezaglobal.gymmanagement.exception.ConflictException;
import com.zeezaglobal.gymmanagement.exception.ResourceNotFoundException;
import com.zeezaglobal.gymmanagement.repository.GymRepository;
import com.zeezaglobal.gymmanagement.security.SecurityService;
import com.zeezaglobal.gymmanagement.security.UserPrincipal;
import com.zeezaglobal.gymmanagement.util.CurrencyCodes;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class GymService {

    private final GymRepository gymRepository;
    private final GymCache gymCache;
    private final ManagerService managerService;
    private final SecurityService securityService;
    private final DoorAccessService doorAccessService;

    public List<GymResponse> findAll() {
        return gymRepository.findAll().stream()
                .map(GymResponse::fromEntity)
                .toList();
    }

    public GymResponse findById(Long id) {
        // Cached unfiltered profile; the member role's contact-hiding is applied after
        // the lookup so cached staff data never leaks across roles.
        GymResponse response = gymCache.get(id);
        UserPrincipal user = securityService.currentUser();
        if (user != null && user.getRole() == Role.MEMBER) {
            return response.withoutStaffContacts();
        }
        return response;
    }

    public List<GymSearchResult> search(String query) {
        return gymRepository.findByNameContainingIgnoreCase(query).stream()
                .filter(gym -> !Boolean.TRUE.equals(gym.getIndependent()))
                .map(GymSearchResult::fromEntity)
                .toList();
    }

    public GymResponse create(GymRequest request) {
        Gym gym = new Gym();
        applyRequest(gym, request);
        return GymResponse.fromEntity(gymRepository.save(gym));
    }

    /** Gyms the signed-in owner owns, oldest (their first gym) first. */
    public List<GymResponse> findOwnedByCurrentOwner() {
        return gymRepository.findAllByOwnerIdOrderByIdAsc(currentOwnerManagerId()).stream()
                .map(GymResponse::fromEntity)
                .toList();
    }

    /**
     * Adds another gym for the signed-in owner. The new gym starts on the FREE plan with no
     * membership plans; the owner switches to it in the dashboard and sets it up from Settings.
     */
    public GymResponse createForCurrentOwner(GymRequest request) {
        Long managerId = currentOwnerManagerId();
        String email = request.email() != null && !request.email().isBlank() ? request.email().trim() : null;
        if (email != null && gymRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("Another gym already uses the email " + email);
        }
        Gym gym = new Gym();
        applyRequest(gym, request);
        gym.setEmail(email);
        gym.setOwner(managerService.getManagerOrThrow(managerId));
        return GymResponse.fromEntity(gymRepository.save(gym));
    }

    private Long currentOwnerManagerId() {
        UserPrincipal user = securityService.currentUser();
        if (user == null || user.getRole() != Role.OWNER || user.getManagerId() == null) {
            throw new AccessDeniedException("Only a gym owner can manage their gyms.");
        }
        return user.getManagerId();
    }

    public GymResponse update(Long id, GymRequest request) {
        Gym gym = getGymOrThrow(id);
        applyRequest(gym, request);
        GymResponse response = GymResponse.fromEntity(gymRepository.save(gym));
        gymCache.evict(id);
        return response;
    }

    /**
     * Sets the gym's GymSuit plan (FREE / PREMIUM). Premium is enabled manually for now —
     * a gym upgrades by paying, and this is the switch flipped once payment is confirmed.
     * Payment integration is still to come.
     */
    public GymResponse setPlan(Long gymId, String planName) {
        final GymPlan plan;
        try {
            plan = GymPlan.valueOf(planName.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BadRequestException("Unknown plan: " + planName);
        }
        Gym gym = getGymOrThrow(gymId);
        gym.setPlan(plan);
        GymResponse response = GymResponse.fromEntity(gymRepository.save(gym));
        gymCache.evict(gymId);
        return response;
    }

    /** Sets the gym's logo URL (used by the MinIO-backed logo upload endpoint). */
    public GymResponse updateLogoUrl(Long gymId, String logoUrl) {
        Gym gym = getGymOrThrow(gymId);
        gym.setLogoUrl(logoUrl);
        GymResponse response = GymResponse.fromEntity(gymRepository.save(gym));
        gymCache.evict(gymId);
        return response;
    }

    public void delete(Long id) {
        Gym gym = getGymOrThrow(id);
        gymRepository.delete(gym);
        gymCache.evict(id);
    }

    public GymResponse setOwner(Long gymId, Long managerId) {
        Gym gym = getGymOrThrow(gymId);
        Manager manager = managerService.getManagerOrThrow(managerId);
        gym.setOwner(manager);
        GymResponse response = GymResponse.fromEntity(gymRepository.save(gym));
        gymCache.evict(gymId);
        return response;
    }

    public GymResponse addManager(Long gymId, Long managerId) {
        Gym gym = getGymOrThrow(gymId);
        Manager manager = managerService.getManagerOrThrow(managerId);
        if (!gym.getManagers().add(manager)) {
            throw new ConflictException("Manager " + managerId + " is already assigned to gym " + gymId);
        }
        GymResponse response = GymResponse.fromEntity(gymRepository.save(gym));
        gymCache.evict(gymId);
        return response;
    }

    public GymResponse removeManager(Long gymId, Long managerId) {
        Gym gym = getGymOrThrow(gymId);
        Manager manager = managerService.getManagerOrThrow(managerId);
        if (!gym.getManagers().remove(manager)) {
            throw new ResourceNotFoundException("Manager " + managerId + " is not assigned to gym " + gymId);
        }
        GymResponse response = GymResponse.fromEntity(gymRepository.save(gym));
        gymCache.evict(gymId);
        // No longer staff here, so their fingerprint stops opening this gym's door.
        doorAccessService.staffDeleted(gymId, StaffKind.MANAGER, managerId);
        return response;
    }

    public Gym getGymOrThrow(Long id) {
        return gymRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Gym not found with id: " + id));
    }

    /**
     * Throws 403 unless the gym is on the Premium plan. Gates Premium-only features
     * (bulk add, registration QR, trainers, team access) at the API level, so hiding
     * them in the dashboard is not the only protection.
     */
    public void requirePremium(Long gymId) {
        if (getGymOrThrow(gymId).effectivePlan() != GymPlan.PREMIUM) {
            throw new AccessDeniedException("This feature needs the Premium plan.");
        }
    }

    private void applyRequest(Gym gym, GymRequest request) {
        gym.setName(request.name());
        gym.setAddressLine(request.addressLine());
        gym.setCity(request.city());
        gym.setState(request.state());
        gym.setPostalCode(request.postalCode());
        gym.setCountry(request.country());
        gym.setPhone(request.phone());
        gym.setEmail(request.email());
        gym.setLogoUrl(request.logoUrl());
        gym.setUpiId(request.upiId());
        if (request.joiningFee() != null) {
            gym.setJoiningFee(request.joiningFee());
            gym.setJoiningFeeCurrency(CurrencyCodes.validate(
                    request.joiningFeeCurrency() != null ? request.joiningFeeCurrency() : "INR"));
        }
    }
}
