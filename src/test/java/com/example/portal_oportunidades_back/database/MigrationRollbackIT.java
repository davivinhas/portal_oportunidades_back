package com.example.portal_oportunidades_back.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.UUID;
import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.*;

@Testcontainers
class MigrationRollbackIT {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");
    private Connection connection;
    private Liquibase liquibase;

    @BeforeEach
    void migrateIsolatedDatabase() throws Exception {
        String database = "rollback_" + UUID.randomUUID().toString().replace("-", "");
        try (var admin = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                var statement = admin.createStatement()) {
            statement.execute("CREATE DATABASE " + database);
        }
        connection = DriverManager.getConnection(
                "jdbc:postgresql://" + postgres.getHost() + ":" + postgres.getMappedPort(5432) + "/" + database,
                postgres.getUsername(), postgres.getPassword());
        liquibase = new Liquibase("db/changelog/db.changelog-master.yaml", new ClassLoaderResourceAccessor(),
                new JdbcConnection(connection));
        liquibase.update(new Contexts(), new LabelExpression());
        sql("UPDATE databasechangelog SET tag='before-profile' WHERE id='20261127-application-status-history-and-selection-stages'");
        connection.commit();
    }

    @AfterEach
    void close() throws Exception {
        if (liquibase != null) liquibase.close();
        else if (connection != null) connection.close();
    }

    @Test
    void rollbackRestoresSearchAndPreservesProfessorWithoutOrganization() throws Exception {
        seedProfessorAndOpportunity();
        liquibase.rollback("before-profile", new Contexts(), new LabelExpression());
        assertThat(scalar("SELECT count(*) FROM perfil.recrutador WHERE nome_organizacao IS NULL")).isEqualTo("1");
        assertThat(scalar("SELECT is_nullable FROM information_schema.columns WHERE table_schema='perfil' AND table_name='recrutador' AND column_name='nome_organizacao'"))
                .isEqualTo("YES");
        assertThat(scalar("SELECT count(*) FROM oportunidades.oportunidade WHERE search_vector @@ plainto_tsquery('portuguese', 'Research')"))
                .isEqualTo("1");
        assertThat(scalar("SELECT to_regclass('oportunidades.idx_oportunidade_search_vector')::text"))
                .isEqualTo("oportunidades.idx_oportunidade_search_vector");
        assertThat(scalar("SELECT data_type FROM information_schema.columns WHERE table_schema='perfil' AND table_name='recrutador' AND column_name='tipo'"))
                .isEqualTo("USER-DEFINED");
        liquibase.update(new Contexts(), new LabelExpression());
        assertThat(scalar("SELECT count(*) FROM perfil.recrutador WHERE nome_organizacao IS NULL")).isEqualTo("1");
        assertThat(scalar("SELECT count(*) FROM catalogo.item")).isEqualTo("11");
    }

    @Test
    void rollbackRestoresNotNullWhenAllOrganizationsArePresent() throws Exception {
        seedProfessorAndOpportunity();
        sql("UPDATE perfil.recrutador SET nome_organizacao = 'Research group'");
        connection.commit();
        liquibase.rollback("before-profile", new Contexts(), new LabelExpression());
        assertThat(scalar("SELECT is_nullable FROM information_schema.columns WHERE table_schema='perfil' AND table_name='recrutador' AND column_name='nome_organizacao'"))
                .isEqualTo("NO");
        liquibase.update(new Contexts(), new LabelExpression());
    }

    @ParameterizedTest
    @ValueSource(strings = {"modality", "recruiter"})
    void rollbackRejectsUsedCustomCodesWithoutLosingData(String category) throws Exception {
        seedProfessorAndOpportunity();
        if (category.equals("modality")) {
            sql("INSERT INTO catalogo.item (categoria,codigo,rotulo) VALUES ('OPPORTUNITY_MODALITY','CUSTOM','Custom')");
            sql("UPDATE oportunidades.oportunidade SET modalidade='CUSTOM'");
        } else {
            sql("INSERT INTO catalogo.item (categoria,codigo,rotulo) VALUES ('RECRUITER_TYPE','CUSTOM','Custom')");
            sql("UPDATE perfil.recrutador SET tipo='CUSTOM', nome_organizacao='Custom organization'");
        }
        connection.commit();
        assertThatThrownBy(() -> liquibase.rollback("before-profile", new Contexts(), new LabelExpression()))
                .hasStackTraceContaining("Catalog rollback blocked");
        connection.rollback();
        assertThat(scalar("SELECT count(*) FROM catalogo.item WHERE codigo='CUSTOM'")).isEqualTo("1");
        assertThat(scalar("SELECT count(*) FROM oportunidades.oportunidade")).isEqualTo("1");
        if (category.equals("modality")) {
            assertThat(scalar("SELECT modalidade FROM oportunidades.oportunidade")).isEqualTo("CUSTOM");
            sql("UPDATE oportunidades.oportunidade SET modalidade='OTHER'");
        } else {
            assertThat(scalar("SELECT tipo FROM perfil.recrutador")).isEqualTo("CUSTOM");
            sql("UPDATE perfil.recrutador SET tipo='OTHER'");
        }
        connection.commit();
        liquibase.rollback("before-profile", new Contexts(), new LabelExpression());
    }

