
package com.example.GATEPath.Controller;

import com.example.GATEPath.Entity.MockTest;
import com.example.GATEPath.Entity.MockTestAttempt;
import com.example.GATEPath.Entity.MockTestAttemptQuestion;
import com.example.GATEPath.Entity.Question;

import com.example.GATEPath.Repository.MockTestRepository;
import com.example.GATEPath.Repository.MockTestAttemptRepository;
import com.example.GATEPath.Repository.MockTestAttemptQuestionRepository;
import com.example.GATEPath.Repository.QuestionRepository;

import com.example.GATEPath.Service.MockTestService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/mock-tests")
public class MockTestController {

    private final MockTestRepository mockTestRepository;
    private final MockTestService mockTestService;
    private final MockTestAttemptRepository mockTestAttemptRepository;
    private final MockTestAttemptQuestionRepository attemptQuestionRepository;
    private final QuestionRepository questionRepository;

    public MockTestController(
            MockTestRepository mockTestRepository,
            MockTestService mockTestService,
            MockTestAttemptRepository mockTestAttemptRepository,
            MockTestAttemptQuestionRepository attemptQuestionRepository,
            QuestionRepository questionRepository
    ) {
        this.mockTestRepository = mockTestRepository;
        this.mockTestService = mockTestService;
        this.mockTestAttemptRepository = mockTestAttemptRepository;
        this.attemptQuestionRepository = attemptQuestionRepository;
        this.questionRepository = questionRepository;
    }

    // ---------------------------------------------------------
    // MOCK TEST LIST
    // ---------------------------------------------------------

    @GetMapping
    public String showMockTests(Model model) {

        List<MockTest> mockTests =
                mockTestRepository.findByActiveTrue();

        model.addAttribute("mockTests", mockTests);

        return "mock-tests";
    }

    // ---------------------------------------------------------
    // INSTRUCTIONS
    // ---------------------------------------------------------

