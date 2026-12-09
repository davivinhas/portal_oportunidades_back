package com.example.portal_oportunidades_back.application.controller;

import com.example.portal_oportunidades_back.application.dto.*;
import com.example.portal_oportunidades_back.application.service.OpportunitySelectionService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/recruiters/{recruiterId}/opportunities/{opportunityId}/selection")
public class OpportunitySelectionController {
    private final OpportunitySelectionService service;
    public OpportunitySelectionController(OpportunitySelectionService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "Get the fixed selection stages, current stage and eligibility count")
    public ResponseEntity<SelectionProcessResponse> get(@PathVariable Long recruiterId, @PathVariable Long opportunityId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.get(recruiterId, opportunityId));
    }

    @PostMapping("/registrations/close")
    @Operation(summary = "Close registrations while keeping candidate selection available")
    public SelectionProcessResponse close(@PathVariable Long recruiterId, @PathVariable Long opportunityId) {
        return service.closeRegistrations(recruiterId, opportunityId);
    }

    @PostMapping("/preview")
    @Operation(summary = "Preview all candidates advanced/approved and rejected across every page",
            description = "Confirmation expires after five minutes. An empty selection rejects every active candidate in the current stage.")
    public ResponseEntity<SelectionPreviewResponse> preview(@PathVariable Long recruiterId, @PathVariable Long opportunityId,
            @Valid @RequestBody SelectionRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.preview(recruiterId, opportunityId, request));
    }

    @PostMapping("/confirm")
    @Operation(summary = "Atomically conclude the current stage using an unchanged preview")
    public SelectionProcessResponse confirm(@PathVariable Long recruiterId, @PathVariable Long opportunityId,
            @Valid @RequestBody SelectionConfirmationRequest request) {
        return service.confirm(recruiterId, opportunityId, request);
    }
}
