
package com.example.GATEPath.Service;

import com.example.GATEPath.Entity.MockTest;
import com.example.GATEPath.Entity.MockTestAttempt;
import com.example.GATEPath.Entity.MockTestAttemptQuestion;
import com.example.GATEPath.Entity.MockTestQuestionPool;
import com.example.GATEPath.Entity.Question;
import com.example.GATEPath.Entity.User;

import com.example.GATEPath.Repository.MockTestRepository;
import com.example.GATEPath.Repository.MockTestQuestionPoolRepository;
import com.example.GATEPath.Repository.MockTestAttemptRepository;
import com.example.GATEPath.Repository.MockTestAttemptQuestionRepository;
import com.example.GATEPath.Repository.QuestionRepository;
import com.example.GATEPath.Repository.UserRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class MockTestService {

    private static final int GENERAL_APTITUDE_QUESTIONS = 10;
    private static final int CORE_CSE_QUESTIONS = 55;

    private final MockTestRepository mockTestRepository;
    private final MockTestQuestionPoolRepository questionPoolRepository;
    private final MockTestAttemptRepository attemptRepository;
    private final MockTestAttemptQuestionRepository attemptQuestionRepository;
    private final QuestionRepository questionRepository;
    private final UserRepository userRepository;

    public MockTestService(
            MockTestRepository mockTestRepository,
            MockTestQuestionPoolRepository questionPoolRepository,
            MockTestAttemptRepository attemptRepository,
            MockTestAttemptQuestionRepository attemptQuestionRepository,
            QuestionRepository questionRepository,
            UserRepository userRepository
    ) {
        this.mockTestRepository = mockTestRepository;
        this.questionPoolRepository = questionPoolRepository;
        this.attemptRepository = attemptRepository;
        this.attemptQuestionRepository = attemptQuestionRepository;
        this.questionRepository = questionRepository;
        this.userRepository = userRepository;
    }

    // ---------------------------------------------------------
    // START OR RESUME MOCK TEST
    // ---------------------------------------------------------

    @Transactional
    public MockTestAttempt startOrResumeMockTest(
            Long mockTestId,
            String userEmail
    ) {

        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() ->
                        new IllegalArgumentException("User not found."));

        MockTest mockTest = mockTestRepository.findById(mockTestId)
                .filter(test -> Boolean.TRUE.equals(test.getActive()))
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Mock test not found or inactive."
                        ));

        Optional<MockTestAttempt> existingAttempt =
                attemptRepository.findByUser_IdAndMockTest_IdAndStatus(
                        user.getId(),
                        mockTestId,
                        "IN_PROGRESS"
                );

        if (existingAttempt.isPresent()) {

            MockTestAttempt attempt = existingAttempt.get();

            if (attempt.getExpiresAt() != null
                    && attempt.getExpiresAt().isAfter(LocalDateTime.now())) {
                return attempt;
            }

            submitAttemptInternal(attempt, true);
        }

        long previousAttempts =
                attemptRepository.countByUser_IdAndMockTest_Id(
                        user.getId(),
                        mockTestId
                );

        if (previousAttempts >= mockTest.getMaxAttempts()) {
            throw new IllegalStateException(
                    "You have used all attempts for this mock test."
            );
        }

        initializeQuestionPool(mockTest);

        List<MockTestQuestionPool> generalPool =
                questionPoolRepository
                        .findByMockTest_IdAndSectionAndActiveTrue(
                                mockTestId,
                                "GENERAL_APTITUDE"
                        );

        List<MockTestQuestionPool> corePool =
                questionPoolRepository
                        .findByMockTest_IdAndSectionAndActiveTrue(
                                mockTestId,
                                "CORE_CSE"
                        );

        List<MockTestQuestionPool> eligibleGeneral =
                findExistingQuestions(generalPool);

        List<MockTestQuestionPool> eligibleCore =
                findExistingQuestions(corePool);

        if (eligibleGeneral.size() < GENERAL_APTITUDE_QUESTIONS
                || eligibleCore.size() < CORE_CSE_QUESTIONS) {
            throw new IllegalStateException(
                    "Insufficient eligible questions. "
                    + "Required: 10 General Aptitude and 55 Core CSE."
            );
        }

        Collections.shuffle(eligibleGeneral);
        Collections.shuffle(eligibleCore);

        List<MockTestQuestionPool> selectedQuestions =
                new ArrayList<>();

        selectedQuestions.addAll(
                eligibleGeneral.subList(0, GENERAL_APTITUDE_QUESTIONS)
        );

        selectedQuestions.addAll(
                eligibleCore.subList(0, CORE_CSE_QUESTIONS)
        );

        MockTestAttempt attempt = new MockTestAttempt();

        attempt.setUser(user);
        attempt.setMockTest(mockTest);
        attempt.setAttemptNumber((int) previousAttempts + 1);
        attempt.setStatus("IN_PROGRESS");

        attempt.setExpiresAt(
                LocalDateTime.now().plusMinutes(
                        mockTest.getDurationMinutes()
                )
        );

        attempt = attemptRepository.save(attempt);

        int order = 1;

        for (MockTestQuestionPool poolItem : selectedQuestions) {

            MockTestAttemptQuestion attemptQuestion =
                    new MockTestAttemptQuestion();

            attemptQuestion.setAttempt(attempt);
            attemptQuestion.setQuestionId(poolItem.getQuestionId());
            attemptQuestion.setQuestionOrder(order++);
            attemptQuestion.setMarks(poolItem.getMarks());
            attemptQuestion.setNegativeMarks(
                    poolItem.getNegativeMarks()
            );
            attemptQuestion.setMarkedForReview(false);
            attemptQuestion.setVisited(false);

            attemptQuestionRepository.save(attemptQuestion);
        }

        return attempt;
    }

    // ---------------------------------------------------------
    // SAVE ANSWER
    // ---------------------------------------------------------

    @Transactional
    public void saveAnswer(
            Long attemptId,
            Integer questionOrder,
            String answer,
            String userEmail
    ) {

        MockTestAttempt attempt =
                getOwnedAttempt(attemptId, userEmail);

        ensureAttemptActive(attempt);

        MockTestAttemptQuestion attemptQuestion =
                getAttemptQuestion(attemptId, questionOrder);

        String questionId = attemptQuestion.getQuestionId();

        Question question = questionRepository.findById(questionId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Question not found."));

        String type = question.getQuestionType()
                .trim()
                .toUpperCase(Locale.ROOT);

        String normalizedAnswer = normalizeAnswer(answer, type, question);

        attemptQuestion.setSelectedAnswer(normalizedAnswer);
        attemptQuestion.setVisited(true);

        attemptQuestionRepository.save(attemptQuestion);
    }

    // ---------------------------------------------------------
    // MARK QUESTION AS VISITED
    // ---------------------------------------------------------

    @Transactional
    public void markQuestionVisited(
            Long attemptId,
            Integer questionOrder,
            String userEmail
    ) {

        MockTestAttempt attempt =
                getOwnedAttempt(attemptId, userEmail);

        ensureAttemptActive(attempt);

        MockTestAttemptQuestion attemptQuestion =
                getAttemptQuestion(attemptId, questionOrder);

        attemptQuestion.setVisited(true);

        attemptQuestionRepository.save(attemptQuestion);
    }

    // ---------------------------------------------------------
    // TOGGLE MARK FOR REVIEW
    // ---------------------------------------------------------

    @Transactional
    public void toggleReview(
            Long attemptId,
            Integer questionOrder,
            boolean marked,
            String userEmail
    ) {

        MockTestAttempt attempt =
                getOwnedAttempt(attemptId, userEmail);

        ensureAttemptActive(attempt);

        MockTestAttemptQuestion attemptQuestion =
                getAttemptQuestion(attemptId, questionOrder);

        attemptQuestion.setMarkedForReview(marked);

        attemptQuestionRepository.save(attemptQuestion);
    }

    // ---------------------------------------------------------
    // GET REMAINING TIME
    // ---------------------------------------------------------

    @Transactional
    public long getRemainingSeconds(
            Long attemptId,
            String userEmail
    ) {

        MockTestAttempt attempt =
                getOwnedAttempt(attemptId, userEmail);

        if (!"IN_PROGRESS".equals(attempt.getStatus())) {
            return 0;
        }

        if (attempt.getExpiresAt() == null) {
            return 0;
        }

        long remaining = Duration.between(
                LocalDateTime.now(),
                attempt.getExpiresAt()
        ).getSeconds();

        if (remaining <= 0) {
            submitAttemptInternal(attempt, true);
            return 0;
        }

        return remaining;
    }

    // ---------------------------------------------------------
    // SUBMIT MOCK TEST
    // ---------------------------------------------------------

    @Transactional
    public MockTestResult submitAttempt(
            Long attemptId,
            String userEmail
    ) {

        MockTestAttempt attempt =
                getOwnedAttempt(attemptId, userEmail);

        if ("IN_PROGRESS".equals(attempt.getStatus())) {

            boolean timeExpired =
                    attempt.getExpiresAt() == null
                    || !attempt.getExpiresAt().isAfter(LocalDateTime.now());

            submitAttemptInternal(attempt, timeExpired);
        }

        return createResult(attempt);
    }

    // ---------------------------------------------------------
    // INTERNAL SUBMISSION AND EVALUATION
    // ---------------------------------------------------------

    private void submitAttemptInternal(
            MockTestAttempt attempt,
            boolean timeExpired
    ) {

        if (!"IN_PROGRESS".equals(attempt.getStatus())) {
            return;
        }

        List<MockTestAttemptQuestion> attemptQuestions =
                attemptQuestionRepository
                        .findByAttempt_IdOrderByQuestionOrderAsc(
                                attempt.getId()
                        );

        double totalScore = 0.0;
        int correctCount = 0;
        int incorrectCount = 0;
        int unansweredCount = 0;

        for (MockTestAttemptQuestion attemptQuestion : attemptQuestions) {

            String selectedAnswer = attemptQuestion.getSelectedAnswer();

            if (selectedAnswer == null || selectedAnswer.isBlank()) {
                unansweredCount++;
                continue;
            }

            Question question = questionRepository
                    .findById(attemptQuestion.getQuestionId())
                    .orElseThrow(() ->
                            new IllegalStateException(
                                    "Question not found: "
                                    + attemptQuestion.getQuestionId()
                            ));

            boolean correct = evaluateAnswer(
                    question,
                    selectedAnswer
            );

            if (correct) {

                correctCount++;

                totalScore += attemptQuestion.getMarks();

            } else {

                incorrectCount++;

                String type = question.getQuestionType()
                        .trim()
                        .toUpperCase(Locale.ROOT);

                // Negative marking applies only to MCQ.
                if ("MCQ".equals(type)) {
                    totalScore -= attemptQuestion.getNegativeMarks();
                }
            }
        }

        attempt.setScore(totalScore);
        attempt.setCorrectCount(correctCount);
        attempt.setIncorrectCount(incorrectCount);
        attempt.setUnansweredCount(unansweredCount);

        // Both manual and timer-based submission are finalized.
        attempt.setStatus("SUBMITTED");
        attempt.setSubmittedAt(LocalDateTime.now());

        attemptRepository.save(attempt);
    }

    // ---------------------------------------------------------
    // ANSWER EVALUATION
    // ---------------------------------------------------------

    private boolean evaluateAnswer(
            Question question,
            String selectedAnswer
    ) {

        String type = question.getQuestionType()
                .trim()
                .toUpperCase(Locale.ROOT);

        String correctAnswer = question.getCorrectAnswer();

        if (correctAnswer == null || correctAnswer.isBlank()) {
            return false;
        }

        switch (type) {

            case "MCQ":
                return normalizeOptions(selectedAnswer)
                        .equals(normalizeOptions(correctAnswer));

            case "MSQ":
                return normalizeOptions(selectedAnswer)
                        .equals(normalizeOptions(correctAnswer));

            case "NAT":
                return evaluateNumericalAnswer(question, selectedAnswer);

            default:
                return false;
        }
    }

    private boolean evaluateNumericalAnswer(
            Question question,
            String selectedAnswer
    ) {

        try {

            BigDecimal selected = new BigDecimal(
                    selectedAnswer.trim()
            );

            BigDecimal minimum = question.getNatMin();
            BigDecimal maximum = question.getNatMax();

            if (minimum != null && maximum != null) {

                return selected.compareTo(minimum) >= 0
                        && selected.compareTo(maximum) <= 0;
            }

            String correctAnswer = question.getCorrectAnswer();

            if (correctAnswer == null || correctAnswer.isBlank()) {
                return false;
            }

            BigDecimal correct = new BigDecimal(
                    correctAnswer.trim()
            );

            return selected.compareTo(correct) == 0;

        } catch (NumberFormatException exception) {
            return false;
        }
    }

    // ---------------------------------------------------------
    // NORMALIZE AND VALIDATE ANSWERS
    // ---------------------------------------------------------

    private String normalizeAnswer(
            String answer,
            String type,
            Question question
    ) {

        if (answer == null || answer.isBlank()) {
            return null;
        }

        if ("NAT".equals(type)) {

            try {
                BigDecimal value = new BigDecimal(answer.trim());

                return value.stripTrailingZeros().toPlainString();

            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException(
                        "Enter a valid numerical answer."
                );
            }
        }

        if (!"MCQ".equals(type) && !"MSQ".equals(type)) {
            throw new IllegalArgumentException(
                    "Unsupported question type: " + type
            );
        }

        String normalized = normalizeOptions(answer);

        if (normalized.isEmpty()) {
            return null;
        }

        if ("MCQ".equals(type) && normalized.length() != 1) {
            throw new IllegalArgumentException(
                    "MCQ allows only one option."
            );
        }

        for (char option : normalized.toCharArray()) {

            String optionText = switch (option) {
                case 'A' -> question.getOptionA();
                case 'B' -> question.getOptionB();
                case 'C' -> question.getOptionC();
                case 'D' -> question.getOptionD();
                default -> null;
            };

            if (optionText == null || optionText.isBlank()) {
                throw new IllegalArgumentException(
                        "Invalid option selected."
                );
            }
        }

        return String.join(
                ",",
                normalized.split("")
        );
    }

    private String normalizeOptions(String answer) {

        if (answer == null) {
            return "";
        }

        String normalized = answer
                .toUpperCase(Locale.ROOT)
                .replaceAll("[^A-D]", "");

        return normalized.chars()
                .distinct()
                .sorted()
                .collect(
                        StringBuilder::new,
                        StringBuilder::appendCodePoint,
                        StringBuilder::append
                )
                .toString();
    }

    // ---------------------------------------------------------
    // RESULT OBJECT
    // ---------------------------------------------------------

    private MockTestResult createResult(MockTestAttempt attempt) {

        return new MockTestResult(
                attempt.getId(),
                attempt.getStatus(),
                attempt.getScore(),
                attempt.getCorrectCount(),
                attempt.getIncorrectCount(),
                attempt.getUnansweredCount()
        );
    }

    public static class MockTestResult {

        private final Long attemptId;
        private final String status;
        private final double score;
        private final int correctCount;
        private final int incorrectCount;
        private final int unansweredCount;

        public MockTestResult(
                Long attemptId,
                String status,
                double score,
                int correctCount,
                int incorrectCount,
                int unansweredCount
        ) {
            this.attemptId = attemptId;
            this.status = status;
            this.score = score;
            this.correctCount = correctCount;
            this.incorrectCount = incorrectCount;
            this.unansweredCount = unansweredCount;
        }

        public Long getAttemptId() {
            return attemptId;
        }

        public String getStatus() {
            return status;
        }

        public double getScore() {
            return score;
        }

        public int getCorrectCount() {
            return correctCount;
        }

        public int getIncorrectCount() {
            return incorrectCount;
        }

        public int getUnansweredCount() {
            return unansweredCount;
        }
    }

    // ---------------------------------------------------------
    // ATTEMPT VALIDATION HELPERS
    // ---------------------------------------------------------

    private MockTestAttempt getOwnedAttempt(
            Long attemptId,
            String userEmail
    ) {

        MockTestAttempt attempt = attemptRepository.findById(attemptId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Attempt not found."));

        if (!attempt.getUser().getEmail().equalsIgnoreCase(userEmail)) {
            throw new SecurityException(
                    "You are not authorized to access this attempt."
            );
        }

        return attempt;
    }

    private MockTestAttemptQuestion getAttemptQuestion(
            Long attemptId,
            Integer questionOrder
    ) {

        return attemptQuestionRepository
                .findByAttempt_IdAndQuestionOrder(
                        attemptId,
                        questionOrder
                )
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Question does not belong to this attempt."
                        ));
    }

    private void ensureAttemptActive(MockTestAttempt attempt) {

        if (!"IN_PROGRESS".equals(attempt.getStatus())) {
            throw new IllegalStateException(
                    "This mock test has already been submitted."
            );
        }

        if (attempt.getExpiresAt() == null
                || !attempt.getExpiresAt().isAfter(LocalDateTime.now())) {

            submitAttemptInternal(attempt, true);

            throw new IllegalStateException(
                    "Mock test time has expired. Your answers have been submitted."
            );
        }
    }

    // ---------------------------------------------------------
    // QUESTION POOL INITIALIZATION
    // ---------------------------------------------------------

    private void initializeQuestionPool(MockTest mockTest) {

        Long mockTestId = mockTest.getId();

        List<MockTestQuestionPool> existingPool =
                questionPoolRepository.findByMockTest_Id(mockTestId);

        Set<String> existingIds = existingPool.stream()
                .map(MockTestQuestionPool::getQuestionId)
                .collect(Collectors.toSet());

        long generalCount = existingPool.stream()
                .filter(p -> "GENERAL_APTITUDE".equals(p.getSection()))
                .filter(p -> Boolean.TRUE.equals(p.getActive()))
                .map(MockTestQuestionPool::getQuestionId)
                .distinct()
                .count();

        long coreCount = existingPool.stream()
                .filter(p -> "CORE_CSE".equals(p.getSection()))
                .filter(p -> Boolean.TRUE.equals(p.getActive()))
                .map(MockTestQuestionPool::getQuestionId)
                .distinct()
                .count();

        List<Question> allQuestions = questionRepository.findAll();

        List<Question> generalQuestions = allQuestions.stream()
                .filter(q -> "General Aptitude".equalsIgnoreCase(q.getSubject()))
                .filter(q -> !existingIds.contains(q.getQuestionId()))
                .collect(Collectors.toCollection(ArrayList::new));

        List<Question> coreQuestions = allQuestions.stream()
                .filter(q -> !"General Aptitude".equalsIgnoreCase(q.getSubject()))
                .filter(q -> !existingIds.contains(q.getQuestionId()))
                .collect(Collectors.toCollection(ArrayList::new));

        int generalNeeded = Math.max(
                0, GENERAL_APTITUDE_QUESTIONS - (int) generalCount
        );

        int coreNeeded = Math.max(
                0, CORE_CSE_QUESTIONS - (int) coreCount
        );

        if (generalQuestions.size() < generalNeeded
                || coreQuestions.size() < coreNeeded) {
            throw new IllegalStateException(
                    "Not enough questions available in question bank."
            );
        }

        Collections.shuffle(generalQuestions);
        Collections.shuffle(coreQuestions);

        List<MockTestQuestionPool> newItems = new ArrayList<>();

        addQuestions(
                newItems,
                generalQuestions.subList(0, generalNeeded),
                mockTest,
                "GENERAL_APTITUDE",
                1.0,
                0.33
        );

        addQuestions(
                newItems,
                coreQuestions.subList(0, coreNeeded),
                mockTest,
                "CORE_CSE",
                2.0,
                0.66
        );

        if (!newItems.isEmpty()) {
            questionPoolRepository.saveAll(newItems);
        }
    }

    private void addQuestions(
            List<MockTestQuestionPool> poolItems,
            List<Question> questions,
            MockTest mockTest,
            String section,
            double marks,
            double negativeMarks
    ) {

        for (Question question : questions) {

            MockTestQuestionPool item = new MockTestQuestionPool();

            item.setMockTest(mockTest);
            item.setQuestionId(question.getQuestionId());
            item.setSection(section);
            item.setMarks(marks);
            item.setNegativeMarks(negativeMarks);
            item.setActive(true);

            poolItems.add(item);
        }
    }

    private List<MockTestQuestionPool> findExistingQuestions(
            List<MockTestQuestionPool> pool
    ) {

        if (pool.isEmpty()) {
            return new ArrayList<>();
        }

        List<String> questionIds = pool.stream()
                .map(MockTestQuestionPool::getQuestionId)
                .distinct()
                .toList();

        Set<String> existingIds = questionRepository
                .findAllById(questionIds)
                .stream()
                .map(Question::getQuestionId)
                .collect(Collectors.toSet());

        return pool.stream()
                .filter(item -> Boolean.TRUE.equals(item.getActive()))
                .filter(item -> existingIds.contains(item.getQuestionId()))
                .collect(Collectors.toMap(
                        MockTestQuestionPool::getQuestionId,
                        item -> item,
                        (first, duplicate) -> first
                ))
                .values()
                .stream()
                .collect(Collectors.toCollection(ArrayList::new));
    }
}
