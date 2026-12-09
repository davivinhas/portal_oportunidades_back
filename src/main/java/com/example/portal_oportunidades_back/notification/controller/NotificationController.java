package com.example.portal_oportunidades_back.notification.controller;

import com.example.portal_oportunidades_back.notification.dto.*;
import com.example.portal_oportunidades_back.notification.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/students/{studentId}/notifications")
@PreAuthorize("hasRole('STUDENT') and authentication.name == #studentId.toString()")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Notifications", description = "Private in-app notifications for the authenticated student")
public class NotificationController {
    private final NotificationService service;
    public NotificationController(NotificationService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "List own notifications, newest first", description = "Optional unread-only filter; zero-based pagination, size 1–100.")
    public ResponseEntity<NotificationPageResponse> list(@PathVariable Long studentId,
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.list(studentId, unreadOnly, page, size));
    }

    @GetMapping("/unread-count")
    @Operation(summary = "Count own unread notifications")
    public ResponseEntity<UnreadCountResponse> count(@PathVariable Long studentId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.unreadCount(studentId));
    }

    @PutMapping("/{notificationId}/read")
    @Operation(summary = "Mark an owned notification as read", description = "Idempotent; unknown or another user's ID returns 404.")
    public ResponseEntity<Void> read(@PathVariable Long studentId, @PathVariable Long notificationId) {
        service.markRead(studentId, notificationId);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/read-all")
    @Operation(summary = "Mark all own current notifications as read")
    public ResponseEntity<Void> readAll(@PathVariable Long studentId) {
        service.markAllRead(studentId);
        return ResponseEntity.noContent().build();
    }
}
