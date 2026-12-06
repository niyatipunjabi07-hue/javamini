package com.placement.portal.repository;

import com.placement.portal.model.MockTestAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MockTestAttemptRepository extends JpaRepository<MockTestAttempt, Long> {
    List<MockTestAttempt> findByStudentIdOrderByStartedAtDesc(Long studentId);
}
