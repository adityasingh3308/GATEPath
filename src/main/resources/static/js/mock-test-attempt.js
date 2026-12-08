
/* =========================================================
   GATEPath - LIVE MOCK TEST
   Complete Examination Management
   Question Navigation | Timer | Answer Management
   Review | Palette | Local Storage | Server Submission
========================================================= */

document.addEventListener("DOMContentLoaded", () => {
    "use strict";

    // -----------------------------------------------------
    // 1. ELEMENTS
    // -----------------------------------------------------

    const questions = Array.from(
        document.querySelectorAll(".attempt-question")
    );

    const paletteButtons = Array.from(
        document.querySelectorAll(".palette-question")
    );

    const totalQuestions = questions.length;

    const $ = (id) => document.getElementById(id);

    if (!totalQuestions) {
        console.warn("GATEPath: No examination questions found.");
        return;
    }

    const elements = {
        currentNumber: $("currentQuestionNumber"),
        questionType: $("questionType"),
        progressBar: $("progressBar"),

        totalQuestions: $("totalQuestions"),

        answeredCount: $("answeredCount"),
        unansweredCount: $("unansweredCount"),
        examTimer: $("examTimer"),

        paletteAnswered: $("paletteAnswered"),
        paletteUnanswered: $("paletteUnanswered"),
        paletteMarked: $("paletteMarked"),

        previousBtn: $("previousBtn"),
        nextBtn: $("nextBtn"),
        reviewBtn: $("reviewBtn"),

        submitModal: $("submitModal"),
        modalAnswered: $("modalAnswered"),
        modalUnanswered: $("modalUnanswered"),
        modalMarked: $("modalMarked"),

        confirmSubmitBtn: $("confirmSubmitBtn")
    };

    // -----------------------------------------------------
    // 2. EXAM CONFIGURATION
    // -----------------------------------------------------

    const attemptId = location.pathname.split("/").pop();

    const storageKey = `gatepath_mock_${attemptId}`;

    const csrfToken =
        document.querySelector('meta[name="_csrf"]')?.content;

    const csrfHeader =
        document.querySelector('meta[name="_csrf_header"]')?.content;

    const examState = questions.map(() => ({
        answer: null,
        visited: false,
        marked: false
    }));

    // -----------------------------------------------------
    // 3. GLOBAL STATE
    // -----------------------------------------------------

    let currentIndex = 0;

    let remainingSeconds = 180 * 60;

    let timerInterval = null;

    let isSubmitted = false;
    let isSubmitting = false;

    let isTimeExpired = false;

    // -----------------------------------------------------
    // 4. API HELPERS
    // -----------------------------------------------------

    function getCsrfHeaders() {
        const headers = {
            Accept: "application/json"
        };

        if (csrfToken && csrfHeader) {
            headers[csrfHeader] = csrfToken;
        }

        return headers;
    }

    async function postForm(url, data = {}) {
        const body = new URLSearchParams();

        Object.entries(data).forEach(([key, value]) => {
            body.append(key, value);
        });

        const response = await fetch(url, {
            method: "POST",

            headers: {
                ...getCsrfHeaders(),
                "Content-Type": "application/x-www-form-urlencoded"
            },

            body: body.toString(),

            credentials: "same-origin"
        });

        if (!response.ok) {
            const errorText = await response.text();

            throw new Error(
                errorText || `Request failed: ${response.status}`
            );
        }

        return response;
    }

    // -----------------------------------------------------
    // 5. LOCAL STORAGE
    // -----------------------------------------------------

    function saveLocalState() {
        try {
            localStorage.setItem(
                storageKey,
                JSON.stringify({
                    remainingSeconds,
                    currentIndex,
                    examState
                })
            );
        } catch (error) {
            console.warn("Unable to save exam state:", error);
        }
    }

    function restoreLocalState() {
        try {
            const stored = localStorage.getItem(storageKey);

            if (!stored) return;

            const saved = JSON.parse(stored);

            if (
                Array.isArray(saved.examState) &&
                saved.examState.length === totalQuestions
            ) {
                saved.examState.forEach((item, index) => {
                    if (!item) return;

                    examState[index].answer =
                        item.answer ?? null;

                    examState[index].visited =
                        !!item.visited;

                    examState[index].marked =
                        !!item.marked;
                });
            }

            if (Number.isFinite(saved.remainingSeconds)) {
                remainingSeconds = Math.max(
                    0,
                    saved.remainingSeconds
                );
            }

            if (Number.isInteger(saved.currentIndex)) {
                currentIndex = Math.max(
                    0,
                    Math.min(
                        totalQuestions - 1,
                        saved.currentIndex
                    )
                );
            }

        } catch (error) {
            console.warn("Unable to restore exam state:", error);
        }
    }

    // -----------------------------------------------------
    // 6. ANSWER MANAGEMENT
    // -----------------------------------------------------

    function getAnswer(index) {
        const question = questions[index];

        if (!question) return null;

        const type = question.dataset.type?.toUpperCase();

        // MCQ / MSQ
        if (type === "MCQ" || type === "MSQ") {
            const selected = Array.from(
                question.querySelectorAll(".answer-input:checked")
            ).map(input => input.value);

            if (!selected.length) return null;

            return type === "MCQ"
                ? selected[0]
                : selected;
        }

        // NAT
        if (type === "NAT") {
            const input = question.querySelector(".nat-input");

            if (!input || input.value.trim() === "") {
                return null;
            }

            const value = Number(input.value);

            return Number.isFinite(value)
                ? String(value)
                : null;
        }

        return null;
    }

    function applyAnswer(index) {
        const question = questions[index];

        if (!question) return;

        const answer = examState[index].answer;

        const type = question.dataset.type?.toUpperCase();

        if (type === "MCQ" || type === "MSQ") {
            const selectedValues = Array.isArray(answer)
                ? answer
                : answer !== null
                    ? [answer]
                    : [];

            question.querySelectorAll(".answer-input").forEach(input => {
                input.checked = selectedValues.includes(input.value);
            });
        }

        if (type === "NAT") {
            const input = question.querySelector(".nat-input");

            if (input) {
                input.value = answer ?? "";
            }
        }
    }

    function saveCurrentAnswer() {
        if (isSubmitted || isSubmitting) return;

        examState[currentIndex].answer =
            getAnswer(currentIndex);

        updateInterface();
        saveLocalState();
    }

    function clearResponse() {
        if (isSubmitted || isSubmitting) return;

        const question = questions[currentIndex];

        if (!question) return;

        question.querySelectorAll(".answer-input").forEach(input => {
            input.checked = false;
        });

        const natInput = question.querySelector(".nat-input");

        if (natInput) {
            natInput.value = "";
        }

        examState[currentIndex].answer = null;

        updateInterface();
        saveLocalState();
    }

    window.clearResponse = clearResponse;

    // -----------------------------------------------------
    // 7. QUESTION NAVIGATION
    // -----------------------------------------------------

    function showQuestion(index) {
        if (isSubmitted || isSubmitting) return;

        if (index < 0 || index >= totalQuestions) return;

        saveCurrentAnswer();

        currentIndex = index;

        questions.forEach((question, i) => {
            const isCurrent = i === index;

            question.style.display =
                isCurrent ? "block" : "none";

            question.classList.toggle(
                "active",
                isCurrent
            );
        });

        examState[index].visited = true;

        applyAnswer(index);

        updateInterface();
        saveLocalState();
    }

    window.goToQuestion = function(index) {
        showQuestion(Number(index));
    };

    window.nextQuestion = function() {
        if (currentIndex < totalQuestions - 1) {
            showQuestion(currentIndex + 1);
        }
    };

    window.previousQuestion = function() {
        if (currentIndex > 0) {
            showQuestion(currentIndex - 1);
        }
    };

    // -----------------------------------------------------
    // 8. MARK FOR REVIEW
    // -----------------------------------------------------

    window.toggleReview = function() {
        if (isSubmitted || isSubmitting) return;

        examState[currentIndex].marked =
            !examState[currentIndex].marked;

        updateInterface();
        saveLocalState();
    };

    // -----------------------------------------------------
    // 9. EXAM STATISTICS
    // -----------------------------------------------------

    function getStatistics() {
        const answered = examState.filter(
            item => item.answer !== null
        ).length;

        const marked = examState.filter(
            item => item.marked
        ).length;

        const unanswered = totalQuestions - answered;

        const visited = examState.filter(
            item => item.visited
        ).length;

        const answeredMarked = examState.filter(
            item => item.answer !== null && item.marked
        ).length;

        return {
            total: totalQuestions,
            answered,
            unanswered,
            marked,
            visited,
            answeredMarked
        };
    }

    // -----------------------------------------------------
    // 10. QUESTION PALETTE
    // -----------------------------------------------------

    function updatePalette() {
        paletteButtons.forEach((button, index) => {
            const state = examState[index];

            if (!state) return;

            button.classList.remove(
                "active",
                "answered",
                "not-answered",
                "marked",
                "answered-marked",
                "not-visited"
            );

            if (index === currentIndex) {
                button.classList.add("active");
            }

            if (state.answer !== null && state.marked) {
                button.classList.add("answered-marked");
            } else if (state.marked) {
                button.classList.add("marked");
            } else if (state.answer !== null) {
                button.classList.add("answered");
            } else if (state.visited) {
                button.classList.add("not-answered");
            } else {
                button.classList.add("not-visited");
            }
        });
    }

    // -----------------------------------------------------
    // 11. UPDATE INTERFACE
    // -----------------------------------------------------

    function updateInterface() {
        const stats = getStatistics();

        if (elements.currentNumber) {
            elements.currentNumber.textContent =
                currentIndex + 1;
        }

        if (elements.totalQuestions) {
            elements.totalQuestions.textContent =
                totalQuestions;
        }

        if (elements.answeredCount) {
            elements.answeredCount.textContent =
                stats.answered;
        }

        if (elements.unansweredCount) {
            elements.unansweredCount.textContent =
                stats.unanswered;
        }

        if (elements.paletteAnswered) {
            elements.paletteAnswered.textContent =
                stats.answered;
        }

        if (elements.paletteUnanswered) {
            elements.paletteUnanswered.textContent =
                stats.unanswered;
        }

        if (elements.paletteMarked) {
            elements.paletteMarked.textContent =
                stats.marked;
        }

        if (elements.progressBar) {
            elements.progressBar.style.width =
                `${((currentIndex + 1) / totalQuestions) * 100}%`;
        }

        const question = questions[currentIndex];

        const type = question?.dataset.type?.toUpperCase();

        if (elements.questionType) {
            elements.questionType.textContent =
                type || "MCQ";

            elements.questionType.className =
                `question-type-badge ${(type || "MCQ").toLowerCase()}`;
        }

        if (elements.previousBtn) {
            elements.previousBtn.disabled =
                currentIndex === 0;
        }

        if (elements.nextBtn) {
            elements.nextBtn.disabled =
                currentIndex === totalQuestions - 1;
        }

        if (elements.reviewBtn) {
            const marked = examState[currentIndex].marked;

            elements.reviewBtn.innerHTML = marked
                ? '<i class="bi bi-bookmark-check-fill"></i> Unmark Review'
                : '<i class="bi bi-bookmark"></i> Mark for Review';

            elements.reviewBtn.classList.toggle(
                "active",
                marked
            );
        }

        updatePalette();
    }

    // -----------------------------------------------------
    // 12. INPUT EVENTS
    // -----------------------------------------------------

    questions.forEach((question, index) => {

        question.querySelectorAll(".answer-input").forEach(input => {

            input.addEventListener("change", () => {
                if (isSubmitted || isSubmitting) return;

                if (index !== currentIndex) return;

                saveCurrentAnswer();
            });

        });

        const natInput = question.querySelector(".nat-input");

        if (natInput) {
            natInput.addEventListener("input", () => {
                if (isSubmitted || isSubmitting) return;

                if (index !== currentIndex) return;

                saveCurrentAnswer();
            });
        }

    });

    // -----------------------------------------------------
    // 13. SUBMIT MODAL
    // -----------------------------------------------------

    function updateSubmitModal() {
        const stats = getStatistics();

        if (elements.modalAnswered) {
            elements.modalAnswered.textContent =
                stats.answered;
        }

        if (elements.modalUnanswered) {
            elements.modalUnanswered.textContent =
                stats.unanswered;
        }

        if (elements.modalMarked) {
            elements.modalMarked.textContent =
                stats.marked;
        }
    }

    window.submitTest = function() {
        if (isSubmitted || isSubmitting) return;

        saveCurrentAnswer();

        updateSubmitModal();

        if (elements.submitModal) {
            elements.submitModal.style.display = "flex";
        }
    };

    window.closeSubmitModal = function() {
        if (isSubmitted || isSubmitting || isTimeExpired) return;

        if (elements.submitModal) {
            elements.submitModal.style.display = "none";
        }
    };

    // Close modal by clicking outside.
    if (elements.submitModal) {
        elements.submitModal.addEventListener("click", event => {
            if (event.target === elements.submitModal) {
                window.closeSubmitModal();
            }
        });
    }

    // -----------------------------------------------------
    // 14. SAVE ALL ANSWERS TO SERVER
    // -----------------------------------------------------

    async function saveAllAnswersToServer() {

        const requests = [];

        examState.forEach((state, index) => {

            if (state.answer === null) return;

            const answer = Array.isArray(state.answer)
                ? state.answer.join(",")
                : String(state.answer);

            requests.push(
                postForm(
                    `/mock-tests/attempt/${attemptId}/answer`,
                    {
                        questionOrder: index + 1,
                        answer: answer
                    }
                )
            );

        });

        const results = await Promise.allSettled(requests);

        const failed = results.filter(
            result => result.status === "rejected"
        );

        if (failed.length > 0) {
            throw failed[0].reason ||
                new Error("Some answers could not be saved.");
        }
    }

    // -----------------------------------------------------
    // 15. SUBMIT BUTTON STATE
    // -----------------------------------------------------

    function setSubmitButtonLoading(loading) {
        const button = elements.confirmSubmitBtn;

        if (!button) return;

        button.disabled = loading;

        button.innerHTML = loading
            ? '<span class="spinner-border spinner-border-sm" role="status"></span> Submitting...'
            : 'Confirm Submit <i class="bi bi-send-check"></i>';
    }

    // -----------------------------------------------------
    // 16. FINAL SERVER SUBMISSION
    // -----------------------------------------------------

    async function submitToServer(timeExpired = false) {

        if (isSubmitted || isSubmitting) return;

        isSubmitting = true;

        isTimeExpired = timeExpired;

        clearInterval(timerInterval);

        saveCurrentAnswer();

        setSubmitButtonLoading(true);

        // Disable examination inputs.
        document.querySelectorAll(
            ".attempt-question input, .attempt-question button"
        ).forEach(input => {
            input.disabled = true;
        });

        if (elements.submitModal) {
            elements.submitModal.style.display = "none";
        }

        try {

            // Save answers before final submission.
            try {
                await saveAllAnswersToServer();
            } catch (saveError) {

                console.error(
                    "Answer synchronization failed:",
                    saveError
                );

                if (!timeExpired) {
                    throw new Error(
                        "Some answers could not be saved. " +
                        "Please check your connection and try again."
                    );
                }
            }

            // Final submission request.
            const response = await postForm(
                `/mock-tests/attempt/${attemptId}/submit`,
                {}
            );

            const result = await response.json();

            console.log(
                "Mock test submission result:",
                result
            );

            isSubmitted = true;
            isSubmitting = false;

            localStorage.removeItem(storageKey);

            // Redirect to result page.
            window.location.href =
                `/mock-tests/attempt/${attemptId}/result`;

        } catch (error) {

            console.error(
                "Mock test submission failed:",
                error
            );

            isSubmitting = false;
            isTimeExpired = false;

            // Re-enable inputs.
            document.querySelectorAll(
                ".attempt-question input, .attempt-question button"
            ).forEach(input => {
                input.disabled = false;
            });

            setSubmitButtonLoading(false);

            // Restore confirmation modal.
            if (elements.submitModal) {
                updateSubmitModal();
                elements.submitModal.style.display = "flex";
            }

            // Resume timer if time remains.
            if (remainingSeconds > 0) {
                startTimer();
            }

            alert(
                error.message ||
                "Unable to submit your mock test. Please try again."
            );
        }
    }

    // -----------------------------------------------------
    // 17. CONFIRM SUBMIT
    // -----------------------------------------------------

    window.confirmSubmit = function() {
        if (isSubmitted || isSubmitting) return;

        submitToServer(false);
    };

    // -----------------------------------------------------
    // 18. TIMER
    // -----------------------------------------------------

    function formatTime(seconds) {

        const hours = Math.floor(seconds / 3600);

        const minutes = Math.floor(
            (seconds % 3600) / 60
        );

        const secs = seconds % 60;

        return [
            String(hours).padStart(2, "0"),
            String(minutes).padStart(2, "0"),
            String(secs).padStart(2, "0")
        ].join(":");
    }

    function updateTimer() {

        if (!elements.examTimer) return;

        elements.examTimer.textContent =
            formatTime(remainingSeconds);

        elements.examTimer.classList.toggle(
            "timer-warning",
            remainingSeconds <= 15 * 60 &&
            remainingSeconds > 5 * 60
        );

        elements.examTimer.classList.toggle(
            "timer-danger",
            remainingSeconds <= 5 * 60
        );
    }

    function startTimer() {

        if (timerInterval !== null) return;

        if (isSubmitted || isSubmitting) return;

        updateTimer();

        if (remainingSeconds <= 0) {
            autoSubmit();
            return;
        }

        timerInterval = setInterval(() => {

            if (isSubmitted || isSubmitting) {
                clearInterval(timerInterval);
                timerInterval = null;
                return;
            }

            remainingSeconds--;

            updateTimer();
            saveLocalState();

            if (remainingSeconds <= 0) {
                autoSubmit();
            }

        }, 1000);
    }

    // -----------------------------------------------------
    // 19. AUTOMATIC SUBMISSION
    // -----------------------------------------------------

    function autoSubmit() {

        if (isSubmitted || isSubmitting) return;

        clearInterval(timerInterval);
        timerInterval = null;

        remainingSeconds = 0;

        saveCurrentAnswer();

        saveLocalState();

        isTimeExpired = true;

        alert(
            "Time is over! Your examination is being submitted automatically."
        );

        submitToServer(true);
    }

    // -----------------------------------------------------
    // 20. KEYBOARD NAVIGATION
    // -----------------------------------------------------

    document.addEventListener("keydown", event => {

        if (isSubmitted || isSubmitting) return;

        // Modal open: only Escape is handled.
        if (
            elements.submitModal &&
            elements.submitModal.style.display === "flex"
        ) {
            if (event.key === "Escape") {
                window.closeSubmitModal();
            }

            return;
        }

        // Do not navigate while typing.
        if (
            event.target.matches(
                "input, textarea, select, button"
            )
        ) {
            return;
        }

        if (event.key === "ArrowRight") {
            event.preventDefault();
            window.nextQuestion();
        }

        if (event.key === "ArrowLeft") {
            event.preventDefault();
            window.previousQuestion();
        }

    });

    // -----------------------------------------------------
    // 21. PREVENT ACCIDENTAL PAGE LEAVING
    // -----------------------------------------------------

    window.addEventListener("beforeunload", event => {

        if (isSubmitted || isSubmitting) return;

        saveLocalState();

        event.preventDefault();
        event.returnValue = "";
    });

    // -----------------------------------------------------
    // 22. INITIALIZE EXAMINATION
    // -----------------------------------------------------

    restoreLocalState();

    // Restore answers in all questions.
    questions.forEach((question, index) => {
        applyAnswer(index);
    });

    // Show current question.
    questions.forEach((question, index) => {
        const active = index === currentIndex;

        question.style.display =
            active ? "block" : "none";

        question.classList.toggle(
            "active",
            active
        );
    });

    // Mark current question as visited.
    examState[currentIndex].visited = true;

    updateInterface();

    updateTimer();

    saveLocalState();

    // Start examination timer.
    startTimer();

    console.log("GATEPath Mock Test initialized successfully.");
    console.log("Total Questions:", totalQuestions);
    console.log("Attempt ID:", attemptId);
    console.log("Current Question:", currentIndex + 1);

});
