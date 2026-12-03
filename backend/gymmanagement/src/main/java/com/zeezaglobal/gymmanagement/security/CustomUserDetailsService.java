package com.zeezaglobal.gymmanagement.security;

import com.zeezaglobal.gymmanagement.entity.Role;
import com.zeezaglobal.gymmanagement.entity.User;
import com.zeezaglobal.gymmanagement.repository.GymRepository;
import com.zeezaglobal.gymmanagement.repository.UserRepository;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;
    private final GymRepository gymRepository;

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        return userRepository.findByEmail(email)
                .map(user -> new UserPrincipal(user, ownedGymIds(user)))
                .orElseThrow(() -> new UsernameNotFoundException("No user found with email: " + email));
    }

    /** An owner may run several gyms; load them so access checks cover each one. */
    private Set<Long> ownedGymIds(User user) {
        if (user.getRole() != Role.OWNER || user.getManager() == null) {
            return Set.of();
        }
        return gymRepository.findIdsByOwnerId(user.getManager().getId());
    }
}
