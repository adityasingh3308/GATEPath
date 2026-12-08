
package com.example.GATEPath.Repository;

import com.example.GATEPath.Entity.PracticeSessionQuestion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PracticeSessionQuestionRepository
        extends JpaRepository<PracticeSessionQuestion, Long> {

    // Retrieve all questions in their original session order
    List<PracticeSessionQuestion> findBySession_IdOrderByQuestionOrderAsc(
            Long sessionId
    );

    // Find a particular question inside a session
    Optional<PracticeSessionQuestion> findBySession_IdAndQuestionId(
            Long sessionId,
            String questionId
    );

    // Count questions assigned to a session
    long countBySession_Id(Long sessionId);
}
