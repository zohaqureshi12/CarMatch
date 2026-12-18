package com.carmatch.repository;

import com.carmatch.entity.User;
import com.carmatch.enums.Role;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);

    /** Locks the row, so simultaneous wrong codes are all counted. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.email = :email")
    Optional<User> findAndLockByEmail(String email);
    boolean existsByEmail(String email);

    boolean existsByRole(Role role);
    Page<User> findAll(Pageable pageable);
}