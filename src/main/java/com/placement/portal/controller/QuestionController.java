package com.placement.portal.controller;

import com.placement.portal.model.Question;
import com.placement.portal.repository.QuestionRepository;
import com.placement.portal.service.DatasetImportService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/questions")
public class QuestionController {

    private final QuestionRepository questionRepository;
    private final DatasetImportService datasetImportService;

    public QuestionController(QuestionRepository questionRepository,
                              DatasetImportService datasetImportService) {
        this.questionRepository = questionRepository;
        this.datasetImportService = datasetImportService;
    }

    public record EvaluateRequest(Long questionId, String selectedOption) {}

    @GetMapping("/aptitude")
    public List<Map<String, Object>> getAptitudeQuestions(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String topic,
            @RequestParam(required = false) String difficulty) {

        return questionRepository.findBySectionTypeIgnoreCase("APTITUDE").stream()
                .filter(q -> category == null || category.isBlank() || q.getCategory().equalsIgnoreCase(category))
                .filter(q -> topic == null || topic.isBlank() || q.getTopic().equalsIgnoreCase(topic))
                .filter(q -> difficulty == null || difficulty.isBlank() || q.getDifficulty().equalsIgnoreCase(difficulty))
                .map(this::toPublicQuestionDto)
                .collect(Collectors.toList());
    }

    @GetMapping("/technical")
    public List<Map<String, Object>> getTechnicalQuestions(
            @RequestParam String role,
            @RequestParam(required = false) String topic,
            @RequestParam(required = false) String difficulty) {

        return questionRepository.findBySectionTypeIgnoreCaseAndCareerRoleIgnoreCase("TECHNICAL", role).stream()
                .filter(q -> topic == null || topic.isBlank() || q.getTopic().equalsIgnoreCase(topic))
                .filter(q -> difficulty == null || difficulty.isBlank() || q.getDifficulty().equalsIgnoreCase(difficulty))
                .map(this::toPublicQuestionDto)
                .collect(Collectors.toList());
    }

    @PostMapping("/evaluate")
    public ResponseEntity<?> evaluateAnswer(@RequestBody EvaluateRequest req) {
        if (req.questionId() == null || req.selectedOption() == null || req.selectedOption().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Question ID and selected option are required."));
        }

        return questionRepository.findById(req.questionId())
                .<ResponseEntity<?>>map(q -> {
                    boolean isCorrect = q.getCorrectAnswer().equalsIgnoreCase(req.selectedOption().trim());
                    Map<String, Object> result = new LinkedHashMap<>();
                    result.put("questionId", q.getId());
                    result.put("correct", isCorrect);
                    result.put("selectedOption", req.selectedOption().trim().toUpperCase());
                    result.put("correctAnswer", q.getCorrectAnswer());
                    result.put("explanation", q.getExplanation());
                    return ResponseEntity.ok(result);
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/import")
    public ResponseEntity<?> importDataset(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Please upload a non-empty CSV file."));
        }
        try {
            Map<String, Object> summary = datasetImportService.importFromCsv(file.getInputStream());
            return ResponseEntity.ok(summary);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Failed to import file: " + e.getMessage()));
        }
    }

    @GetMapping("/interview-qa")
    public ResponseEntity<?> getInterviewQA(@RequestParam String role) {
        List<Map<String, String>> qaList = switch (role.toUpperCase()) {
            case "FRONTEND_DEVELOPER" -> List.of(
                Map.of("topic", "HTML & Semantics",
                       "question", "Why are semantic HTML5 tags (like <header>, <article>, <nav>) important?",
                       "answer", "Semantic tags clearly describe their meaning to both browsers and developers. They improve accessibility for screen readers, boost SEO, and make code easier to maintain."),
                Map.of("topic", "CSS & Responsive Design",
                       "question", "What is the difference between CSS Flexbox and CSS Grid?",
                       "answer", "Flexbox is one-dimensional (best for laying out items in a single row or column), while CSS Grid is two-dimensional (ideal for complex layouts with both rows and columns simultaneously)."),
                Map.of("topic", "JavaScript",
                       "question", "Explain the difference between '==' and '===' in JavaScript.",
                       "answer", "'==' performs type coercion before comparing values, whereas '===' (strict equality) compares both value and data type without type coercion."),
                Map.of("topic", "Web Fundamentals",
                       "question", "What happens when you type a URL in the browser and press Enter?",
                       "answer", "The browser resolves the domain via DNS, establishes a TCP/TLS connection, sends an HTTP/HTTPS request, receives the response, and parses HTML/CSS/JS to render the DOM and page.")
            );
            case "BACKEND_DEVELOPER" -> List.of(
                Map.of("topic", "Java & OOP",
                       "question", "What is the difference between an interface and an abstract class in Java?",
                       "answer", "An interface defines a contract of abstract/default methods and supports multiple inheritance. An abstract class can have state (instance fields), constructors, and concrete methods, and a class can extend only one abstract class."),
                Map.of("topic", "DBMS & SQL",
                       "question", "What is database normalization and why is it used?",
                       "answer", "Normalization is the process of organizing tables to reduce data redundancy and improve data integrity (1NF, 2NF, 3NF, BCNF)."),
                Map.of("topic", "APIs & Backend",
                       "question", "What are the key principles of a RESTful API?",
                       "answer", "RESTful APIs use stateless client-server communication, standard HTTP methods (GET, POST, PUT, DELETE), resource-based URIs, and standard HTTP status codes."),
                Map.of("topic", "Java Collections",
                       "question", "How does HashMap work internally in Java?",
                       "answer", "HashMap uses an array of buckets. Keys are hashed using hashCode() to find the bucket index. Collisions are handled using a linked list, which converts to a balanced tree (red-black tree) in Java 8+ when a bucket exceeds 8 entries.")
            );
            case "DATA_ANALYST" -> List.of(
                Map.of("topic", "SQL",
                       "question", "What is the difference between INNER JOIN and LEFT JOIN?",
                       "answer", "INNER JOIN returns only rows with matching keys in both tables. LEFT JOIN returns all rows from the left table and matching rows from the right table (with NULLs where there is no match)."),
                Map.of("topic", "Statistics",
                       "question", "When would you use the median instead of the mean?",
                       "answer", "Use the median when the dataset is skewed or contains extreme outliers (e.g., income data), because the mean is heavily pulled by outliers while the median is not."),
                Map.of("topic", "Excel",
                       "question", "What are Pivot Tables in Excel and when do you use them?",
                       "answer", "Pivot Tables summarize, group, aggregate, and cross-tabulate large datasets interactively without writing complex formulas."),
                Map.of("topic", "Data Analysis",
                       "question", "How do you handle missing values in a dataset?",
                       "answer", "Depending on context, you can drop rows/columns if missingness is minimal, or impute values using mean/median (numerical), mode (categorical), or domain-specific defaults.")
            );
            default -> null;
        };

        if (qaList == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Unknown role: " + role));
        }
        return ResponseEntity.ok(qaList);
    }

    private Map<String, Object> toPublicQuestionDto(Question q) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("id", q.getId());
        dto.put("questionCode", q.getQuestionCode());
        dto.put("sectionType", q.getSectionType());
        dto.put("category", q.getCategory());
        dto.put("careerRole", q.getCareerRole());
        dto.put("topic", q.getTopic());
        dto.put("difficulty", q.getDifficulty());
        dto.put("questionText", q.getQuestionText());
        dto.put("optionA", q.getOptionA());
        dto.put("optionB", q.getOptionB());
        dto.put("optionC", q.getOptionC());
        dto.put("optionD", q.getOptionD());
        return dto;
    }
}
