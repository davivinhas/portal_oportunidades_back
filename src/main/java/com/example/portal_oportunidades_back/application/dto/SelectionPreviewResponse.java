package com.example.portal_oportunidades_back.application.dto;

import com.example.portal_oportunidades_back.opportunity.entity.SelectionStage;
import java.time.Instant;
import java.util.List;

public record SelectionPreviewResponse(SelectionStage stage, List<SelectionCandidateResponse> selected,
        List<SelectionCandidateResponse> rejected, String confirmationToken, Instant expiresAt) { }
