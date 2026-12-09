package com.example.portal_oportunidades_back.notification.service;

import com.example.portal_oportunidades_back.exception.*;
import com.example.portal_oportunidades_back.notification.dto.*;
import com.example.portal_oportunidades_back.notification.repository.NotificationRepository;
import com.example.portal_oportunidades_back.opportunity.entity.*;
import java.time.Clock;
import org.springframework.data.domain.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Transactional(readOnly = true)
public class NotificationService {
    private final NotificationRepository notifications;
    private final Clock clock;

    public NotificationService(NotificationRepository notifications, Clock clock) {
        this.notifications = notifications;
        this.clock = clock;
    }

    @PreAuthorize("hasRole('STUDENT') and authentication.name == #studentId.toString()")
    public NotificationPageResponse list(Long studentId, boolean unreadOnly, int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw new BadRequestException("Invalid pagination");
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Order.desc("sentAt"), Sort.Order.desc("id")));
        var result = unreadOnly ? notifications.findAllByUserIdAndReadFalse(studentId, pageable)
                : notifications.findAllByUserId(studentId, pageable);
        var items = result.getContent().stream().map(n -> {
            var opportunity = n.getOpportunity();
            boolean available = opportunity != null && opportunity.getDeletedAt() == null
                    && opportunity.getStatus() == OpportunityStatus.PUBLISHED
                    && opportunity.getSelectionStage() != SelectionStage.FINALIZED;
            return new NotificationResponse(n.getId(), n.getKind(), n.getTitle(), n.getMessage(), n.getSentAt(),
                    n.isRead(), opportunity == null ? null : opportunity.getId(), n.getApplicationId(), available);
        }).toList();
        return new NotificationPageResponse(items, result.getNumber(), result.getSize(), result.getTotalElements(),
                result.getTotalPages(), result.hasNext());
    }

    @PreAuthorize("hasRole('STUDENT') and authentication.name == #studentId.toString()")
    public UnreadCountResponse unreadCount(Long studentId) {
        return new UnreadCountResponse(notifications.countByUserIdAndReadFalse(studentId));
    }

    @Transactional
    @PreAuthorize("hasRole('STUDENT') and authentication.name == #studentId.toString()")
    public void markRead(Long studentId, Long id) {
        if (notifications.markRead(studentId, id, clock.instant()) == 0)
            throw new ResourceNotFoundException("Notification not found");
    }

    @Transactional
    @PreAuthorize("hasRole('STUDENT') and authentication.name == #studentId.toString()")
    public void markAllRead(Long studentId) {
        notifications.markAllRead(studentId, clock.instant());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void selectionChanged(Application application) {
        String kind;
        String title;
        if (application.getStatus() == ApplicationStatus.APPROVED) {
            kind = "APPLICATION_APPROVED"; title = "Candidatura aprovada";
        } else if (application.getStatus() == ApplicationStatus.REJECTED) {
            kind = "APPLICATION_REJECTED"; title = "Resultado da candidatura";
        } else if (application.getSelectionStage() == SelectionStage.INTERVIEW) {
            kind = "APPLICATION_INTERVIEW"; title = "Você avançou para entrevista";
        } else return;
        var opportunity = application.getOpportunity();
        String result = switch (kind) {
            case "APPLICATION_APPROVED" -> "Aprovado";
            case "APPLICATION_REJECTED" -> "Reprovado";
            default -> "Entrevista";
        };
        String message = opportunity.getTitle() + " — " + opportunity.getRecruiter().getUser().getName()
                + ": " + result + ". Acompanhe os detalhes da sua candidatura.";
        notifications.insertApplicationNotice(application.getStudent().getId(), title, message, clock.instant(),
                "application:" + application.getId() + ":" + kind, kind, opportunity.getId(), application.getId());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void opportunityPublished(Opportunity opportunity) {
        notifications.insertPublicationNotices(opportunity.getRecruiter().getId(), opportunity.getId(),
                opportunity.getRecruiter().getUser().getName() + " publicou: " + opportunity.getTitle() + ". Confira os detalhes da oportunidade.",
                clock.instant(), "opportunity:" + opportunity.getId() + ":published");
    }
}
