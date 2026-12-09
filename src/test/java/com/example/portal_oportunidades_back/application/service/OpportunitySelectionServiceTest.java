package com.example.portal_oportunidades_back.application.service;

import com.example.portal_oportunidades_back.application.dto.*;
import com.example.portal_oportunidades_back.application.repository.ApplicationRepository;
import com.example.portal_oportunidades_back.auth.entity.User;
import com.example.portal_oportunidades_back.exception.ConflictException;
import com.example.portal_oportunidades_back.opportunity.entity.*;
import com.example.portal_oportunidades_back.opportunity.repository.OpportunityRepository;
import com.example.portal_oportunidades_back.profile.entity.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class OpportunitySelectionServiceTest {
    @Test
    void signedPreviewExpiresAfterFiveMinutesWithoutChangingCandidates() {
        Instant now = Instant.parse("2026-12-09T12:00:00Z");
        var opportunities = mock(OpportunityRepository.class);
        var applications = mock(ApplicationRepository.class);
        var opportunity = mock(Opportunity.class);
        var recruiter = mock(Recruiter.class);
        var candidate = mock(Application.class);
        var student = mock(Student.class);
        var user = mock(User.class);
        when(opportunities.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(opportunity));
        when(opportunities.findByIdForApplication(1L)).thenReturn(Optional.of(opportunity));
        when(opportunity.getId()).thenReturn(1L);
        when(opportunity.belongsTo(7L)).thenReturn(true);
        when(opportunity.getRecruiter()).thenReturn(recruiter);
        when(recruiter.getId()).thenReturn(7L);
        when(recruiter.isAuthorized()).thenReturn(true);
        when(opportunity.getVersion()).thenReturn(1L);
        when(opportunity.getSelectionStage()).thenReturn(SelectionStage.REVIEW);
        when(opportunity.getStatus()).thenReturn(OpportunityStatus.PUBLISHED);
        when(opportunity.registrationsAreClosed(any())).thenReturn(true);
        when(opportunity.getRegistrationEndsAt()).thenReturn(now.minusSeconds(1));
        when(candidate.getId()).thenReturn(10L);
        when(candidate.getVersion()).thenReturn(0L);
        when(candidate.getStatus()).thenReturn(ApplicationStatus.SUBMITTED);
        when(candidate.getSelectionStage()).thenReturn(SelectionStage.REVIEW);
        when(candidate.isActiveIn(SelectionStage.REVIEW)).thenReturn(true);
        when(candidate.getStudent()).thenReturn(student);
        when(student.getUser()).thenReturn(user);
        when(user.getName()).thenReturn("Candidate");
        when(applications.findAllByOpportunityIdOrderByIdAsc(1L)).thenReturn(List.of(candidate));
        when(applications.findAllForSelection(1L)).thenReturn(List.of(candidate));
        String secret = "test-selection-confirmation-secret";
        var service = new OpportunitySelectionService(opportunities, applications, Clock.fixed(now, ZoneOffset.UTC), secret, mock(com.example.portal_oportunidades_back.notification.service.NotificationService.class));
        var preview = service.preview(7L, 1L, new SelectionRequest(List.of(10L)));
        assertThat(preview.expiresAt()).isEqualTo(now.plusSeconds(300));
        var expiredService = new OpportunitySelectionService(opportunities, applications,
                Clock.fixed(now.plusSeconds(301), ZoneOffset.UTC), secret, mock(com.example.portal_oportunidades_back.notification.service.NotificationService.class));
        assertThatThrownBy(() -> expiredService.confirm(7L, 1L,
                new SelectionConfirmationRequest(List.of(10L), preview.confirmationToken())))
                .isInstanceOf(ConflictException.class);
        verify(candidate, never()).advanceToInterview();
        verify(candidate, never()).updateStatus(any());
        verify(opportunity, never()).completeSelectionStage(any());
    }
}
