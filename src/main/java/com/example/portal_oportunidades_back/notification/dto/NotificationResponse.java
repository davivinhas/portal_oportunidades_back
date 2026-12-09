package com.example.portal_oportunidades_back.notification.dto;

import java.time.Instant;

public record NotificationResponse(Long id, String kind, String title, String message, Instant sentAt,
        boolean read, Long opportunityId, Long applicationId, boolean opportunityAvailable) { }
