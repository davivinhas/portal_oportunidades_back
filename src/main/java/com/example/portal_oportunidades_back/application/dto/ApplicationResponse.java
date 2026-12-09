package com.example.portal_oportunidades_back.application.dto;

import com.example.portal_oportunidades_back.opportunity.entity.ApplicationStatus;
import java.time.Instant;

public record ApplicationResponse(Long id, Long studentId, CandidateResponse candidate, ApplicationOpportunityResponse opportunity,
        ApplicationStatus status, Instant appliedAt, Instant createdAt, Instant updatedAt,
        com.example.portal_oportunidades_back.opportunity.entity.SelectionStage selectionStage) {
    public ApplicationResponse(Long id, Long studentId, CandidateResponse candidate, ApplicationOpportunityResponse opportunity,
            ApplicationStatus status, Instant appliedAt, Instant createdAt, Instant updatedAt) {
        this(id, studentId, candidate, opportunity, status, appliedAt, createdAt, updatedAt,
                com.example.portal_oportunidades_back.opportunity.entity.SelectionStage.REVIEW);
    }
}
