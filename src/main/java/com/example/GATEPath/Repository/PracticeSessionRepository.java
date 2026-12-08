
package com.example.GATEPath.Repository;

import com.example.GATEPath.Entity.PracticeSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PracticeSessionRepository
        extends JpaRepository<PracticeSession, Long> {

    // Count completed practice attempts for a user and subject
    long countByUser_IdAndSubjectIgnoreCaseAndStatus(
            Long userId,
            String subject,
            String status
    );

    // Find the user's existing incomplete session for a subject
    Optional<PracticeSession>
    findFirstByUser_IdAndSubjectIgnoreCaseAndStatusOrderByStartedAtDesc(
            Long userId,
            String subject,
            String status
    );
}
