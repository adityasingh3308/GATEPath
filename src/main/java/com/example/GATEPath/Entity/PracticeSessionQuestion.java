
package com.example.GATEPath.Entity;

import jakarta.persistence.*;

@Entity
@Table(
    name = "practice_session_questions",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_session_question",
            columnNames = {"session_id", "question_id"}
        ),
        @UniqueConstraint(
            name = "uk_session_question_order",
            columnNames = {"session_id", "question_order"}
        )
    },
    indexes = {
        @Index(name = "idx_session_questions",
               columnList = "session_id")
    }
)
public class PracticeSessionQuestion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false)
    private PracticeSession session;

    @Column(name = "question_id", nullable = false, length = 100)
    private String questionId;

    @Column(name = "question_order", nullable = false)
    private Integer questionOrder;

    @Column(name = "selected_answer", columnDefinition = "TEXT")
    private String selectedAnswer;

    @Column(nullable = false)
    private Boolean checked = false;

    @Column(name = "is_correct")
    private Boolean isCorrect;

    public Long getId() {
        return id;
    }

    public PracticeSession getSession() {
        return session;
    }

    public void setSession(PracticeSession session) {
        this.session = session;
    }

    public String getQuestionId() {
        return questionId;
    }

    public void setQuestionId(String questionId) {
        this.questionId = questionId;
    }

    public Integer getQuestionOrder() {
        return questionOrder;
    }

    public void setQuestionOrder(Integer questionOrder) {
        this.questionOrder = questionOrder;
    }

    public String getSelectedAnswer() {
        return selectedAnswer;
    }

    public void setSelectedAnswer(String selectedAnswer) {
        this.selectedAnswer = selectedAnswer;
    }

    public Boolean getChecked() {
        return checked;
    }

    public void setChecked(Boolean checked) {
        this.checked = checked;
    }

    public Boolean getIsCorrect() {
        return isCorrect;
    }

    public void setIsCorrect(Boolean isCorrect) {
        this.isCorrect = isCorrect;
    }
}
