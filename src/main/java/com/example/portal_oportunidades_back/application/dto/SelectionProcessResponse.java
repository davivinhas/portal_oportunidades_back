package com.example.portal_oportunidades_back.application.dto;

import com.example.portal_oportunidades_back.opportunity.entity.SelectionStage;
import java.util.List;

public record SelectionProcessResponse(Long opportunityId, SelectionStage stage, List<SelectionStage> stages,
        boolean registrationsClosed, boolean canConclude, long eligibleCount) { }
