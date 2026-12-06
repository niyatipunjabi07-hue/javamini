package com.placement.portal.controller;

import com.placement.portal.model.Student;
import com.placement.portal.repository.StudentRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Set<String> VALID_ROLES = Set.of(
            "FRONTEND_DEVELOPER", "BACKEND_DEVELOPER", "DATA_ANALYST"
    );

    private final StudentRepository studentRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;

    public AuthController(StudentRepository studentRepository,
                          PasswordEncoder passwordEncoder,
                          AuthenticationManager authenticationManager) {
        this.studentRepository = studentRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
    }

    public record RegisterRequest(String name, String email, String password, Set<String> preferredRoles) {}
    public record LoginRequest(String email, String password) {}

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody RegisterRequest req) {
        if (req.name() == null || req.name().trim().length() < 2) {
            return ResponseEntity.badRequest().body(Map.of("error", "Name must be at least 2 characters."));
        }
        if (req.email() == null || !req.email().trim().matches("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")) {
            return ResponseEntity.badRequest().body(Map.of("error", "Please enter a valid email address."));
        }
        if (req.password() == null || req.password().length() < 6) {
            return ResponseEntity.badRequest().body(Map.of("error", "Password must be at least 6 characters."));
        }
        if (req.preferredRoles() == null || req.preferredRoles().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Please select at least one preferred placement role."));
        }
        for (String role : req.preferredRoles()) {
            if (!VALID_ROLES.contains(role)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Invalid role selected: " + role));
            }
        }

        String normalizedEmail = req.email().trim().toLowerCase();
        if (studentRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "An account with this email already exists."));
        }

        Student student = new Student(
                req.name().trim(),
                normalizedEmail,
                passwordEncoder.encode(req.password()),
                new HashSet<>(req.preferredRoles())
        );
        studentRepository.save(student);

        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "message", "Registration successful! You can now log in.",
                "email", student.getEmail()
        ));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest req, HttpServletRequest request) {
        if (req.email() == null || req.email().isBlank() || req.password() == null || req.password().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Email and password are required."));
        }

        try {
            Authentication auth = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(req.email().trim().toLowerCase(), req.password())
            );
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(auth);
            SecurityContextHolder.setContext(context);

            HttpSession session = request.getSession(true);
            session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);

            Student student = studentRepository.findByEmailIgnoreCase(req.email().trim().toLowerCase())
                    .orElseThrow();

            return ResponseEntity.ok(toStudentProfile(student));
        } catch (BadCredentialsException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid email or password. Please try again."));
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        return ResponseEntity.ok(Map.of("message", "Logged out successfully."));
    }

    @GetMapping("/me")
    public ResponseEntity<?> me(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Not authenticated."));
        }
        return studentRepository.findByEmailIgnoreCase(authentication.getName())
                .<ResponseEntity<?>>map(student -> ResponseEntity.ok(toStudentProfile(student)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Student not found.")));
    }

    private Map<String, Object> toStudentProfile(Student s) {
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("id", s.getId());
        profile.put("name", s.getName());
        profile.put("email", s.getEmail());
        profile.put("preferredRoles", s.getPreferredRoles());
        return profile;
    }
}
