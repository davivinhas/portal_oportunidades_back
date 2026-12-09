package com.example.portal_oportunidades_back.profile.controller;

import com.example.portal_oportunidades_back.exception.GlobalExceptionHandler;
import com.example.portal_oportunidades_back.profile.dto.RecruiterResponse;
import com.example.portal_oportunidades_back.profile.entity.RecruiterType;
import com.example.portal_oportunidades_back.profile.service.RecruiterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

class RecruiterControllerTest {
    private RecruiterService service;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        service = mock(RecruiterService.class);
        mockMvc = standaloneSetup(new RecruiterController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void shouldGetRecruiterProfile() throws Exception {
        when(service.getProfile(10L)).thenReturn(new RecruiterResponse(
                10L, RecruiterType.COMPANY, "Company", true, null, null));

        mockMvc.perform(get("/api/recruiters/10/profile").with(user("test-recruiter")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.organizationName").value("Company"));
    }

    @Test
    void shouldRejectInvalidProfileUpdate() throws Exception {
        mockMvc.perform(put("/api/recruiters/10/profile")
                        .with(user("test-recruiter"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"COMPANY","organizationName":"Company","website":"%s"}
                                """.formatted("x".repeat(256))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.website").exists());
    }

    @Test
    void shouldUpdateRecruiterProfile() throws Exception {
        when(service.updateProfile(any(), any())).thenReturn(new RecruiterResponse(
                10L, RecruiterType.PROFESSOR, "Professor", true, null, null));

        mockMvc.perform(put("/api/recruiters/10/profile")
                        .with(user("test-recruiter"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"PROFESSOR","organizationName":"Professor"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("PROFESSOR"));
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"COMPANY", "ACADEMIC_LEAGUE", "UNIVERSITY_DEPARTMENT", "OTHER", "CUSTOM_TYPE"})
    void requiresOrganizationForNonProfessorTypes(String type) throws Exception {
        mockMvc.perform(put("/api/recruiters/10/profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"" + type + "\",\"organizationName\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.organizationNameValid").value(
                        "Organization name is required unless recruiter type is PROFESSOR"));
        org.mockito.Mockito.verifyNoInteractions(service);
    }

    @Test
    void professorMayOmitOrganization() throws Exception {
        mockMvc.perform(put("/api/recruiters/10/profile")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"PROFESSOR\"}"))
                .andExpect(status().isOk());
        org.mockito.Mockito.verify(service).updateProfile(org.mockito.ArgumentMatchers.eq(10L), any());
    }

}