    @Test
    void upgradePreservesFinalResultsAndLegacyStageDefinitions() throws Exception {
        seedProfessorAndOpportunity();
        sql("""
                INSERT INTO app_auth.usuario (id,name,email,senha_hash,active,criado_em,atualizado_em)
                VALUES (2,'Student','student@example.test','not-a-password',true,now(),now());
                INSERT INTO perfil.aluno (usuario_id,matricula,curso,criado_em,atualizado_em)
                VALUES (2,'123','Computer Science',now(),now());
                INSERT INTO oportunidades.candidatura
                    (id,aluno_id,oportunidade_id,status,selection_stage,data_candidatura,criado_em,atualizado_em)
                SELECT 1,2,id,'APPROVED','FINALIZED',now(),now(),now() FROM oportunidades.oportunidade;
                INSERT INTO oportunidades.etapa_seletiva_candidatura (candidatura_id,nome,ordem)
                VALUES (1,'Legacy review',1);
                """);
        connection.commit();
        liquibase.rollback(2, new Contexts(), new LabelExpression());
        liquibase.update(new Contexts(), new LabelExpression());
        assertThat(scalar("SELECT status::text FROM oportunidades.candidatura WHERE id=1")).isEqualTo("APPROVED");
        assertThat(scalar("SELECT selection_stage FROM oportunidades.candidatura WHERE id=1")).isEqualTo("FINALIZED");
        assertThat(scalar("SELECT nome FROM oportunidades.etapa_seletiva_candidatura WHERE candidatura_id=1")).isEqualTo("Legacy review");
    }

    @Test
    void selectionRollbackRefusesToDiscardProgressedSelections() throws Exception {
        seedProfessorAndOpportunity();
        sql("UPDATE oportunidades.oportunidade SET selection_stage='INTERVIEW',registrations_closed_at=now()");
        connection.commit();
        assertThatThrownBy(() -> liquibase.rollback(2, new Contexts(), new LabelExpression()))
                .hasStackTraceContaining("Selection rollback blocked");
        connection.rollback();
        assertThat(scalar("SELECT selection_stage FROM oportunidades.oportunidade")).isEqualTo("INTERVIEW");
    }

    @Test
    void notificationRollbackProtectsDeliveredNoticesAndPreservesLegacyRows() throws Exception {
        seedProfessorAndOpportunity();
        sql("""
                INSERT INTO oportunidades.notificacao
                    (usuario_id,titulo,mensagem,data_envio,lida,criado_em,atualizado_em,event_key,kind)
                VALUES (1,'Legacy','Legacy notice',now(),false,now(),now(),NULL,NULL),
                       (1,'Notice','Delivered notice',now(),false,now(),now(),'event:1','APPLICATION_APPROVED');
                """);
        connection.commit();
        assertThatThrownBy(() -> liquibase.rollback(1, new Contexts(), new LabelExpression()))
                .hasStackTraceContaining("Rollback blocked: in-app notifications exist");
        connection.rollback();
        assertThat(scalar("SELECT count(*) FROM oportunidades.notificacao")).isEqualTo("2");
        sql("DELETE FROM oportunidades.notificacao WHERE event_key IS NOT NULL");
        connection.commit();
        liquibase.rollback(1, new Contexts(), new LabelExpression());
        assertThat(scalar("SELECT mensagem FROM oportunidades.notificacao")).isEqualTo("Legacy notice");
        liquibase.update(new Contexts(), new LabelExpression());
        assertThat(scalar("SELECT count(*) FROM oportunidades.notificacao")).isEqualTo("1");
    }

    private void seedProfessorAndOpportunity() throws Exception {
        sql("""
                INSERT INTO app_auth.usuario (id,name,email,senha_hash,active,criado_em,atualizado_em)
                VALUES (1,'Professor','professor@example.test','not-a-password',true,now(),now());
                INSERT INTO perfil.recrutador (usuario_id,tipo,nome_organizacao,autorizado,criado_em,atualizado_em)
                VALUES (1,'PROFESSOR',NULL,true,now(),now());
                INSERT INTO oportunidades.oportunidade
                    (titulo,descricao,modalidade,quantidade_vagas,inicio_inscricoes,fim_inscricoes,status,recrutador_id,criado_em,atualizado_em)
                VALUES ('Research opportunity','Research description','INTERNSHIP',1,now(),now()+interval '1 day','PUBLISHED',1,now(),now());
                """);
        connection.commit();
    }

    private void sql(String sql) throws Exception {
        try (var statement = connection.createStatement()) { statement.execute(sql); }
    }

    private String scalar(String sql) throws Exception {
        try (var statement = connection.createStatement(); var result = statement.executeQuery(sql)) {
            assertThat(result.next()).isTrue();
            return result.getString(1);
        }
    }
}
