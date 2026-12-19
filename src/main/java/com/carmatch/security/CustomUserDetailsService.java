package com.carmatch.security;

import com.carmatch.entity.User;
import com.carmatch.exception.ResourceNotFoundException;
import com.carmatch.repository.UserRepository;
import com.carmatch.util.Emails;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.*;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    @Autowired
    private UserRepository userRepository;

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        User user = userRepository.findByEmail(Emails.normalize(email))
                .orElseThrow(() -> new ResourceNotFoundException(
                        "User not found with email: " + email));

        return toUserDetails(user);
    }

    static UserDetails toUserDetails(User user) {
        return new org.springframework.security.core.userdetails.User(
                user.getEmail(),
                user.getPassword(),
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()))
        );
    }
}