package com.zeezaglobal.gymmanagement.security;

import com.zeezaglobal.gymmanagement.entity.Role;
import com.zeezaglobal.gymmanagement.entity.User;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;
import java.util.Set;

public class UserPrincipal implements UserDetails {

    private final Long userId;
    private final String email;
    private final String password;
    private final Role role;
    private final Long gymId;
    private final Long trainerId;
    private final Long memberId;
    private final Long managerId;
    private final boolean enabled;
    /** Every gym an OWNER owns (their home gym included). Empty for other roles. */
    private final Set<Long> ownedGymIds;

    public UserPrincipal(User user) {
        this(user, Set.of());
    }

    public UserPrincipal(User user, Set<Long> ownedGymIds) {
        this.userId = user.getId();
        this.email = user.getEmail();
        this.password = user.getPassword();
        this.role = user.getRole();
        this.gymId = user.getGym() != null ? user.getGym().getId() : null;
        this.trainerId = user.getTrainer() != null ? user.getTrainer().getId() : null;
        this.memberId = user.getMember() != null ? user.getMember().getId() : null;
        this.managerId = user.getManager() != null ? user.getManager().getId() : null;
        this.enabled = user.isEnabled();
        this.ownedGymIds = ownedGymIds != null ? Set.copyOf(ownedGymIds) : Set.of();
    }

    public Long getUserId() {
        return userId;
    }

    public Role getRole() {
        return role;
    }

    public Long getGymId() {
        return gymId;
    }

    /**
     * True when this user works in the given gym: their own gym, or, for an OWNER,
     * any of the gyms they own. Use this instead of comparing with {@link #getGymId()}
     * so owners of several gyms can manage each of them.
     */
    public boolean belongsToGym(Long gymId) {
        if (gymId == null) {
            return false;
        }
        return gymId.equals(this.gymId) || (role == Role.OWNER && ownedGymIds.contains(gymId));
    }

    public Set<Long> getOwnedGymIds() {
        return ownedGymIds;
    }

    public Long getTrainerId() {
        return trainerId;
    }

    public Long getMemberId() {
        return memberId;
    }

    public Long getManagerId() {
        return managerId;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }
}
