package com.example.portal_oportunidades_back.application.dto;

import com.example.portal_oportunidades_back.opportunity.entity.*;
import java.util.List;

public record ApplicationSelectionResponse(SelectionStage stage, ApplicationStatus status,
        SelectionStage opportunityStage, List<SelectionStage> stages) { }
