package com.placement.portal.controller;

import com.placement.portal.model.MockTestAttempt;
import com.placement.portal.model.Question;
import com.placement.portal.model.Student;
import com.placement.portal.repository.MockTestAttemptRepository;
import com.placement.portal.repository.QuestionRepository;
import com.placement.portal.repository.StudentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/mock-tests")
public class MockTestController {

    private static final int DEFAULT_DURATION_SECONDS = 600; // 10 minutes
    private static final int TARGET_QUESTION_COUNT = 10;

    private final QuestionRepository questionRepository;
    private final MockTestAttemptRepository attemptRepository;
    private final StudentRepository studentRepository;

    public MockTestController(QuestionRepository questionRepository,
                              MockTestAttemptRepository attemptRepository,
                              StudentRepository studentRepository) {
        this.questionRepository = questionRepository;
        this.attemptRepository = attemptRepository;
        this.studentRepository = studentRepository;
    }

    public record SubmitMockTestRequest(Map<Long, String> answers) {}

    @GetMapping("/info")
    public Map<String, Object> getMockTestInfo() {
        long totalAvailable = questionRepository.count();
        int testQuestions = (int) Math.min(TARGET_QUESTION_COUNT, totalAvailable);
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("totalQuestions", testQuestions);
        info.put("durationSeconds", DEFAULT_DURATION_SECONDS);
        info.put("durationMinutes", DEFAULT_DURATION_SECONDS / 60);
        return info;
    }

