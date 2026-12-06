package com.placement.portal.service;

import com.placement.portal.model.Question;
import com.placement.portal.repository.QuestionRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
public class DatasetImportService implements ApplicationRunner {

    private static final Set<String> VALID_ANSWERS = Set.of("A", "B", "C", "D");

    private final QuestionRepository questionRepository;

    public DatasetImportService(QuestionRepository questionRepository) {
        this.questionRepository = questionRepository;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (questionRepository.count() == 0) {
            ClassPathResource resource = new ClassPathResource("data/sample_questions.csv");
            if (resource.exists()) {
                try (InputStream is = resource.getInputStream()) {
                    Map<String, Object> summary = importFromCsv(is);
                    System.out.println("Loaded starter dataset: " + summary);
                } catch (Exception e) {
                    System.err.println("Failed to load starter dataset: " + e.getMessage());
                }
            }
        }
    }

    @Transactional
    public Map<String, Object> importFromCsv(InputStream inputStream) {
        int imported = 0;
        int skippedDuplicates = 0;
        List<String> errors = new ArrayList<>();

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            String line;
            int lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (line.isBlank()) continue;

                // Skip header rows
                String lower = line.toLowerCase();
                if (lower.startsWith("question_id,") || lower.startsWith("questionid,")) {
                    continue;
                }

                List<String> cols = parseCsvLine(line);
                if (cols.size() < 12) {
                    continue; // Skip workbook metadata rows
                }

                String questionId;
                String sectionType;
                String category;
                String careerRole;
                String topic;
                String difficulty;
                String questionText;
                String optionA;
                String optionB;
                String optionC;
                String optionD;
                String correctAnswer;
                String explanation;

                if (cols.size() >= 13) {
                    // 13-column format with explicit sectionType
                    questionId = cols.get(0).trim();
                    sectionType = cols.get(1).trim().toUpperCase();
                    category = cols.get(2).trim();
                    careerRole = normalizeRole(cols.get(3).trim());
                    topic = cols.get(4).trim();
                    difficulty = cols.get(5).trim();
                    questionText = cols.get(6).trim();
                    optionA = cols.get(7).trim();
                    optionB = cols.get(8).trim();
                    optionC = cols.get(9).trim();
                    optionD = cols.get(10).trim();
                    correctAnswer = cols.get(11).trim().toUpperCase();
                    explanation = cols.get(12).trim();
                } else {
                    // 12-column format: Question_ID,Category,Role,Topic,Difficulty,Question,Option_A..D,Correct_Answer,Explanation
                    questionId = cols.get(0).trim();
                    category = cols.get(1).trim();
                    careerRole = normalizeRole(cols.get(2).trim());
                    sectionType = ("Technical".equalsIgnoreCase(category) || careerRole != null) ? "TECHNICAL" : "APTITUDE";
                    topic = cols.get(3).trim();
                    difficulty = cols.get(4).trim();
                    questionText = cols.get(5).trim();
                    optionA = cols.get(6).trim();
                    optionB = cols.get(7).trim();
                    optionC = cols.get(8).trim();
                    optionD = cols.get(9).trim();
                    correctAnswer = cols.get(10).trim().toUpperCase();
                    explanation = cols.get(11).trim();
                }

                if (questionId.isEmpty() || category.isEmpty() || topic.isEmpty() || questionText.isEmpty()
                        || optionA.isEmpty() || optionB.isEmpty() || optionC.isEmpty() || optionD.isEmpty()
                        || explanation.isEmpty()) {
                    errors.add("Line " + lineNumber + " (" + questionId + "): Missing required fields or explanation.");
                    continue;
                }

                if (!VALID_ANSWERS.contains(correctAnswer)) {
                    errors.add("Line " + lineNumber + " (" + questionId + "): Invalid correctAnswer '" + correctAnswer + "'. Must be A, B, C, or D.");
                    continue;
                }

                if (questionRepository.existsByQuestionCodeIgnoreCase(questionId)) {
                    skippedDuplicates++;
                    continue;
                }

                Question q = new Question();
                q.setQuestionCode(questionId);
                q.setSectionType(sectionType);
                q.setCategory(category);
                q.setCareerRole(careerRole);
                q.setTopic(topic);
                q.setDifficulty(difficulty.isEmpty() ? "Medium" : difficulty);
                q.setQuestionText(questionText);
                q.setOptionA(optionA);
                q.setOptionB(optionB);
                q.setOptionC(optionC);
                q.setOptionD(optionD);
                q.setCorrectAnswer(correctAnswer);
                q.setExplanation(explanation);

                questionRepository.save(q);
                imported++;
            }
        } catch (Exception e) {
            errors.add("CSV parsing error: " + e.getMessage());
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("importedCount", imported);
        result.put("skippedDuplicates", skippedDuplicates);
        result.put("errors", errors);
        return result;
    }

    private String normalizeRole(String rawRole) {
        if (rawRole == null || rawRole.isBlank()) return null;
        return rawRole.trim().toUpperCase().replace(" ", "_");
    }

    private List<String> parseCsvLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    current.append(c);
                }
            } else {
                if (c == '"') {
                    inQuotes = true;
                } else if (c == ',') {
                    fields.add(current.toString());
                    current.setLength(0);
                } else {
                    current.append(c);
                }
            }
        }
        fields.add(current.toString());
        return fields;
    }
}
