package com.example.portal_oportunidades_back.application;

import com.example.portal_oportunidades_back.application.repository.ApplicationRepository;
import com.example.portal_oportunidades_back.application.service.ApplicationService;
import com.example.portal_oportunidades_back.exception.*;
import com.example.portal_oportunidades_back.opportunity.entity.*;
import com.example.portal_oportunidades_back.opportunity.repository.OpportunityRepository;
import com.example.portal_oportunidades_back.opportunity.service.OpportunityService;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("integration-test")
@Testcontainers
class ApplicationIntegrationIT {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");
    @Autowired JdbcClient jdbc;
    @org.springframework.boot.test.web.server.LocalServerPort int serverPort;
    @Autowired org.springframework.security.oauth2.jwt.JwtEncoder jwtEncoder;
    @Autowired org.springframework.web.context.WebApplicationContext webContext;
    @Autowired ApplicationService applications;
    @Autowired ApplicationRepository repository;
    @Autowired com.example.portal_oportunidades_back.application.service.OpportunitySelectionService workflow;
    @Autowired OpportunityRepository opportunities;
    @Autowired OpportunityService opportunityService;
    @Autowired com.example.portal_oportunidades_back.profile.service.RecruiterFollowService follows;
    @Autowired PlatformTransactionManager transactions;
    @Autowired com.example.portal_oportunidades_back.notification.service.NotificationService notifications;
    private Long studentId;
    private Long otherStudentId;
    private Long recruiterId;
    private Long opportunityId;