    @PostMapping("/start")
    @Transactional
    public ResponseEntity<?> startMockTest(Authentication authentication) {
        Student student = studentRepository.findByEmailIgnoreCase(authentication.getName()).orElseThrow();

        List<Question> aptitude = new ArrayList<>(questionRepository.findBySectionTypeIgnoreCase("APTITUDE"));
        List<Question> technical = new ArrayList<>(questionRepository.findBySectionTypeIgnoreCase("TECHNICAL"));
        Collections.shuffle(aptitude);
        Collections.shuffle(technical);

        List<Question> selected = new ArrayList<>();
        int half = TARGET_QUESTION_COUNT / 2;
        selected.addAll(aptitude.subList(0, Math.min(half, aptitude.size())));
        selected.addAll(technical.subList(0, Math.min(half, technical.size())));

        // Fill remaining slots if one bank has fewer than half
        if (selected.size() < TARGET_QUESTION_COUNT) {
            Set<Long> usedIds = selected.stream().map(Question::getId).collect(Collectors.toSet());
            List<Question> remaining = new ArrayList<>();
            aptitude.stream().filter(q -> !usedIds.contains(q.getId())).forEach(remaining::add);
            technical.stream().filter(q -> !usedIds.contains(q.getId())).forEach(remaining::add);
            Collections.shuffle(remaining);
            int needed = Math.min(TARGET_QUESTION_COUNT - selected.size(), remaining.size());
            selected.addAll(remaining.subList(0, needed));
        }

        if (selected.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "No questions available in the database."));
        }

        Collections.shuffle(selected);

        String idsCsv = selected.stream()
                .map(q -> String.valueOf(q.getId()))
                .collect(Collectors.joining(","));

        MockTestAttempt attempt = new MockTestAttempt();
        attempt.setStudent(student);
        attempt.setStartedAt(LocalDateTime.now());
        attempt.setDurationSeconds(DEFAULT_DURATION_SECONDS);
        attempt.setTotalQuestions(selected.size());
        attempt.setStatus("IN_PROGRESS");
        attempt.setQuestionIdsCsv(idsCsv);
        attempt = attemptRepository.save(attempt);

        List<Map<String, Object>> publicQuestions = selected.stream().map(q -> {
            Map<String, Object> dto = new LinkedHashMap<>();
            dto.put("id", q.getId());
            dto.put("sectionType", q.getSectionType());
            dto.put("category", q.getCategory());
            dto.put("topic", q.getTopic());
            dto.put("difficulty", q.getDifficulty());
            dto.put("questionText", q.getQuestionText());
            dto.put("optionA", q.getOptionA());
            dto.put("optionB", q.getOptionB());
            dto.put("optionC", q.getOptionC());
            dto.put("optionD", q.getOptionD());
            return dto;
        }).collect(Collectors.toList());

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("attemptId", attempt.getId());
        response.put("durationSeconds", attempt.getDurationSeconds());
        response.put("totalQuestions", attempt.getTotalQuestions());
        response.put("questions", publicQuestions);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/submit")
    @Transactional
    public ResponseEntity<?> submitMockTest(@PathVariable Long id,
                                            @RequestBody(required = false) SubmitMockTestRequest req,
                                            Authentication authentication) {
        Student student = studentRepository.findByEmailIgnoreCase(authentication.getName()).orElseThrow();

        Optional<MockTestAttempt> optAttempt = attemptRepository.findById(id);
        if (optAttempt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        MockTestAttempt attempt = optAttempt.get();
        if (!attempt.getStudent().getId().equals(student.getId())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "You are not authorized to submit this mock test."));
        }

        if ("SUBMITTED".equals(attempt.getStatus())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "This mock test has already been submitted and cannot be modified."));
        }

        Map<Long, String> submittedAnswers = (req != null && req.answers() != null) ? req.answers() : Map.of();

        List<Long> questionIds = Arrays.stream(attempt.getQuestionIdsCsv().split(","))
                .filter(s -> !s.isBlank())
                .map(Long::parseLong)
                .collect(Collectors.toList());

        Map<Long, Question> questionMap = questionRepository.findAllById(questionIds).stream()
                .collect(Collectors.toMap(Question::getId, q -> q));

        int correctCount = 0;
        int incorrectCount = 0;
        List<Map<String, Object>> reviewList = new ArrayList<>();

        for (Long qId : questionIds) {
            Question q = questionMap.get(qId);
            if (q == null) continue;

            String selected = submittedAnswers.getOrDefault(qId, "");
            boolean isCorrect = !selected.isBlank() && q.getCorrectAnswer().equalsIgnoreCase(selected.trim());

            if (isCorrect) {
                correctCount++;
            } else {
                incorrectCount++;
            }

            Map<String, Object> reviewItem = new LinkedHashMap<>();
            reviewItem.put("questionId", q.getId());
            reviewItem.put("questionText", q.getQuestionText());
            reviewItem.put("sectionType", q.getSectionType());
            reviewItem.put("category", q.getCategory());
            reviewItem.put("optionA", q.getOptionA());
            reviewItem.put("optionB", q.getOptionB());
            reviewItem.put("optionC", q.getOptionC());
            reviewItem.put("optionD", q.getOptionD());
            reviewItem.put("selectedOption", selected.isBlank() ? null : selected.trim().toUpperCase());
            reviewItem.put("correctAnswer", q.getCorrectAnswer());
            reviewItem.put("correct", isCorrect);
            reviewItem.put("explanation", q.getExplanation());
            reviewList.add(reviewItem);
        }

        int total = reviewList.size();
        double percentage = total > 0 ? Math.round((correctCount * 10000.0) / total) / 100.0 : 0.0;

        attempt.setSubmittedAt(LocalDateTime.now());
        attempt.setCorrectCount(correctCount);
        attempt.setIncorrectCount(incorrectCount);
        attempt.setScorePercentage(percentage);
        attempt.setStatus("SUBMITTED");
        attempt.setSubmittedAnswersJson(submittedAnswers.toString());
        attemptRepository.save(attempt);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("attemptId", attempt.getId());
        result.put("totalScore", correctCount);
        result.put("totalQuestions", total);
        result.put("correctAnswers", correctCount);
        result.put("incorrectAnswers", incorrectCount);
        result.put("percentageScore", percentage);
        result.put("review", reviewList);
        return ResponseEntity.ok(result);
    }
}
