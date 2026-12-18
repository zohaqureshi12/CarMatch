package com.carmatch.repository;

import com.carmatch.entity.User;
import com.carmatch.enums.Role;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);
    boolean existsByEmail(String email);

    boolean existsByRole(Role role);
    Page<User> findAll(Pageable pageable);
}