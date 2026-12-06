package com.placement.portal.repository;

import com.placement.portal.model.Question;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface QuestionRepository extends JpaRepository<Question, Long> {
    boolean existsByQuestionCodeIgnoreCase(String questionCode);
    List<Question> findBySectionTypeIgnoreCase(String sectionType);
    List<Question> findBySectionTypeIgnoreCaseAndCareerRoleIgnoreCase(String sectionType, String careerRole);
}
