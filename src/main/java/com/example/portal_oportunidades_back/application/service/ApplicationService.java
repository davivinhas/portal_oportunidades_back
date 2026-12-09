package com.example.portal_oportunidades_back.application.service;

import com.example.portal_oportunidades_back.application.dto.*;
import com.example.portal_oportunidades_back.application.mapper.ApplicationMapper;
import com.example.portal_oportunidades_back.application.repository.ApplicationRepository;
import com.example.portal_oportunidades_back.exception.*;
import com.example.portal_oportunidades_back.opportunity.entity.*;
import com.example.portal_oportunidades_back.opportunity.repository.OpportunityRepository;
import com.example.portal_oportunidades_back.profile.repository.StudentRepository;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import com.example.portal_oportunidades_back.profile.entity.ProfessionalExperience;
import com.example.portal_oportunidades_back.profile.repository.ProfessionalExperienceRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ApplicationService {
    private final ApplicationRepository applications;
    private final StudentRepository students;
    private final OpportunityRepository opportunities;
    private final ApplicationMapper mapper;
    private final Clock clock;
    private final ProfessionalExperienceRepository experiences;

    public ApplicationService(ApplicationRepository applications, StudentRepository students,
            OpportunityRepository opportunities, ApplicationMapper mapper, Clock clock,
            ProfessionalExperienceRepository experiences) {
        this.applications = applications;
        this.students = students;
        this.opportunities = opportunities;
        this.mapper = mapper;
        this.clock = clock;
        this.experiences = experiences;
    }

    @Transactional
    public ApplicationResponse create(Long opportunityId, Long studentId) {
        var student = students.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found: " + studentId));
        // Serialize eligibility checking with opportunity updates and concurrent applications.
        Opportunity opportunity = opportunities.findByIdForApplication(opportunityId)
                .orElseThrow(() -> new ResourceNotFoundException("Opportunity not found: " + opportunityId));
        if (opportunity.getDeletedAt() != null)
            throw new ResourceNotFoundException("Opportunity not found: " + opportunityId);
        if (applications.existsByStudentIdAndOpportunityId(studentId, opportunityId))
            throw new ConflictException("Student has already applied to this opportunity");
        Application application = new Application(student, opportunity, clock.instant());
        try {
            return mapper.toResponse(applications.saveAndFlush(application));
        } catch (DataIntegrityViolationException exception) {
            for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
                if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                        && "uk_application_student_opportunity".equals(violation.getConstraintName())) {
                    throw new ConflictException("Student has already applied to this opportunity");
                }
            }
            throw exception;
        }
    }

    public ApplicationPageResponse listOwned(Long studentId, ApplicationStatus status, int page, int size) {
        if (page < 0 || size < 1 || size > 100)
            throw new BadRequestException("Page must be non-negative and size must be between 1 and 100");
        ensureStudentExists(studentId);
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Order.desc("appliedAt"), Sort.Order.desc("id")));
        Page<Application> result = status == null ? applications.findAllByStudentId(studentId, pageable)
                : applications.findAllByStudentIdAndStatus(studentId, status, pageable);
        return new ApplicationPageResponse(result.getContent().stream().map(mapper::toResponse).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages(), result.hasNext());
    }

    public ApplicationResponse getOwned(Long studentId, Long applicationId) {
        ensureStudentExists(studentId);
        return mapper.toResponse(findOwned(studentId, applicationId));
    }

    public ApplicationSelectionResponse getSelection(Long studentId, Long applicationId) {
        ensureStudentExists(studentId);
        var application = findOwned(studentId, applicationId);
        return new ApplicationSelectionResponse(application.getSelectionStage(), application.getStatus(),
                application.getOpportunity().getSelectionStage(), List.of(SelectionStage.values()));
    }

    @Transactional
    public void cancel(Long studentId, Long applicationId) {
        ensureStudentExists(studentId);
        Application application = findOwned(studentId, applicationId);
        application.cancel();
    }

    public ApplicationPageResponse listCandidates(Long recruiterId, Long opportunityId,
            ApplicationStatus status, int page, int size) {
        return listCandidates(recruiterId, opportunityId, status, null, null, null, null, page, size);
    }

    public ApplicationPageResponse listCandidates(Long recruiterId, Long opportunityId,
            ApplicationStatus status, String name, String course, Integer semesterFrom, Integer semesterTo,
            int page, int size) {
        var filter = new com.example.portal_oportunidades_back.application.query.CandidateFilter(
                name, course, semesterFrom, semesterTo);
        if (page < 0 || size < 1 || size > 100)
            throw new BadRequestException("Page must be non-negative and size must be between 1 and 100");
        ensureRecruiterCanManage(recruiterId, opportunityId);
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Order.desc("appliedAt"), Sort.Order.desc("id")));
        Page<Application> result = filter.isEmpty()
                ? (status == null ? applications.findAllByOpportunityId(opportunityId, pageable)
                    : applications.findAllByOpportunityIdAndStatus(opportunityId, status, pageable))
                : applications.findAll(filter.specification(opportunityId, status), pageable);
        List<Long> studentIds = result.getContent().stream().map(item -> item.getStudent().getId()).distinct().toList();
        Map<Long, List<ProfessionalExperience>> byStudent = studentIds.isEmpty() ? Map.of()
                : experiences.findAllByStudentIdInOrderByStartDateDescIdAsc(studentIds).stream()
                        .collect(Collectors.groupingBy(item -> item.getStudent().getId()));
        return new ApplicationPageResponse(result.getContent().stream()
                .map(item -> mapper.toResponseWithExperiences(item,
                        byStudent.getOrDefault(item.getStudent().getId(), List.of()))).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages(), result.hasNext());
    }

    @Transactional
    public ApplicationResponse updateStatus(Long recruiterId, Long opportunityId, Long applicationId,
            ApplicationStatus status) {
        ensureRecruiterCanManage(recruiterId, opportunityId);
        Application application = applications.findByIdAndOpportunityId(applicationId, opportunityId)
                .orElseThrow(() -> new ResourceNotFoundException("Application not found"));
        application.updateStatus(status);
        return mapper.toResponse(application);
    }

    private void ensureRecruiterCanManage(Long recruiterId, Long opportunityId) {
        Opportunity opportunity = opportunities.findByIdAndDeletedAtIsNull(opportunityId)
                .orElseThrow(() -> new ResourceNotFoundException("Opportunity not found: " + opportunityId));
        if (!opportunity.belongsTo(recruiterId))
            throw new ForbiddenOperationException("Opportunity does not belong to recruiter: " + recruiterId);
        if (!opportunity.getRecruiter().isAuthorized())
            throw new ForbiddenOperationException("Recruiter is not authorized to manage candidates");
    }

    private Application findOwned(Long studentId, Long applicationId) {
        return applications.findByIdAndStudentId(applicationId, studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Application not found"));
    }

    private void ensureStudentExists(Long studentId) {
        if (!students.existsById(studentId))
            throw new ResourceNotFoundException("Student not found: " + studentId);
    }
}
