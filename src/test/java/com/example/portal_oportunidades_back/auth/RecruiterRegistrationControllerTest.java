package com.example.portal_oportunidades_back.auth;

import com.example.portal_oportunidades_back.auth.controller.AuthenticationController;
import com.example.portal_oportunidades_back.auth.service.AuthenticationService;
import com.example.portal_oportunidades_back.auth.service.RegistrationService;
import com.example.portal_oportunidades_back.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class RecruiterRegistrationControllerTest {
    private final RegistrationService registration = mock(RegistrationService.class);
    private final org.springframework.test.web.servlet.MockMvc mvc = standaloneSetup(
            new AuthenticationController(mock(AuthenticationService.class), registration, false, "Lax"))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @ParameterizedTest
    @ValueSource(strings = {"COMPANY", "ACADEMIC_LEAGUE", "UNIVERSITY_DEPARTMENT", "OTHER", "CUSTOM_TYPE"})
    void rejectsMissingOrganizationBeforeRegistration(String type) throws Exception {
        mvc.perform(post("/api/auth/register/recruiter").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Recruiter","email":"recruiter@example.test","password":"password1","type":"%s"}
                                """.formatted(type)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.organizationNameValid").exists());
        verifyNoInteractions(registration);
    }

    @Test
    void allowsProfessorWithoutOrganization() throws Exception {
        mvc.perform(post("/api/auth/register/recruiter").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Professor","email":"professor@example.test","password":"password1","type":"PROFESSOR"}
                                """))
                .andExpect(status().isCreated());
        verify(registration).registerRecruiter(any());
    }
}
