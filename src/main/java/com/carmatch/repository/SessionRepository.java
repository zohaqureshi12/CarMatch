package com.carmatch.repository;

import com.carmatch.entity.Session;
import com.carmatch.enums.SessionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;

public interface SessionRepository extends JpaRepository<Session, Long> {
    List<Session> findByUserId(Long userId);
    boolean existsByUserIdAndStatus(Long userId, SessionStatus status);
    Optional<Session> findByIdAndUserId(Long sessionId, Long userId);

    /** Makes simultaneous requests for the same session wait for each other. Needs a transaction. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Session s WHERE s.id = :sessionId AND s.user.id = :userId")
    Optional<Session> findAndLock(Long sessionId, Long userId);
}