    @Test
    void recruiterCandidateListIncludesOrderedExperiencesAndEmptyLists() throws Exception {
        applications.create(opportunityId, studentId);
        applications.create(opportunityId, otherStudentId);
        jdbc.sql("""
                INSERT INTO perfil.experiencia_profissional
                    (aluno_id,cargo,organizacao,data_inicio,data_fim,atual,descricao,criado_em,atualizado_em)
                VALUES (:student,'Earlier role','Earlier organization',DATE '2020-01-01',DATE '2021-01-01',false,'Earlier details',now(),now()),
                       (:student,'Recent role','Recent organization',DATE '2022-01-01',NULL,true,'Recent details',now(),now())
                """).param("student", studentId).update();
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(webContext)
                .apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity()).build();
        String endpoint = "/api/recruiters/" + recruiterId + "/opportunities/" + opportunityId + "/applications";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(endpoint)
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
                                .user(recruiterId.toString()).roles("RECRUITER")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items.length()").value(2))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].studentId").value(otherStudentId))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].candidate.experiences").isEmpty())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[1].studentId").value(studentId))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[1].candidate.experiences.length()").value(2))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[1].candidate.experiences[0].position").value("Recent role"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[1].candidate.experiences[0].organization").value("Recent organization"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[1].candidate.experiences[0].startDate").value("2022-01-01"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[1].candidate.experiences[0].current").value(true))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[1].candidate.experiences[0].description").value("Recent details"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[1].candidate.experiences[1].position").value("Earlier role"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[1].candidate.phone").doesNotExist())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[1].candidate.registrationNumber").doesNotExist());
        var page = applications.listCandidates(recruiterId, opportunityId, null, 0, 1);
        assertThat(page.totalElements()).isEqualTo(2);
        assertThat(page.hasNext()).isTrue();
        assertThat(page.items().getFirst().candidate().experiences()).isEmpty();
        assertThat(applications.listCandidates(recruiterId, opportunityId, null, 1, 1)
                .items().getFirst().candidate().experiences()).extracting(item -> item.position())
                .containsExactly("Recent role", "Earlier role");
    }

    @Test
    void realHttpSecurityPreservesForbiddenForAuthenticatedStudent() throws Exception {
        var claims = org.springframework.security.oauth2.jwt.JwtClaimsSet.builder().issuer("linkedufma")
                .subject(studentId.toString()).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        var token = jwtEncoder.encode(org.springframework.security.oauth2.jwt.JwtEncoderParameters.from(
                org.springframework.security.oauth2.jwt.JwsHeader.with(org.springframework.security.oauth2.jose.jws.MacAlgorithm.HS256).build(), claims)).getTokenValue();
        var uri = java.net.URI.create("http://localhost:" + serverPort + "/api/recruiters/" + recruiterId + "/opportunities/" + opportunityId + "/selection");
        try (var client = java.net.http.HttpClient.newHttpClient()) {
            var forbidden = client.send(java.net.http.HttpRequest.newBuilder(uri).header("Cookie", "access_token=" + token).GET().build(),
                    java.net.http.HttpResponse.BodyHandlers.discarding());
            assertThat(forbidden.statusCode()).isEqualTo(403);
            var anonymous = client.send(java.net.http.HttpRequest.newBuilder(uri).GET().build(),
                    java.net.http.HttpResponse.BodyHandlers.discarding());
            assertThat(anonymous.statusCode()).isEqualTo(401);
        }
    }

    @AfterEach
    void clearAuthentication() { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }

    private void authenticateRecruiter() {
        var context = org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new org.springframework.security.authentication.TestingAuthenticationToken(
                recruiterId.toString(), null, "ROLE_RECRUITER"));
        org.springframework.security.core.context.SecurityContextHolder.setContext(context);
    }

    private com.example.portal_oportunidades_back.application.dto.SelectionPreviewResponse preview(java.util.List<Long> ids) {
        return workflow.preview(recruiterId, opportunityId,
                new com.example.portal_oportunidades_back.application.dto.SelectionRequest(ids));
    }

    private com.example.portal_oportunidades_back.application.dto.SelectionProcessResponse confirm(
            com.example.portal_oportunidades_back.application.dto.SelectionPreviewResponse preview) {
        return workflow.confirm(recruiterId, opportunityId,
                new com.example.portal_oportunidades_back.application.dto.SelectionConfirmationRequest(
                        preview.selected().stream().map(row -> row.applicationId()).toList(), preview.confirmationToken()));
    }

    @Test
    void completesReviewAndInterviewWithStudentTrackingAndPreservedTerminalResults() {
        authenticateRecruiter();
        var selected = applications.create(opportunityId, studentId);
        var rejected = applications.create(opportunityId, otherStudentId);
        var cancelledStudent = student();
        var cancelled = applications.create(opportunityId, cancelledStudent);
        applications.cancel(cancelledStudent, cancelled.id());
        assertThatThrownBy(() -> preview(java.util.List.of(selected.id()))).isInstanceOf(BusinessException.class);
        workflow.closeRegistrations(recruiterId, opportunityId);
        assertThat(opportunityService.getOwned(recruiterId, opportunityId).status()).isEqualTo(OpportunityStatus.PUBLISHED);
        assertThatThrownBy(() -> applications.create(opportunityId, student())).isInstanceOf(BusinessException.class);
        var review = preview(java.util.List.of(selected.id()));
        assertThat(review.selected()).extracting(row -> row.applicationId()).containsExactly(selected.id());
        assertThat(review.rejected()).extracting(row -> row.applicationId()).containsExactly(rejected.id());
        assertThat(applications.getOwned(studentId, selected.id()).selectionStage()).isEqualTo(SelectionStage.REVIEW);
        assertThat(confirm(review).stage()).isEqualTo(SelectionStage.INTERVIEW);
        assertThat(applications.getOwned(studentId, selected.id()).selectionStage()).isEqualTo(SelectionStage.INTERVIEW);
        assertThat(applications.getOwned(otherStudentId, rejected.id()).status()).isEqualTo(ApplicationStatus.REJECTED);
        assertThat(applications.getOwned(cancelledStudent, cancelled.id()).status()).isEqualTo(ApplicationStatus.CANCELLED);
        var tracking = applications.getSelection(studentId, selected.id());
        assertThat(tracking.stages()).containsExactly(SelectionStage.REVIEW, SelectionStage.INTERVIEW, SelectionStage.FINALIZED);
        assertThat(tracking.stage()).isEqualTo(SelectionStage.INTERVIEW);
        assertThatThrownBy(() -> applications.getSelection(otherStudentId, selected.id())).isInstanceOf(ResourceNotFoundException.class);
        var result = confirm(preview(java.util.List.of(selected.id())));
        assertThat(result.stage()).isEqualTo(SelectionStage.FINALIZED);
        assertThat(applications.getOwned(studentId, selected.id()).status()).isEqualTo(ApplicationStatus.APPROVED);
        assertThat(applications.getOwned(studentId, selected.id()).selectionStage()).isEqualTo(SelectionStage.FINALIZED);
        assertThat(opportunityService.getOwned(recruiterId, opportunityId).status()).isEqualTo(OpportunityStatus.CLOSED);
        assertThatThrownBy(() -> confirm(review)).isInstanceOf(ConflictException.class);
    }

    @Test
    void selectionIncludesCandidatesOutsideTheDisplayedPage() {
        authenticateRecruiter();
        var selected = applications.create(opportunityId, studentId);
        for (int i = 0; i < 21; i++) applications.create(opportunityId, student());
        workflow.closeRegistrations(recruiterId, opportunityId);
        var preview = preview(java.util.List.of(selected.id()));
        assertThat(preview.rejected()).hasSize(21);
        confirm(preview);
        assertThat(jdbc.sql("SELECT count(*) FROM oportunidades.candidatura WHERE oportunidade_id=:id AND status='REJECTED'")
                .param("id", opportunityId).query(Long.class).single()).isEqualTo(21);
    }

    @Test
    void changedCandidateInvalidatesConfirmationWithoutPartiallyAdvancingOthers() {
        authenticateRecruiter();
        var first = applications.create(opportunityId, studentId);
        var second = applications.create(opportunityId, otherStudentId);
        workflow.closeRegistrations(recruiterId, opportunityId);
        var preview = preview(java.util.List.of(first.id()));
        applications.cancel(otherStudentId, second.id());
        assertThatThrownBy(() -> confirm(preview)).isInstanceOf(ConflictException.class);
        assertThat(applications.getOwned(studentId, first.id()).selectionStage()).isEqualTo(SelectionStage.REVIEW);
        assertThat(workflow.get(recruiterId, opportunityId).stage()).isEqualTo(SelectionStage.REVIEW);
    }

    @Test
    void emptySelectionRejectsAllAndFinalizedCandidatesCannotBeSelected() {
        authenticateRecruiter();
        var first = applications.create(opportunityId, studentId);
        workflow.closeRegistrations(recruiterId, opportunityId);
        var preview = preview(java.util.List.of());
        assertThat(preview.selected()).isEmpty();
        assertThat(preview.rejected()).hasSize(1);
        confirm(preview);
        assertThat(applications.getOwned(studentId, first.id()).status()).isEqualTo(ApplicationStatus.REJECTED);
        assertThatThrownBy(() -> preview(java.util.List.of(first.id()))).isInstanceOf(BadRequestException.class);
        assertThat(confirm(preview(java.util.List.of())).stage()).isEqualTo(SelectionStage.FINALIZED);
    }

    @Test
    void expiredPeriodAllowsReviewButForgedOrChangedConfirmationDoesNot() {
        authenticateRecruiter();
        var first = applications.create(opportunityId, studentId);
        jdbc.sql("UPDATE oportunidades.oportunidade SET fim_inscricoes=now()-interval '1 second' WHERE id=:id")
                .param("id", opportunityId).update();
        var preview = preview(java.util.List.of(first.id()));
        assertThatThrownBy(() -> workflow.confirm(recruiterId, opportunityId,
                new com.example.portal_oportunidades_back.application.dto.SelectionConfirmationRequest(java.util.List.of(), preview.confirmationToken())))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> workflow.confirm(recruiterId, opportunityId,
                new com.example.portal_oportunidades_back.application.dto.SelectionConfirmationRequest(java.util.List.of(first.id()), "1.invalid")))
                .isInstanceOf(ConflictException.class);
        confirm(preview);
    }

    @Test
    void rejectsForeignOrDuplicateCandidatesAndUnauthorizedRecruiters() {
        authenticateRecruiter();
        var first = applications.create(opportunityId, studentId);
        var foreign = applications.create(opportunity(), otherStudentId);
        workflow.closeRegistrations(recruiterId, opportunityId);
        assertThatThrownBy(() -> preview(java.util.List.of(foreign.id()))).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> preview(java.util.List.of(first.id(), first.id()))).isInstanceOf(BadRequestException.class);
        jdbc.sql("UPDATE perfil.recrutador SET autorizado=false WHERE usuario_id=:id").param("id", recruiterId).update();
        assertThatThrownBy(() -> preview(java.util.List.of(first.id()))).isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void concurrentConfirmationsConcludeTheStageExactlyOnce() throws Exception {
        authenticateRecruiter();
        var first = applications.create(opportunityId, studentId);
        workflow.closeRegistrations(recruiterId, opportunityId);
        var preview = preview(java.util.List.of(first.id()));
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Callable<String> attempt = () -> {
                authenticateRecruiter();
                try {
                    await(start);
                    confirm(preview);
                    return "CONFIRMED";
                } catch (ConflictException exception) { return "CONFLICT"; }
                finally { clearAuthentication(); }
            };
            var firstAttempt = executor.submit(attempt);
            var secondAttempt = executor.submit(attempt);
            start.countDown();
            assertThat(java.util.List.of(firstAttempt.get(15, TimeUnit.SECONDS), secondAttempt.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("CONFIRMED", "CONFLICT");
        }
        assertThat(workflow.get(recruiterId, opportunityId).stage()).isEqualTo(SelectionStage.INTERVIEW);
    }

    @Test
    void filtersCandidatesBeforePaginationAndCombinesAllCriteria() throws Exception {
        var first = applications.create(opportunityId, studentId);
        applications.create(opportunityId, otherStudentId);
        applications.create(opportunity(), studentId);
        jdbc.sql("UPDATE app_auth.usuario SET name = 'Maria 100% Silva' WHERE id = :id").param("id", studentId).update();
        jdbc.sql("UPDATE perfil.aluno SET curso = 'Computer Science', periodo = 4 WHERE usuario_id = :id").param("id", studentId).update();
        jdbc.sql("UPDATE perfil.aluno SET curso = 'Computer Science', periodo = 8 WHERE usuario_id = :id").param("id", otherStudentId).update();
        var result = applications.listCandidates(recruiterId, opportunityId, ApplicationStatus.SUBMITTED,
                "MARIA", "science", 4, 4, 0, 1);
        assertThat(result.totalElements()).isEqualTo(1);
        assertThat(result.items()).singleElement().extracting(a -> a.id()).isEqualTo(first.id());
        assertThat(applications.listCandidates(recruiterId, opportunityId, null, "100%", null, null, null, 0, 20).totalElements()).isEqualTo(1);
        assertThat(applications.listCandidates(recruiterId, opportunityId, null, null, "science", 4, 8, 0, 1).hasNext()).isTrue();
        assertThat(applications.listCandidates(recruiterId, opportunityId, ApplicationStatus.APPROVED, "Maria", null, null, null, 0, 20).items()).isEmpty();
        jdbc.sql("UPDATE perfil.aluno SET periodo = NULL WHERE usuario_id = :id").param("id", studentId).update();
        assertThat(applications.listCandidates(recruiterId, opportunityId, null, "Maria", null, 1, null, 0, 20).items()).isEmpty();
        assertThatThrownBy(() -> applications.listCandidates(recruiterId, opportunityId, null, null, null, 8, 4, 0, 20)).isInstanceOf(BadRequestException.class);
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(webContext)
                .apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity()).build();
        String endpoint = "/api/recruiters/" + recruiterId + "/opportunities/" + opportunityId + "/applications";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(endpoint).param("name", "MARIA")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(recruiterId.toString()).roles("RECRUITER")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.totalElements").value(1));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(endpoint).param("semesterFrom", "0")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(recruiterId.toString()).roles("RECRUITER")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(endpoint).param("name", "Maria")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(studentId.toString()).roles("STUDENT")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
    }

    @Test
    void selectionNoticesAreAtomicDeduplicatedAndExcludeCancellation() {
        var first = applications.create(opportunityId, studentId);
        var second = applications.create(opportunityId, otherStudentId);
        var cancelledStudent = student();
        var cancelled = applications.create(opportunityId, cancelledStudent);
        applications.cancel(cancelledStudent, cancelled.id());
        authenticateRecruiter();
        workflow.closeRegistrations(recruiterId, opportunityId);
        var review = preview(java.util.List.of(first.id()));
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            confirm(review);
            assertThat(noticeCount(studentId)).isEqualTo(1);
            status.setRollbackOnly();
        });
        assertThat(noticeCount(studentId)).isZero();
        assertThat(noticeCount(otherStudentId)).isZero();
        confirm(review);
        assertThat(noticeCount(studentId)).isEqualTo(1);
        assertThat(noticeCount(otherStudentId)).isEqualTo(1);
        assertThat(noticeCount(cancelledStudent)).isZero();
        assertThat(noticeKind(studentId)).isEqualTo("APPLICATION_INTERVIEW");
        assertThat(noticeKind(otherStudentId)).isEqualTo("APPLICATION_REJECTED");
        assertThatThrownBy(() -> confirm(review)).isInstanceOf(ConflictException.class);
        assertThat(noticeCount(studentId)).isEqualTo(1);
        confirm(preview(java.util.List.of(first.id())));
        assertThat(noticeCount(studentId)).isEqualTo(2);
        assertThat(noticeKind(studentId)).isEqualTo("APPLICATION_APPROVED");
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            var application = repository.findById(first.id()).orElseThrow();
            notifications.selectionChanged(application);
            notifications.selectionChanged(application);
        });
        assertThat(noticeCount(studentId)).isEqualTo(2);
    }

    @Test
    void notificationApiIsPrivatePaginatedAndSupportsIdempotentReadOperations() throws Exception {
        var first = applications.create(opportunityId, studentId);
        applications.create(opportunityId, otherStudentId);
        authenticateRecruiter();
        workflow.closeRegistrations(recruiterId, opportunityId);
        confirm(preview(java.util.List.of(first.id())));
        confirm(preview(java.util.List.of(first.id())));
        Long noticeId = jdbc.sql("SELECT id FROM oportunidades.notificacao WHERE usuario_id = :id ORDER BY id DESC LIMIT 1")
                .param("id", studentId).query(Long.class).single();
        Long otherNoticeId = jdbc.sql("SELECT id FROM oportunidades.notificacao WHERE usuario_id = :id LIMIT 1")
                .param("id", otherStudentId).query(Long.class).single();
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(webContext)
                .apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity()).build();
        var actor = org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(studentId.toString()).roles("STUDENT");
        String endpoint = "/api/students/" + studentId + "/notifications";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(endpoint).param("size", "1").with(actor))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control", "no-store"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.totalElements").value(2))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.hasNext").value(true))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].kind").value("APPLICATION_APPROVED"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(endpoint + "/unread-count").with(actor))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.count").value(2));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(endpoint + "/" + noticeId + "/read").with(actor))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        for (int i = 0; i < 2; i++) mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(endpoint + "/" + noticeId + "/read").with(actor)
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isNoContent());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(endpoint).param("unreadOnly", "true").with(actor))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.totalElements").value(1));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(endpoint + "/" + otherNoticeId + "/read").with(actor)
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isNotFound());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(endpoint + "/read-all").with(actor)
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isNoContent());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(endpoint + "/unread-count").with(actor))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.count").value(0));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/students/" + otherStudentId + "/notifications").with(actor))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(endpoint))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(endpoint).param("size", "0").with(actor))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
    }

    @Test
    void publicationNotifiesOnlyCurrentFollowersAndPreservesPastNotices() {
        jdbc.sql("UPDATE oportunidades.oportunidade SET status = 'DRAFT' WHERE id = :id").param("id", opportunityId).update();
        follows.follow(studentId, recruiterId);
        follows.follow(studentId, recruiterId);
        follows.follow(otherStudentId, recruiterId);
        follows.unfollow(otherStudentId, recruiterId);
        assertThat(noticeCount(studentId)).isZero();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            opportunityService.publish(recruiterId, opportunityId);
            assertThat(noticeCount(studentId)).isEqualTo(1);
            status.setRollbackOnly();
        });
        assertThat(noticeCount(studentId)).isZero();
        opportunityService.publish(recruiterId, opportunityId);
        assertThat(noticeCount(studentId)).isEqualTo(1);
        assertThat(noticeCount(otherStudentId)).isZero();
        assertThat(noticeKind(studentId)).isEqualTo("OPPORTUNITY_PUBLISHED");
        follows.follow(otherStudentId, recruiterId);
        assertThat(noticeCount(otherStudentId)).isZero();
        assertThatThrownBy(() -> opportunityService.publish(recruiterId, opportunityId)).isInstanceOf(BusinessException.class);
        assertThat(noticeCount(studentId)).isEqualTo(1);
        assertThat(noticeCount(otherStudentId)).isZero();
        follows.unfollow(studentId, recruiterId);
        assertThat(noticeCount(studentId)).isEqualTo(1);
        Long next = opportunity();
        jdbc.sql("UPDATE oportunidades.oportunidade SET status = 'DRAFT' WHERE id = :id").param("id", next).update();
        opportunityService.publish(recruiterId, next);
        assertThat(noticeCount(studentId)).isEqualTo(1);
        assertThat(noticeCount(otherStudentId)).isEqualTo(1);
        authenticateStudent(studentId);
        assertThat(notifications.list(studentId, false, 0, 20).items()).singleElement()
                .satisfies(n -> { assertThat(n.opportunityAvailable()).isTrue(); assertThat(n.opportunityId()).isEqualTo(opportunityId); });
        opportunityService.close(recruiterId, opportunityId);
        assertThat(notifications.list(studentId, false, 0, 20).items().getFirst().opportunityAvailable()).isFalse();
        opportunityService.delete(recruiterId, opportunityId);
        assertThat(notifications.list(studentId, false, 0, 20).items()).singleElement()
                .satisfies(n -> { assertThat(n.opportunityAvailable()).isFalse(); assertThat(n.message()).contains("Test opportunity"); });
    }

    @Test
    void concurrentPublicationCommitsOnlyOneNoticePerFollower() throws Exception {
        jdbc.sql("UPDATE oportunidades.oportunidade SET status = 'DRAFT' WHERE id = :id").param("id", opportunityId).update();
        follows.follow(studentId, recruiterId);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> publish = () -> {
                await(start);
                try { opportunityService.publish(recruiterId, opportunityId); return true; }
                catch (BusinessException | org.springframework.dao.OptimisticLockingFailureException e) { return false; }
            };
            var first = executor.submit(publish);
            var second = executor.submit(publish);
            start.countDown();
            assertThat(java.util.List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(noticeCount(studentId)).isEqualTo(1);
    }

    private void authenticateStudent(Long id) {
        var context = org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new org.springframework.security.authentication.TestingAuthenticationToken(id.toString(), null, "ROLE_STUDENT"));
        org.springframework.security.core.context.SecurityContextHolder.setContext(context);
    }

    private long noticeCount(Long userId) {
        return jdbc.sql("SELECT count(*) FROM oportunidades.notificacao WHERE usuario_id = :id")
                .param("id", userId).query(Long.class).single();
    }

    private String noticeKind(Long userId) {
        return jdbc.sql("SELECT kind FROM oportunidades.notificacao WHERE usuario_id = :id ORDER BY id DESC LIMIT 1")
                .param("id", userId).query(String.class).single();
    }

    @BeforeEach
    void createProfilesAndOpportunity() {
        studentId = student();
        otherStudentId = student();
        recruiterId = user();
        jdbc.sql("""
                INSERT INTO perfil.recrutador (usuario_id, tipo, nome_organizacao, autorizado, criado_em, atualizado_em)
                VALUES (:id, 'COMPANY', 'Test company', true, now(), now())
                """).param("id", recruiterId).update();
        opportunityId = opportunity();
    }

    @Test
    void createsWithAuditDataAndPreservesCancellationAndUniqueness() {
        var created = applications.create(opportunityId, studentId);
        assertThat(created.status()).isEqualTo(ApplicationStatus.SUBMITTED);
        assertThat(created.createdAt()).isNotNull();
        assertThat(created.updatedAt()).isNotNull();
        assertThat(created.appliedAt()).isNotNull();
        assertThat(created.opportunity().organizationName()).isEqualTo("Test company");
        applications.cancel(studentId, created.id());
        applications.cancel(studentId, created.id());
        assertThat(applications.getOwned(studentId, created.id()).status()).isEqualTo(ApplicationStatus.CANCELLED);
        assertThatThrownBy(() -> applications.create(opportunityId, studentId)).isInstanceOf(ConflictException.class);
        assertThat(count()).isEqualTo(1);
    }

    @Test
    void paginatesFiltersAndIsolatesStudents() {
        var first = applications.create(opportunityId, studentId);
        var second = applications.create(opportunity(), studentId);
        applications.create(opportunityId, otherStudentId);
        applications.cancel(studentId, first.id());
        var page = applications.listOwned(studentId, null, 0, 1);
        assertThat(page.totalElements()).isEqualTo(2);
        assertThat(page.hasNext()).isTrue();
        assertThat(applications.listOwned(studentId, null, 1, 1).items().getFirst().id())
                .isNotEqualTo(page.items().getFirst().id());
        assertThat(applications.listOwned(studentId, ApplicationStatus.CANCELLED, 0, 20).items())
                .singleElement().extracting(item -> item.id()).isEqualTo(first.id());
        assertThat(applications.listOwned(studentId, ApplicationStatus.SUBMITTED, 0, 20).items())
                .singleElement().extracting(item -> item.id()).isEqualTo(second.id());
        assertThatThrownBy(() -> applications.getOwned(otherStudentId, first.id())).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> applications.cancel(otherStudentId, first.id())).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void rejectsUnavailableOpportunityAndMissingProfile() {
        assertThatThrownBy(() -> applications.create(opportunityId, recruiterId)).isInstanceOf(ResourceNotFoundException.class);
        jdbc.sql("UPDATE oportunidades.oportunidade SET fim_inscricoes = now() - interval '1 second' WHERE id = :id")
                .param("id", opportunityId).update();
        assertThatThrownBy(() -> applications.create(opportunityId, studentId)).isInstanceOf(BusinessException.class);
        opportunityService.delete(recruiterId, opportunityId);
        assertThatThrownBy(() -> applications.create(opportunityId, studentId)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(count()).isZero();
    }

    @Test
    void preservesApplicationsAfterOpportunityClosesOrIsSoftDeleted() {
        var created = applications.create(opportunityId, studentId);
        opportunityService.close(recruiterId, opportunityId);
        assertThat(applications.getOwned(studentId, created.id()).opportunity().status()).isEqualTo(OpportunityStatus.CLOSED);
        opportunityService.delete(recruiterId, opportunityId);
        assertThat(applications.getOwned(studentId, created.id()).opportunity().deletedAt()).isNotNull();
        assertThat(applications.listOwned(studentId, null, 0, 20).items()).hasSize(1);
    }

    @Test
    void duplicateRequestsCommitExactlyOneApplication() throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Callable<String> create = () -> {
                ready.countDown();
                await(start);
                try { applications.create(opportunityId, studentId); return "CREATED"; }
                catch (ConflictException exception) { return "CONFLICT"; }
            };
            Future<String> first = executor.submit(create);
            Future<String> second = executor.submit(create);
            try { assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue(); }
            finally { start.countDown(); }
            assertThat(java.util.List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("CREATED", "CONFLICT");
        }
        assertThat(count()).isEqualTo(1);
    }

    @Test
    void closingFirstBlocksApplicationUntilCommittedThenRejectsIt() throws Exception {
        CountDownLatch closed = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<?> closing = executor.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
                opportunityService.close(recruiterId, opportunityId);
                opportunities.flush();
                closed.countDown();
                await(release);
            }));
            Future<?> creating = null;
            try {
                assertThat(closed.await(10, TimeUnit.SECONDS)).isTrue();
                creating = executor.submit(() -> applications.create(opportunityId, studentId));
                awaitDatabaseLock();
                assertThat(creating.isDone()).isFalse();
            } finally { release.countDown(); }
            closing.get(15, TimeUnit.SECONDS);
            Future<?> attempt = creating;
            assertThatThrownBy(() -> attempt.get(15, TimeUnit.SECONDS)).hasCauseInstanceOf(BusinessException.class);
        }
        assertThat(count()).isZero();
    }

    @Test
    void applicationFirstCommitsBeforeConcurrentClosure() throws Exception {
        CountDownLatch created = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<?> creating = executor.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
                applications.create(opportunityId, studentId);
                created.countDown();
                await(release);
            }));
            Future<?> closing = null;
            try {
                assertThat(created.await(10, TimeUnit.SECONDS)).isTrue();
                closing = executor.submit(() -> opportunityService.close(recruiterId, opportunityId));
                awaitDatabaseLock();
                assertThat(closing.isDone()).isFalse();
            } finally { release.countDown(); }
            creating.get(15, TimeUnit.SECONDS);
            closing.get(15, TimeUnit.SECONDS);
        }
        assertThat(count()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT status::text FROM oportunidades.oportunidade WHERE id = :id")
                .param("id", opportunityId).query(String.class).single()).isEqualTo("CLOSED");
    }

    @Test
    void cancellationCannotOverwriteConcurrentApproval() throws Exception {
        var created = applications.create(opportunityId, studentId);
        CountDownLatch loaded = new CountDownLatch(1);
        CountDownLatch approved = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> cancelling = executor.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
                var application = repository.findByIdAndStudentId(created.id(), studentId).orElseThrow();
                loaded.countDown();
                await(approved);
                application.cancel();
            }));
            try {
                assertThat(loaded.await(10, TimeUnit.SECONDS)).isTrue();
                new TransactionTemplate(transactions).executeWithoutResult(status ->
                        repository.findById(created.id()).orElseThrow().updateStatus(ApplicationStatus.APPROVED));
            } finally { approved.countDown(); }
            assertThatThrownBy(() -> cancelling.get(15, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(org.springframework.dao.OptimisticLockingFailureException.class);
        }
        assertThat(applications.getOwned(studentId, created.id()).status()).isEqualTo(ApplicationStatus.APPROVED);
        assertThatThrownBy(() -> applications.cancel(studentId, created.id())).isInstanceOf(BusinessException.class);
    }

    @Test
    void migrationEnforcesUniquePairEvenWhenServiceIsBypassed() {
        var created = applications.create(opportunityId, studentId);
        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO oportunidades.candidatura (aluno_id, oportunidade_id, status, data_candidatura, criado_em, atualizado_em)
                VALUES (:student, :opportunity, 'SUBMITTED', now(), now(), now())
                """).param("student", studentId).param("opportunity", opportunityId).update())
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(jdbc.sql("SELECT version FROM oportunidades.candidatura WHERE id = :id")
                .param("id", created.id()).query(Long.class).single()).isNotNull();
    }

    private void awaitDatabaseLock() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            long waiting = jdbc.sql("""
                    SELECT count(*) FROM pg_stat_activity
                    WHERE datname = current_database() AND wait_event_type = 'Lock'
                    AND query LIKE '%oportunidade%'
                    """).query(Long.class).single();
            if (waiting > 0) return;
            Thread.sleep(20);
        }
        throw new AssertionError("Expected the concurrent transaction to wait for the opportunity lock");
    }

    private void await(CountDownLatch latch) {
        try { if (!latch.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out"); }
        catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }

    private Long opportunity() {
        return jdbc.sql("""
                INSERT INTO oportunidades.oportunidade (titulo, descricao, modalidade, quantidade_vagas,
                    inicio_inscricoes, fim_inscricoes, status, recrutador_id, criado_em, atualizado_em)
                VALUES ('Test opportunity', 'Description', 'INTERNSHIP', 2,
                    now() - interval '1 hour', now() + interval '1 day', 'PUBLISHED', :recruiter, now(), now())
                RETURNING id
                """).param("recruiter", recruiterId).query(Long.class).single();
    }

    private Long student() {
        Long id = user();
        jdbc.sql("""
                INSERT INTO perfil.aluno (usuario_id, matricula, curso, criado_em, atualizado_em)
                VALUES (:id, :registration, 'Computer Science', now(), now())
                """).param("id", id).param("registration", "test-" + id).update();
        return id;
    }

    private Long user() {
        return jdbc.sql("""
                INSERT INTO app_auth.usuario (name, email, senha_hash, active, criado_em, atualizado_em)
                VALUES ('Application test', :email, 'not-a-password', true, now(), now()) RETURNING id
                """).param("email", UUID.randomUUID() + "@example.test").query(Long.class).single();
    }

    private Long count() {
        return jdbc.sql("SELECT count(*) FROM oportunidades.candidatura WHERE aluno_id = :id AND oportunidade_id = :opportunity")
                .param("id", studentId).param("opportunity", opportunityId).query(Long.class).single();
    }
}
