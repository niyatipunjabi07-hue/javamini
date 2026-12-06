package com.placement.portal.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/resume")
public class ResumeAnalyzerController {

    private static final Map<String, List<String>> ROLE_SKILLS = Map.of(
            "FRONTEND_DEVELOPER", List.of(
                    "html", "html5", "css", "css3", "javascript", "typescript", "react", "angular",
                    "vue", "bootstrap", "tailwind", "responsive design", "flexbox", "grid",
                    "dom", "rest api", "fetch", "git", "webpack", "accessibility", "seo"
            ),
            "BACKEND_DEVELOPER", List.of(
                    "java", "spring", "spring boot", "oop", "object oriented", "sql", "mysql",
                    "postgresql", "dbms", "hibernate", "jpa", "rest", "api", "microservices",
                    "git", "maven", "gradle", "docker", "junit", "multithreading", "collections"
            ),
            "DATA_ANALYST", List.of(
                    "sql", "excel", "python", "r", "statistics", "probability", "power bi",
                    "tableau", "data visualization", "pandas", "numpy", "pivot table", "vlookup",
                    "data cleaning", "etl", "hypothesis testing", "regression", "analytics", "dashboards"
            )
    );

    public record AnalyzeRequest(String role, String resumeText, String jobDescription) {}

    @PostMapping("/analyze")
    public ResponseEntity<?> analyzeResume(@RequestBody AnalyzeRequest req) {
        if (req.role() == null || !ROLE_SKILLS.containsKey(req.role().toUpperCase())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Please select a valid career role."));
        }
        if (req.resumeText() == null || req.resumeText().trim().length() < 20) {
            return ResponseEntity.badRequest().body(Map.of("error", "Please paste your resume content (at least 20 characters)."));
        }
        if (req.jobDescription() == null || req.jobDescription().trim().length() < 20) {
            return ResponseEntity.badRequest().body(Map.of("error", "Please paste the job description (at least 20 characters)."));
        }

        String roleKey = req.role().toUpperCase();
        String resumeLower = req.resumeText().toLowerCase();
        String jdLower = req.jobDescription().toLowerCase();

        // Combine role skills that appear in the JD, plus core role skills
        Set<String> targetSkills = new LinkedHashSet<>();
        for (String skill : ROLE_SKILLS.get(roleKey)) {
            if (containsKeyword(jdLower, skill)) {
                targetSkills.add(skill);
            }
        }
        // If JD didn't mention many standard role skills, include top core skills for that role
        if (targetSkills.size() < 5) {
            targetSkills.addAll(ROLE_SKILLS.get(roleKey).subList(0, Math.min(8, ROLE_SKILLS.get(roleKey).size())));
        }

        List<String> matched = new ArrayList<>();
        List<String> missing = new ArrayList<>();

        for (String skill : targetSkills) {
            if (containsKeyword(resumeLower, skill)) {
                matched.add(formatSkill(skill));
            } else {
                missing.add(formatSkill(skill));
            }
        }

        int total = targetSkills.size();
        double matchPercentage = total > 0 ? Math.round((matched.size() * 1000.0) / total) / 10.0 : 0.0;

        List<String> suggestions = buildSuggestions(roleKey, missing, matchPercentage);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("role", roleKey);
        result.put("matchPercentage", matchPercentage);
        result.put("matchedSkills", matched);
        result.put("missingSkills", missing);
        result.put("suggestions", suggestions);
        result.put("disclaimer", "Note: This percentage is an estimated match based on this portal's rule-based skill-matching logic, not an official ATS score.");

        return ResponseEntity.ok(result);
    }

    private boolean containsKeyword(String text, String keyword) {
        String escaped = Pattern.quote(keyword);
        Pattern pattern = Pattern.compile("(?<![a-z0-9])" + escaped + "(?![a-z0-9])");
        Matcher matcher = pattern.matcher(text);
        return matcher.find();
    }

    private String formatSkill(String skill) {
        if (skill.equals("html") || skill.equals("css") || skill.equals("sql") || skill.equals("oop")
                || skill.equals("api") || skill.equals("dom") || skill.equals("seo") || skill.equals("etl")
                || skill.equals("jpa") || skill.equals("dbms")) {
            return skill.toUpperCase();
        }
        String[] words = skill.split(" ");
        StringBuilder sb = new StringBuilder();
        for (String w : words) {
            if (!w.isEmpty()) {
                sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(" ");
            }
        }
        return sb.toString().trim();
    }

    private List<String> buildSuggestions(String roleKey, List<String> missing, double matchPercentage) {
        List<String> suggestions = new ArrayList<>();
        if (!missing.isEmpty()) {
            suggestions.add("Consider adding projects or coursework demonstrating: " + String.join(", ", missing.subList(0, Math.min(5, missing.size()))) + ".");
        }
        if (matchPercentage < 60.0) {
            suggestions.add("Tailor your resume summary and technical skills section to mirror the exact terminology used in the job description.");
        }
        switch (roleKey) {
            case "FRONTEND_DEVELOPER" -> suggestions.add("Highlight live deployed web projects, responsive UI layouts, and JavaScript/DOM manipulation experience.");
            case "BACKEND_DEVELOPER" -> suggestions.add("Emphasize REST API design, database schema modeling, OOP principles, and Java/Spring Boot projects.");
            case "DATA_ANALYST" -> suggestions.add("Include quantifiable insights from datasets, SQL queries, Excel dashboards, and statistical analysis.");
        }
        suggestions.add("Use action verbs and measurable outcomes (e.g., 'Reduced API response time by 25%') in your project descriptions.");
        return suggestions;
    }
}
