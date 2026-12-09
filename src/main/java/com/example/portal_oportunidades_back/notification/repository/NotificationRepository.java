package com.example.portal_oportunidades_back.notification.repository;

import com.example.portal_oportunidades_back.notification.entity.Notification;
import java.time.Instant;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    @EntityGraph(attributePaths = "opportunity")
    Page<Notification> findAllByUserId(Long userId, Pageable pageable);
    @EntityGraph(attributePaths = "opportunity")
    Page<Notification> findAllByUserIdAndReadFalse(Long userId, Pageable pageable);
    long countByUserIdAndReadFalse(Long userId);

    @Modifying
    @Query("update Notification n set n.read = true, n.updatedAt = :now where n.id = :id and n.user.id = :userId")
    int markRead(@Param("userId") Long userId, @Param("id") Long id, @Param("now") Instant now);

    @Modifying
    @Query("update Notification n set n.read = true, n.updatedAt = :now where n.user.id = :userId and n.read = false")
    int markAllRead(@Param("userId") Long userId, @Param("now") Instant now);

    @Modifying
    @Query(value = """
            INSERT INTO oportunidades.notificacao
                (usuario_id, titulo, mensagem, data_envio, lida, criado_em, atualizado_em,
                 event_key, kind, opportunity_id, application_id)
            VALUES (:userId, :title, :message, :now, false, :now, :now,
                    :eventKey, :kind, :opportunityId, :applicationId)
            ON CONFLICT (usuario_id, event_key) DO NOTHING
            """, nativeQuery = true)
    int insertApplicationNotice(@Param("userId") Long userId, @Param("title") String title,
            @Param("message") String message, @Param("now") Instant now, @Param("eventKey") String eventKey,
            @Param("kind") String kind, @Param("opportunityId") Long opportunityId,
            @Param("applicationId") Long applicationId);

    @Modifying
    @Query(value = """
            INSERT INTO oportunidades.notificacao
                (usuario_id, titulo, mensagem, data_envio, lida, criado_em, atualizado_em,
                 event_key, kind, opportunity_id)
            SELECT f.student_id, 'Nova oportunidade de recrutador seguido', :message, :now, false, :now, :now,
                   :eventKey, 'OPPORTUNITY_PUBLISHED', :opportunityId
            FROM perfil.recruiter_follow f WHERE f.recruiter_id = :recruiterId
            ON CONFLICT (usuario_id, event_key) DO NOTHING
            """, nativeQuery = true)
    int insertPublicationNotices(@Param("recruiterId") Long recruiterId, @Param("opportunityId") Long opportunityId,
            @Param("message") String message, @Param("now") Instant now, @Param("eventKey") String eventKey);
}
