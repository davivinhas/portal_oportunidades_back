package com.example.portal_oportunidades_back.application.dto;

import jakarta.validation.constraints.*;
import java.util.List;

public record SelectionConfirmationRequest(
        @NotNull @Size(max = 10000) List<@NotNull @Positive Long> selectedApplicationIds,
        @NotBlank @Size(max = 200) String confirmationToken) { }
