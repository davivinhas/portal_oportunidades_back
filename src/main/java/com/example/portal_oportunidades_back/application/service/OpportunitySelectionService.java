package com.example.portal_oportunidades_back.application.service;

import com.example.portal_oportunidades_back.application.dto.*;
import com.example.portal_oportunidades_back.application.repository.ApplicationRepository;
import com.example.portal_oportunidades_back.exception.*;
import com.example.portal_oportunidades_back.opportunity.entity.*;
import com.example.portal_oportunidades_back.opportunity.repository.OpportunityRepository;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@PreAuthorize("hasRole('RECRUITER') and authentication.name == #recruiterId.toString()")
public class OpportunitySelectionService {
    private static final List<SelectionStage> STAGES = List.of(SelectionStage.values());
    private final OpportunityRepository opportunities;
    private final ApplicationRepository applications;
    private final Clock clock;
    private final com.example.portal_oportunidades_back.notification.service.NotificationService notifications;
    private final SecretKeySpec confirmationKey;

    public OpportunitySelectionService(OpportunityRepository opportunities, ApplicationRepository applications,
            Clock clock, @Value("${JWT_SECRET}") String secret,
            com.example.portal_oportunidades_back.notification.service.NotificationService notifications) {
        this.opportunities = opportunities;
        this.applications = applications;
        this.clock = clock;
        this.notifications = notifications;
        this.confirmationKey = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public SelectionProcessResponse get(Long recruiterId, Long opportunityId) {
        var opportunity = owned(recruiterId, opportunityId, false);
        var candidates = applications.findAllByOpportunityIdOrderByIdAsc(opportunityId);
        return response(opportunity, candidates);
    }

    @Transactional
    public SelectionProcessResponse closeRegistrations(Long recruiterId, Long opportunityId) {
        var opportunity = owned(recruiterId, opportunityId, true);
        opportunity.closeRegistrations(clock.instant());
        return response(opportunity, applications.findAllByOpportunityIdOrderByIdAsc(opportunityId));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public SelectionPreviewResponse preview(Long recruiterId, Long opportunityId, SelectionRequest request) {
        var opportunity = owned(recruiterId, opportunityId, false);
        ensureCanConclude(opportunity);
        var selectedIds = normalized(request.selectedApplicationIds());
        var candidates = applications.findAllByOpportunityIdOrderByIdAsc(opportunityId);
        validateSelection(opportunity, candidates, selectedIds);
        var selected = new ArrayList<SelectionCandidateResponse>();
        var rejected = new ArrayList<SelectionCandidateResponse>();
        for (var candidate : candidates) {
            if (!candidate.isActiveIn(opportunity.getSelectionStage())) continue;
            var row = new SelectionCandidateResponse(candidate.getId(), candidate.getStudent().getUser().getName());
            (selectedIds.contains(candidate.getId()) ? selected : rejected).add(row);
        }
        Instant expires = clock.instant().plusSeconds(300);
        String token = expires.getEpochSecond() + "." + signature(opportunity, candidates, selectedIds, expires.getEpochSecond());
        return new SelectionPreviewResponse(opportunity.getSelectionStage(), selected, rejected, token, expires);
    }

    @Transactional
    public SelectionProcessResponse confirm(Long recruiterId, Long opportunityId, SelectionConfirmationRequest request) {
        var opportunity = owned(recruiterId, opportunityId, true);
        // Lock opportunity first, then applications in ID order. Admissions use the same opportunity lock.
        var candidates = applications.findAllForSelection(opportunityId);
        var selectedIds = normalized(request.selectedApplicationIds());
        verifyConfirmation(opportunity, candidates, selectedIds, request.confirmationToken());
        ensureCanConclude(opportunity);
        validateSelection(opportunity, candidates, selectedIds);
        var stage = opportunity.getSelectionStage();
        for (var candidate : candidates) {
            if (!candidate.isActiveIn(stage)) continue;
            if (!selectedIds.contains(candidate.getId())) candidate.updateStatus(ApplicationStatus.REJECTED);
            else if (stage == SelectionStage.REVIEW) candidate.advanceToInterview();
            else candidate.updateStatus(ApplicationStatus.APPROVED);
            notifications.selectionChanged(candidate);
        }
        opportunity.completeSelectionStage(clock.instant());
        return response(opportunity, candidates);
    }

    private SelectionProcessResponse response(Opportunity opportunity, List<Application> candidates) {
        boolean closed = opportunity.registrationsAreClosed(clock.instant());
        boolean available = opportunity.getStatus() == OpportunityStatus.PUBLISHED || opportunity.getStatus() == OpportunityStatus.CLOSED;
        return new SelectionProcessResponse(opportunity.getId(), opportunity.getSelectionStage(), STAGES, closed,
                available && closed && opportunity.getSelectionStage() != SelectionStage.FINALIZED,
                candidates.stream().filter(a -> a.isActiveIn(opportunity.getSelectionStage())).count());
    }

    private Opportunity owned(Long recruiterId, Long opportunityId, boolean lock) {
        var result = lock ? opportunities.findByIdForApplication(opportunityId)
                : opportunities.findByIdAndDeletedAtIsNull(opportunityId);
        var opportunity = result.filter(o -> o.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Opportunity not found"));
        if (!opportunity.belongsTo(recruiterId) || !opportunity.getRecruiter().isAuthorized())
            throw new ForbiddenOperationException("Recruiter is not authorized to manage this opportunity");
        return opportunity;
    }

    private void ensureCanConclude(Opportunity opportunity) {
        if (opportunity.getSelectionStage() == SelectionStage.FINALIZED)
            throw new ConflictException("Selection is already finalized; reload the opportunity");
        if (opportunity.getStatus() != OpportunityStatus.PUBLISHED && opportunity.getStatus() != OpportunityStatus.CLOSED)
            throw new BusinessException("Only published opportunities can conduct selection");
        if (!opportunity.registrationsAreClosed(clock.instant()))
            throw new BusinessException("Close registrations before concluding review");
    }

    private SortedSet<Long> normalized(List<Long> ids) {
        if (ids == null || ids.size() > 10000 || ids.stream().anyMatch(id -> id == null || id < 1))
            throw new BadRequestException("Provide valid selected application IDs");
        var normalized = new TreeSet<>(ids);
        if (normalized.size() != ids.size()) throw new BadRequestException("Selected application IDs must be unique");
        return normalized;
    }

    private void validateSelection(Opportunity opportunity, List<Application> candidates, Set<Long> selected) {
        var eligible = new HashSet<Long>();
        candidates.stream().filter(a -> a.isActiveIn(opportunity.getSelectionStage())).forEach(a -> eligible.add(a.getId()));
        if (!eligible.containsAll(selected)) throw new BadRequestException("Select only active applications in the current stage of this opportunity");
    }

    private void verifyConfirmation(Opportunity opportunity, List<Application> candidates, SortedSet<Long> selected, String token) {
        try {
            String[] parts = token.split("\\.", -1);
            long expires = Long.parseLong(parts[0]);
            if (parts.length != 2 || clock.instant().getEpochSecond() >= expires
                    || !MessageDigest.isEqual(parts[1].getBytes(StandardCharsets.UTF_8),
                            signature(opportunity, candidates, selected, expires).getBytes(StandardCharsets.UTF_8)))
                throw new IllegalArgumentException();
        } catch (RuntimeException exception) {
            throw new ConflictException("Confirmation expired or candidates changed; review the selection again");
        }
    }

    private String signature(Opportunity opportunity, List<Application> candidates, SortedSet<Long> selected, long expires) {
        var snapshot = new StringBuilder("selection-v1|").append(opportunity.getId()).append('|')
                .append(opportunity.getRecruiter().getId()).append('|').append(opportunity.getVersion()).append('|')
                .append(opportunity.getSelectionStage()).append('|').append(opportunity.getStatus()).append('|')
                .append(opportunity.getRegistrationsClosedAt()).append('|').append(opportunity.getRegistrationEndsAt())
                .append('|').append(expires).append('|').append(selected);
        for (var candidate : candidates) snapshot.append('|').append(candidate.getId()).append(':')
                .append(candidate.getVersion()).append(':').append(candidate.getStatus()).append(':').append(candidate.getSelectionStage());
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(confirmationKey);
            return HexFormat.of().formatHex(mac.doFinal(snapshot.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) { throw new IllegalStateException("Could not sign selection confirmation", exception); }
    }
}
