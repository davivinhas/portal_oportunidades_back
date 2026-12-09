package com.example.portal_oportunidades_back.notification.entity;

import com.example.portal_oportunidades_back.auth.entity.User;
import com.example.portal_oportunidades_back.opportunity.entity.Opportunity;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(schema = "oportunidades", name = "notificacao")
public class Notification {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "usuario_id", nullable = false) private User user;
    @Column(name = "titulo", nullable = false, length = 200) private String title;
    @Column(name = "mensagem", nullable = false, columnDefinition = "text") private String message;
    @Column(name = "data_envio", nullable = false) private Instant sentAt;
    @Column(name = "lida", nullable = false) private boolean read;
    @Column(name = "criado_em", nullable = false, updatable = false) private Instant createdAt;
    @Column(name = "atualizado_em", nullable = false) private Instant updatedAt;
    @Column(name = "event_key", length = 180) private String eventKey;
    @Column(length = 40) private String kind;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "opportunity_id") private Opportunity opportunity;
    @Column(name = "application_id") private Long applicationId;
    protected Notification() { }
    public Long getId() { return id; }
    public String getTitle() { return title; }
    public String getMessage() { return message; }
    public Instant getSentAt() { return sentAt; }
    public boolean isRead() { return read; }
    public String getKind() { return kind; }
    public Opportunity getOpportunity() { return opportunity; }
    public Long getApplicationId() { return applicationId; }
}
