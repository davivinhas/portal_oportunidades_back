package com.example.portal_oportunidades_back.profile.controller;

import com.example.portal_oportunidades_back.profile.dto.RecruiterResponse;
import com.example.portal_oportunidades_back.profile.service.RecruiterService;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PublicProfileController {
    private final RecruiterService recruiters;
    public PublicProfileController(RecruiterService recruiters) {
        this.recruiters = recruiters;
    }

    @GetMapping("/api/public/recruiters/{recruiterId}")
    @Operation(summary = "Get a public recruiter profile")
    public RecruiterResponse recruiter(@PathVariable Long recruiterId) {
        return recruiters.getPublicProfile(recruiterId);
    }

}
