package com.example.portal_oportunidades_back.application.query;

import com.example.portal_oportunidades_back.exception.BadRequestException;
import com.example.portal_oportunidades_back.opportunity.entity.Application;
import com.example.portal_oportunidades_back.opportunity.entity.ApplicationStatus;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

public record CandidateFilter(String name, String course, Integer semesterFrom, Integer semesterTo) {
    public CandidateFilter {
        name = normalize(name, 150);
        course = normalize(course, 150);
        if (semesterFrom != null && (semesterFrom < 1 || semesterFrom > Short.MAX_VALUE)
                || semesterTo != null && (semesterTo < 1 || semesterTo > Short.MAX_VALUE)
                || semesterFrom != null && semesterTo != null && semesterFrom > semesterTo)
            throw new BadRequestException("Semester range must be positive and ordered");
    }

    public boolean isEmpty() {
        return name == null && course == null && semesterFrom == null && semesterTo == null;
    }

    public Specification<Application> specification(Long opportunityId, ApplicationStatus status) {
        return (root, query, cb) -> {
            var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            predicates.add(cb.equal(root.get("opportunity").get("id"), opportunityId));
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            var student = root.join("student");
            if (name != null) predicates.add(cb.like(cb.lower(student.get("user").get("name")), literal(name), '\\'));
            if (course != null) predicates.add(cb.like(cb.lower(student.get("course")), literal(course), '\\'));
            if (semesterFrom != null) predicates.add(cb.ge(student.get("semester"), semesterFrom));
            if (semesterTo != null) predicates.add(cb.le(student.get("semester"), semesterTo));
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
    }

    private static String normalize(String value, int max) {
        if (value == null || value.isBlank()) return null;
        value = value.trim();
        if (value.length() > max) throw new BadRequestException("Candidate filter exceeds " + max + " characters");
        return value;
    }

    private static String literal(String value) {
        return "%" + value.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