    @GetMapping("/{mockTestId}/instructions")
    public String showInstructions(
            @PathVariable Long mockTestId,
            Model model
    ) {

        MockTest mockTest = mockTestRepository.findById(mockTestId)
                .filter(test -> Boolean.TRUE.equals(test.getActive()))
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Mock test not found."
                        ));

        model.addAttribute("mockTest", mockTest);

        return "instructions";
    }

    // ---------------------------------------------------------
    // START MOCK TEST
    // ---------------------------------------------------------

    @PostMapping("/{mockTestId}/start")
    public String startMockTest(
            @PathVariable Long mockTestId,
            Authentication authentication,
            RedirectAttributes redirectAttributes
    ) {

        try {

            MockTestAttempt attempt =
                    mockTestService.startOrResumeMockTest(
                            mockTestId,
                            authentication.getName()
                    );

            return "redirect:/mock-tests/attempt/" + attempt.getId();

        } catch (IllegalStateException exception) {

            redirectAttributes.addFlashAttribute(
                    "mockTestError",
                    exception.getMessage()
            );

            return "redirect:/mock-tests";
        }
    }

    // ---------------------------------------------------------
    // DISPLAY ATTEMPT
    // ---------------------------------------------------------

    @GetMapping("/attempt/{attemptId}")
    public String showAttempt(
            @PathVariable Long attemptId,
            Authentication authentication,
            Model model
    ) {

        MockTestAttempt attempt =
                mockTestAttemptRepository.findById(attemptId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Mock test attempt not found."
                                ));

        verifyOwnership(attempt, authentication.getName());

        long remainingSeconds =
                mockTestService.getRemainingSeconds(
                        attemptId,
                        authentication.getName()
                );

        if ("SUBMITTED".equalsIgnoreCase(attempt.getStatus())) {
            return "redirect:/mock-tests/attempt/"
                    + attemptId + "/result";
        }

        List<MockTestAttemptQuestion> attemptQuestions =
                attemptQuestionRepository
                        .findByAttempt_IdOrderByQuestionOrderAsc(attemptId);

        List<String> questionIds = attemptQuestions.stream()
                .map(MockTestAttemptQuestion::getQuestionId)
                .toList();

        List<Question> fetchedQuestions =
                questionRepository.findAllById(questionIds);

        Map<String, Question> questionMap =
                fetchedQuestions.stream()
                        .collect(Collectors.toMap(
                                Question::getQuestionId,
                                Function.identity(),
                                (first, second) -> first
                        ));

        List<Question> questions = questionIds.stream()
                .map(questionMap::get)
                .filter(Objects::nonNull)
                .toList();

        model.addAttribute("attempt", attempt);
        model.addAttribute("attemptId", attemptId);
        model.addAttribute("mockTest", attempt.getMockTest());
        model.addAttribute("attemptQuestions", attemptQuestions);
        model.addAttribute("questions", questions);
        model.addAttribute("remainingSeconds", remainingSeconds);

        return "mock-test-attempt";
    }

    // ---------------------------------------------------------
    // SAVE ANSWER
    // ---------------------------------------------------------

    @PostMapping("/attempt/{attemptId}/answer")
    @ResponseBody
    public ResponseEntity<?> saveAnswer(
            @PathVariable Long attemptId,
            @RequestParam Integer questionOrder,
            @RequestParam(required = false) String answer,
            Authentication authentication
    ) {

        mockTestService.saveAnswer(
                attemptId,
                questionOrder,
                answer,
                authentication.getName()
        );

        return ResponseEntity.ok(
                Map.of(
                        "success", true,
                        "message", "Answer saved successfully."
                )
        );
    }

    // ---------------------------------------------------------
    // MARK QUESTION VISITED
    // ---------------------------------------------------------

    @PostMapping("/attempt/{attemptId}/visited")
    @ResponseBody
    public ResponseEntity<?> markVisited(
            @PathVariable Long attemptId,
            @RequestParam Integer questionOrder,
            Authentication authentication
    ) {

        mockTestService.markQuestionVisited(
                attemptId,
                questionOrder,
                authentication.getName()
        );

        return ResponseEntity.ok(
                Map.of("success", true)
        );
    }

    // ---------------------------------------------------------
    // MARK / UNMARK FOR REVIEW
    // ---------------------------------------------------------

    @PostMapping("/attempt/{attemptId}/review")
    @ResponseBody
    public ResponseEntity<?> toggleReview(
            @PathVariable Long attemptId,
            @RequestParam Integer questionOrder,
            @RequestParam boolean marked,
            Authentication authentication
    ) {

        mockTestService.toggleReview(
                attemptId,
                questionOrder,
                marked,
                authentication.getName()
        );

        return ResponseEntity.ok(
                Map.of(
                        "success", true,
                        "markedForReview", marked
                )
        );
    }

    // ---------------------------------------------------------
    // GET REMAINING TIME
    // ---------------------------------------------------------

    @GetMapping("/attempt/{attemptId}/time")
    @ResponseBody
    public ResponseEntity<?> getRemainingTime(
            @PathVariable Long attemptId,
            Authentication authentication
    ) {

        long remainingSeconds =
                mockTestService.getRemainingSeconds(
                        attemptId,
                        authentication.getName()
                );

        return ResponseEntity.ok(
                Map.of(
                        "remainingSeconds", remainingSeconds,
                        "expired", remainingSeconds <= 0
                )
        );
    }

    // ---------------------------------------------------------
    // SUBMIT MOCK TEST
    // ---------------------------------------------------------

    @PostMapping("/attempt/{attemptId}/submit")
    @ResponseBody
    public ResponseEntity<?> submitAttempt(
            @PathVariable Long attemptId,
            Authentication authentication
    ) {

        MockTestService.MockTestResult result =
                mockTestService.submitAttempt(
                        attemptId,
                        authentication.getName()
                );

        return ResponseEntity.ok(result);
    }

    // ---------------------------------------------------------
    // DISPLAY MOCK TEST RESULT
    // ---------------------------------------------------------

    @GetMapping("/attempt/{attemptId}/result")
    public String showMockTestResult(
            @PathVariable Long attemptId,
            Authentication authentication,
            Model model
    ) {

        MockTestAttempt attempt =
                mockTestAttemptRepository.findById(attemptId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Mock test attempt not found."
                                ));

        verifyOwnership(attempt, authentication.getName());

        if (!"SUBMITTED".equalsIgnoreCase(attempt.getStatus())) {
            return "redirect:/mock-tests/attempt/" + attemptId;
        }

        List<MockTestAttemptQuestion> attemptQuestions =
                attemptQuestionRepository
                        .findByAttempt_IdOrderByQuestionOrderAsc(attemptId);

        List<String> questionIds = attemptQuestions.stream()
                .map(MockTestAttemptQuestion::getQuestionId)
                .toList();

        List<Question> questions =
                questionRepository.findAllById(questionIds);

        Map<String, Question> questionMap =
                questions.stream()
                        .collect(Collectors.toMap(
                                Question::getQuestionId,
                                Function.identity(),
                                (first, second) -> first
                        ));

        int correct = attempt.getCorrectCount() != null
                ? attempt.getCorrectCount() : 0;

        int incorrect = attempt.getIncorrectCount() != null
                ? attempt.getIncorrectCount() : 0;

        int unanswered = attempt.getUnansweredCount() != null
                ? attempt.getUnansweredCount() : 0;

        int totalQuestions = attemptQuestions.size();

        int evaluated = correct + incorrect;

        double accuracy = evaluated > 0
                ? (correct * 100.0) / evaluated
                : 0.0;

        model.addAttribute("attempt", attempt);
        model.addAttribute("mockTest", attempt.getMockTest());

        model.addAttribute("attemptQuestions", attemptQuestions);
        model.addAttribute("questionMap", questionMap);

        model.addAttribute("totalQuestions", totalQuestions);
        model.addAttribute("correct", correct);
        model.addAttribute("incorrect", incorrect);
        model.addAttribute("unanswered", unanswered);
        model.addAttribute("accuracy", accuracy);

        return "mock-test-result";
    }

    // ---------------------------------------------------------
    // OWNERSHIP VERIFICATION
    // ---------------------------------------------------------

    private void verifyOwnership(
            MockTestAttempt attempt,
            String email
    ) {

        if (email == null
                || attempt.getUser() == null
                || !Objects.equals(
                        attempt.getUser().getEmail(),
                        email
                )) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Mock test attempt not found."
            );
        }
    }
}
