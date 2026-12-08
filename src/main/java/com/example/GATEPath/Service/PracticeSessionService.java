
package com.example.GATEPath.Service;

import com.example.GATEPath.Entity.PracticeSession;
import com.example.GATEPath.Entity.PracticeSessionQuestion;
import com.example.GATEPath.Entity.Question;
import com.example.GATEPath.Entity.User;

import com.example.GATEPath.Repository.PracticeSessionRepository;
import com.example.GATEPath.Repository.PracticeSessionQuestionRepository;
import com.example.GATEPath.Repository.QuestionRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class PracticeSessionService {

    private static final int MAX_PRACTICE_ATTEMPTS = 5;
    private static final int QUESTION_LIMIT = 20;

    private final PracticeSessionRepository sessionRepository;
    private final PracticeSessionQuestionRepository sessionQuestionRepository;
    private final QuestionRepository questionRepository;
    private final QuestionService questionService;

    public PracticeSessionService(
            PracticeSessionRepository sessionRepository,
            PracticeSessionQuestionRepository sessionQuestionRepository,
            QuestionRepository questionRepository,
            QuestionService questionService) {

        this.sessionRepository = sessionRepository;
        this.sessionQuestionRepository = sessionQuestionRepository;
        this.questionRepository = questionRepository;
        this.questionService = questionService;
    }

    /**
     * Resume an existing session or create a new practice session.
     */
    @Transactional
    public PracticeSession startOrResumeSession(User user, String subject) {

        if (user == null || user.getId() == null) {
            throw new IllegalArgumentException("Valid user is required.");
        }

        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException("Subject is required.");
        }

        // First check whether an incomplete session already exists.
        var existingSession =
                sessionRepository
                        .findFirstByUser_IdAndSubjectIgnoreCaseAndStatusOrderByStartedAtDesc(
                                user.getId(),
                                subject,
                                PracticeSession.IN_PROGRESS
                        );

        if (existingSession.isPresent()) {
            return existingSession.get();
        }

        // Count only completed attempts.
        long completedAttempts =
                sessionRepository.countByUser_IdAndSubjectIgnoreCaseAndStatus(
                        user.getId(),
                        subject,
                        PracticeSession.COMPLETED
                );

        if (completedAttempts >= MAX_PRACTICE_ATTEMPTS) {
            throw new IllegalStateException(
                    "You have completed all 5 practice attempts for this subject."
            );
        }

        // Create a new session.
        PracticeSession session = new PracticeSession();
        session.setUser(user);
        session.setSubject(subject);
        session.setStatus(PracticeSession.IN_PROGRESS);

        session = sessionRepository.save(session);

        // Reuse existing no-repeat question assignment logic.
        List<Question> questions =
                questionService.getPracticeQuestionsForUser(
                        user.getId(),
                        subject,
                        "ALL",
                        "ALL",
                        QUESTION_LIMIT
                );

        if (questions == null || questions.isEmpty()) {
            throw new IllegalStateException(
                    "No questions are available for this subject."
            );
        }

        // Save question IDs and their order for this session.
        List<PracticeSessionQuestion> sessionQuestions = new ArrayList<>();

        for (int i = 0; i < questions.size(); i++) {

            PracticeSessionQuestion sessionQuestion =
                    new PracticeSessionQuestion();

            sessionQuestion.setSession(session);
            sessionQuestion.setQuestionId(
                    questions.get(i).getQuestionId()
            );
            sessionQuestion.setQuestionOrder(i + 1);
            sessionQuestion.setChecked(false);

            sessionQuestions.add(sessionQuestion);
        }

        sessionQuestionRepository.saveAll(sessionQuestions);

        session.setTotalQuestions(questions.size());

        return sessionRepository.save(session);
    }

    /**
     * Retrieve the questions of a session in their saved order.
     */
    @Transactional(readOnly = true)
    public List<Question> getSessionQuestions(Long sessionId) {

        List<PracticeSessionQuestion> sessionQuestions =
                sessionQuestionRepository
                        .findBySession_IdOrderByQuestionOrderAsc(sessionId);

        if (sessionQuestions.isEmpty()) {
            return new ArrayList<>();
        }

        List<String> questionIds = sessionQuestions.stream()
                .map(PracticeSessionQuestion::getQuestionId)
                .toList();

        Iterable<Question> foundQuestions =
                questionRepository.findAllById(questionIds);

        Map<String, Question> questionMap = new HashMap<>();

        for (Question question : foundQuestions) {
            questionMap.put(question.getQuestionId(), question);
        }

        // Preserve the original session question order.
        List<Question> orderedQuestions = new ArrayList<>();

        for (String questionId : questionIds) {
            Question question = questionMap.get(questionId);

            if (question != null) {
                orderedQuestions.add(question);
            }
        }

        return orderedQuestions;
    }

    /**
     * Get the number of completed attempts for a subject.
     */
    @Transactional(readOnly = true)
    public long getCompletedAttempts(Long userId, String subject) {

        return sessionRepository.countByUser_IdAndSubjectIgnoreCaseAndStatus(
                userId,
                subject,
                PracticeSession.COMPLETED
        );
    }
}
