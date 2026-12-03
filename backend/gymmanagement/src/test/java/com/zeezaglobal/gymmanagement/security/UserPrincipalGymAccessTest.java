package com.zeezaglobal.gymmanagement.security;

import com.zeezaglobal.gymmanagement.entity.Gym;
import com.zeezaglobal.gymmanagement.entity.Role;
import com.zeezaglobal.gymmanagement.entity.User;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** An owner of several gyms may act in each of them; every other role stays bound to its one gym. */
class UserPrincipalGymAccessTest {

    private static User user(Role role, Long homeGymId) {
        User user = new User();
        user.setId(1L);
        user.setEmail("someone@example.com");
        user.setPassword("x");
        user.setRole(role);
        Gym gym = new Gym();
        gym.setId(homeGymId);
        user.setGym(gym);
        return user;
    }

    @Test
    void ownerBelongsToEveryGymTheyOwn() {
        UserPrincipal owner = new UserPrincipal(user(Role.OWNER, 10L), Set.of(10L, 20L));

        assertThat(owner.belongsToGym(10L)).isTrue();
        assertThat(owner.belongsToGym(20L)).isTrue();
        assertThat(owner.belongsToGym(30L)).isFalse();
        assertThat(owner.belongsToGym(null)).isFalse();
    }

    @Test
    void nonOwnerRolesIgnoreOwnedGymsAndStayInTheirOwnGym() {
        UserPrincipal manager = new UserPrincipal(user(Role.MANAGER, 10L), Set.of(20L));

        assertThat(manager.belongsToGym(10L)).isTrue();
        assertThat(manager.belongsToGym(20L)).isFalse();
    }

    @Test
    void singleArgumentConstructorKeepsTheHomeGymOnly() {
        UserPrincipal owner = new UserPrincipal(user(Role.OWNER, 10L));

        assertThat(owner.belongsToGym(10L)).isTrue();
        assertThat(owner.belongsToGym(20L)).isFalse();
    }
}
