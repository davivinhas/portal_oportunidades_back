package com.example.portal_oportunidades_back.application.service;

import com.example.portal_oportunidades_back.application.dto.CandidateResponse;
import com.example.portal_oportunidades_back.application.mapper.ApplicationMapper;
import com.example.portal_oportunidades_back.application.repository.ApplicationRepository;
import com.example.portal_oportunidades_back.exception.ForbiddenOperationException;
import com.example.portal_oportunidades_back.exception.ResourceNotFoundException;
import com.example.portal_oportunidades_back.opportunity.repository.OpportunityRepository;
import com.example.portal_oportunidades_back.profile.service.StudentProfileService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CandidateProfileService {
    private final ApplicationRepository applications;
    private final OpportunityRepository opportunities;
    private final StudentProfileService profiles;
    private final ApplicationMapper mapper;

    public CandidateProfileService(ApplicationRepository applications, OpportunityRepository opportunities,
            StudentProfileService profiles, ApplicationMapper mapper) {
        this.applications = applications;
        this.opportunities = opportunities;
        this.profiles = profiles;
        this.mapper = mapper;
    }

    @PreAuthorize("hasRole('RECRUITER') and authentication.name == #recruiterId.toString()")
    @Transactional(readOnly = true)
    public CandidateResponse getCandidate(Long recruiterId, Long opportunityId, Long applicationId) {
        var opportunity = opportunities.findByIdAndDeletedAtIsNull(opportunityId)
                .orElseThrow(() -> new ResourceNotFoundException("Opportunity not found"));
        if (!opportunity.belongsTo(recruiterId) || !opportunity.getRecruiter().isAuthorized()) {
            throw new ForbiddenOperationException("Recruiter is not authorized to view this candidate");
        }
        var application = applications.findByIdAndOpportunityId(applicationId, opportunityId)
                .orElseThrow(() -> new ResourceNotFoundException("Application not found"));
        return mapper.toCandidateProfile(profiles.getProfile(application.getStudent().getId()));
    }
}
