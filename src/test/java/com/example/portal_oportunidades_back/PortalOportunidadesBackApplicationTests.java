package com.example.portal_oportunidades_back;

import com.example.portal_oportunidades_back.opportunity.repository.OpportunityRepository;
import com.example.portal_oportunidades_back.profile.repository.RecruiterRepository;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Optional;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class PortalOportunidadesBackApplicationTests {

    @MockitoBean
    private com.example.portal_oportunidades_back.notification.repository.NotificationRepository notificationRepository;

    @MockitoBean
    private OpportunityRepository opportunityRepository;

    @MockitoBean
    private RecruiterRepository recruiterRepository;

    @MockitoBean
    private com.example.portal_oportunidades_back.profile.repository.StudentRepository studentRepository;

    @MockitoBean
    private com.example.portal_oportunidades_back.profile.repository.ProfessionalExperienceRepository professionalExperienceRepository;

    @MockitoBean
    private com.example.portal_oportunidades_back.auth.repository.UserRepository userRepository;

    @MockitoBean
    private jakarta.persistence.EntityManager entityManager;

    @MockitoBean
    private org.jooq.DSLContext dslContext;

    @MockitoBean
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @MockitoBean
    private com.example.portal_oportunidades_back.application.repository.ApplicationRepository applicationRepository;

    @MockitoBean
    private com.example.portal_oportunidades_back.application.repository.ApplicationSelectionStageRepository applicationSelectionStageRepository;

    @MockitoBean
    private com.example.portal_oportunidades_back.profile.repository.RecruiterFollowRepository recruiterFollowRepository;

    @MockitoBean
    private com.example.portal_oportunidades_back.auth.repository.AdministratorRepository administratorRepository;

    @MockitoBean
    private com.example.portal_oportunidades_back.administration.repository.CatalogItemRepository catalogItemRepository;

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.web.context.WebApplicationContext context;

    @Test
    void cookieLoginRequiresCsrf() throws Exception {
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(context)
                .apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity()).build();
        var login = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/auth/login")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"email\":\"user@example.com\",\"password\":\"password\"}");
        mvc.perform(login).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        var csrf = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/auth/csrf"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andReturn();
        var body = csrf.getResponse().getContentAsString();
        var matcher = java.util.regex.Pattern.compile("\"token\":\"([^\"]+)\"").matcher(body);
        org.junit.jupiter.api.Assertions.assertTrue(matcher.find());
        var user = org.mockito.Mockito.mock(com.example.portal_oportunidades_back.auth.entity.User.class);
        org.mockito.Mockito.when(user.isActive()).thenReturn(true);
        org.mockito.Mockito.when(user.getId()).thenReturn(42L);
        org.mockito.Mockito.when(user.getPasswordHash()).thenReturn(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode("password"));
        org.mockito.Mockito.when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(java.util.Optional.of(user));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/auth/login")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"email\":\"user@example.com\",\"password\":\"password\"}")
                .cookie(csrf.getResponse().getCookie("XSRF-TOKEN")).header("X-XSRF-TOKEN", matcher.group(1)))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isNoContent())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Set-Cookie", org.hamcrest.Matchers.containsString("HttpOnly")));
    }

    @Test
    void onlyAdministratorCanAuthorizeRecruiter() throws Exception {
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(context)
                .apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity()).build();
        var endpoint = "/api/admin/recruiters/42/authorization";
        var csrf = org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(endpoint).with(csrf))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(endpoint).with(csrf)
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user("42").roles("RECRUITER")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        org.mockito.Mockito.verify(recruiterRepository, org.mockito.Mockito.never()).findById(org.mockito.ArgumentMatchers.any());
        var recruiter = new com.example.portal_oportunidades_back.profile.entity.Recruiter(
                org.mockito.Mockito.mock(com.example.portal_oportunidades_back.auth.entity.User.class),
                com.example.portal_oportunidades_back.profile.entity.RecruiterType.COMPANY, "Example", false);
        org.mockito.Mockito.when(recruiterRepository.findById(42L)).thenReturn(java.util.Optional.of(recruiter));
        org.mockito.Mockito.when(transactionManager.getTransaction(org.mockito.ArgumentMatchers.any()))
                .thenReturn(org.mockito.Mockito.mock(org.springframework.transaction.TransactionStatus.class));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(endpoint).with(csrf)
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user("1").roles("ADMIN")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isNoContent());
        org.junit.jupiter.api.Assertions.assertTrue(recruiter.isAuthorized());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(endpoint)
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user("1").roles("ADMIN")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
    }

    @Test
    void contextLoads() {
    }

    @Test
    void currentUserRequiresValidCookieAndReturnsCurrentRoles() throws Exception {
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(context)
                .apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity()).build();
        var get = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/auth/me");
        mvc.perform(get).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/auth/me")
                .cookie(new jakarta.servlet.http.Cookie("access_token", "invalid")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());

        var user = org.mockito.Mockito.mock(com.example.portal_oportunidades_back.auth.entity.User.class);
        org.mockito.Mockito.when(user.getId()).thenReturn(42L);
        org.mockito.Mockito.when(user.getEmail()).thenReturn("user@example.com");
        org.mockito.Mockito.when(user.isActive()).thenReturn(true);
        org.mockito.Mockito.when(user.getPasswordHash()).thenReturn(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode("password"));
        org.mockito.Mockito.when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(java.util.Optional.of(user));
        org.mockito.Mockito.when(userRepository.findById(42L)).thenReturn(java.util.Optional.of(user));
        org.mockito.Mockito.when(studentRepository.existsById(42L)).thenReturn(true);
        org.mockito.Mockito.when(administratorRepository.existsById(42L)).thenReturn(true);
        org.mockito.Mockito.when(transactionManager.getTransaction(org.mockito.ArgumentMatchers.any()))
                .thenReturn(org.mockito.Mockito.mock(org.springframework.transaction.TransactionStatus.class));
        var service = context.getBean(com.example.portal_oportunidades_back.auth.service.AuthenticationService.class);
        var token = service.login(new com.example.portal_oportunidades_back.auth.dto.LoginRequest("user@example.com", "password")).accessToken();
        var cookie = new jakarta.servlet.http.Cookie("access_token", token);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/auth/me").cookie(cookie))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control", "no-store"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.id").value(42))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.email").value("user@example.com"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.roles[0]").value("ADMIN"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.roles[1]").value("STUDENT"));
        org.mockito.Mockito.when(studentRepository.existsById(42L)).thenReturn(false);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/auth/me").cookie(cookie))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.roles.length()").value(1));
        org.mockito.Mockito.when(user.isActive()).thenReturn(false);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/auth/me").cookie(cookie))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());
    }

    @Test
    void candidateManagementRequiresMatchingRecruiterRole() throws Exception {
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(context)
                .apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity()).build();
        String endpoint = "/api/recruiters/42/opportunities/1/applications";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(endpoint))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(endpoint)
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user("42").roles("STUDENT")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(endpoint)
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user("43").roles("RECRUITER")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        org.mockito.Mockito.verify(opportunityRepository, org.mockito.Mockito.never())
                .findByIdAndDeletedAtIsNull(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void candidateProfileRequiresMatchingRecruiterAndOwnedApplication() throws Exception {
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(context)
                .apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity()).build();
        String endpoint = "/api/recruiters/42/opportunities/1/applications/10/candidate";
        mvc.perform(get(endpoint)).andExpect(status().isUnauthorized());
        mvc.perform(get(endpoint).with(user("2").roles("STUDENT"))).andExpect(status().isForbidden());
        mvc.perform(get(endpoint).with(user("43").roles("RECRUITER"))).andExpect(status().isForbidden());
        verifyNoInteractions(applicationRepository, professionalExperienceRepository, studentRepository);

        var recruiter = mock(com.example.portal_oportunidades_back.profile.entity.Recruiter.class);
        var opportunity = mock(com.example.portal_oportunidades_back.opportunity.entity.Opportunity.class);
        when(opportunityRepository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(opportunity));
        when(opportunity.getRecruiter()).thenReturn(recruiter);
        when(opportunity.belongsTo(42L)).thenReturn(false);
        mvc.perform(get(endpoint).with(user("42").roles("RECRUITER"))).andExpect(status().isForbidden());
        when(opportunity.belongsTo(42L)).thenReturn(true);
        when(recruiter.isAuthorized()).thenReturn(false);
        mvc.perform(get(endpoint).with(user("42").roles("RECRUITER"))).andExpect(status().isForbidden());
        verifyNoInteractions(applicationRepository, professionalExperienceRepository, studentRepository);

        when(recruiter.isAuthorized()).thenReturn(true);
        // A missing application or one belonging to a different opportunity must not disclose a profile.
        mvc.perform(get(endpoint).with(user("42").roles("RECRUITER"))).andExpect(status().isNotFound());
        verifyNoInteractions(professionalExperienceRepository, studentRepository);

        var application = mock(com.example.portal_oportunidades_back.opportunity.entity.Application.class);
        var student = mock(com.example.portal_oportunidades_back.profile.entity.Student.class);
        var account = mock(com.example.portal_oportunidades_back.auth.entity.User.class);
        when(applicationRepository.findByIdAndOpportunityId(10L, 1L)).thenReturn(Optional.of(application));
        when(application.getStudent()).thenReturn(student);
        when(student.getId()).thenReturn(2L);
        when(student.getUser()).thenReturn(account);
        when(account.getName()).thenReturn("Candidate");
        when(account.getEmail()).thenReturn("candidate@example.test");
        when(student.getRegistrationNumber()).thenReturn("private-registration");
        when(student.getPhone()).thenReturn("private-phone");
        when(studentRepository.findById(2L)).thenReturn(Optional.of(student));
        var experience = mock(com.example.portal_oportunidades_back.profile.entity.ProfessionalExperience.class);
        when(experience.getPosition()).thenReturn("Research assistant");
        when(professionalExperienceRepository.findAllByStudentIdOrderByStartDateDescIdAsc(2L)).thenReturn(List.of(experience));
        when(transactionManager.getTransaction(any())).thenReturn(mock(org.springframework.transaction.TransactionStatus.class));
        mvc.perform(get(endpoint).with(user("42").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.name").value("Candidate"))
                .andExpect(jsonPath("$.email").value("candidate@example.test"))
                .andExpect(jsonPath("$.registrationNumber").doesNotExist())
                .andExpect(jsonPath("$.phone").doesNotExist())
                .andExpect(jsonPath("$.experiences[0].position").value("Research assistant"));

        // The student's existing private profile remains available only to its owner.
        mvc.perform(get("/api/students/2/profile").with(user("2").roles("STUDENT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.registrationNumber").value("private-registration"));
        mvc.perform(get("/api/students/2/profile").with(user("3").roles("STUDENT")))
                .andExpect(status().isForbidden());
    }

    @Test
    void removedPublicStudentEndpointNeverReturnsProfileData() throws Exception {
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(context)
                .apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity()).build();
        mvc.perform(get("/api/public/students/2")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/public/students/2").with(user("42").roles("RECRUITER")))
                .andExpect(status().isNotFound());
        verifyNoInteractions(studentRepository, professionalExperienceRepository);
    }

    @Test
    void selectionEndpointsEnforceRolesAndRetireIndividualMutations() throws Exception {
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(context)
                .apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity()).build();
        String endpoint = "/api/recruiters/42/opportunities/1/selection";
        mvc.perform(get(endpoint)).andExpect(status().isUnauthorized());
        mvc.perform(get(endpoint).with(user("42").roles("STUDENT"))).andExpect(status().isForbidden());
        mvc.perform(get(endpoint).with(user("43").roles("RECRUITER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/students/2/applications/10/selection").with(user("3").roles("STUDENT")))
                .andExpect(status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(endpoint + "/confirm")
                        .with(user("42").roles("RECRUITER")).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"selectedApplicationIds\":[],\"confirmationToken\":\"invalid\"}"))
                .andExpect(status().isForbidden());
        var csrfResponse = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse();
        var token = java.util.regex.Pattern.compile("\"token\":\"([^\"]+)\"").matcher(csrfResponse.getContentAsString());
        org.junit.jupiter.api.Assertions.assertTrue(token.find());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(
                        "/api/recruiters/42/opportunities/1/applications/10/status")
                        .with(user("42").roles("RECRUITER"))
                        .cookie(csrfResponse.getCookie("XSRF-TOKEN")).header("X-XSRF-TOKEN", token.group(1))
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("{\"status\":\"APPROVED\"}"))
                .andExpect(status().isNotFound());
        verifyNoInteractions(opportunityRepository, applicationRepository);
    }

}
