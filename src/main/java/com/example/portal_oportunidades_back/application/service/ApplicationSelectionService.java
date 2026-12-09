package com.example.portal_oportunidades_back.application.service;

import com.example.portal_oportunidades_back.application.dto.*;
import com.example.portal_oportunidades_back.application.repository.*;
import com.example.portal_oportunidades_back.exception.*;
import com.example.portal_oportunidades_back.opportunity.entity.*;
import com.example.portal_oportunidades_back.opportunity.repository.OpportunityRepository;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@PreAuthorize("hasRole('RECRUITER')")
public class ApplicationSelectionService {
    private final ApplicationRepository applications;
    private final OpportunityRepository opportunities;
    public ApplicationSelectionService(ApplicationRepository applications, OpportunityRepository opportunities) {
        this.applications = applications; this.opportunities = opportunities;
    }
    @Transactional(readOnly = true)
    public List<ApplicationStatusHistoryResponse> history(Long recruiterId, Long opportunityId, Long applicationId) {
        verifyOwner(recruiterId, opportunityId);
        var app = applications.findByIdAndOpportunityId(applicationId, opportunityId)
                .orElseThrow(() -> new ResourceNotFoundException("Application not found"));
        return app.getStatusHistory().stream().map(h -> new ApplicationStatusHistoryResponse(
                h.getId(), h.getPreviousStatus(), h.getNewStatus(), h.getChangedAt())).toList();
    }
    private void verifyOwner(Long recruiterId, Long opportunityId) {
        var opportunity = opportunities.findByIdAndDeletedAtIsNull(opportunityId)
                .orElseThrow(() -> new ResourceNotFoundException("Opportunity not found: " + opportunityId));
        if (!opportunity.belongsTo(recruiterId) || !opportunity.getRecruiter().isAuthorized())
            throw new ForbiddenOperationException("Recruiter is not authorized to manage this opportunity");
    }
}
