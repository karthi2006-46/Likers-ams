package com.likers.ams.settings.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.settings.BusinessSettingsService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Admin-only Business Settings API. No UI yet (Policy 4.10). */
@RestController
@RequestMapping("/api/v1/admin/business-settings")
@PreAuthorize("hasRole('ADMIN')")
public class BusinessSettingsController {
    private final BusinessSettingsService businessSettingsService;

    public BusinessSettingsController(BusinessSettingsService businessSettingsService) {
        this.businessSettingsService = businessSettingsService;
    }

    @GetMapping
    public List<BusinessSettingResponse> list() {
        return businessSettingsService.list();
    }

    @PutMapping("/{key}")
    public BusinessSettingResponse update(
            @PathVariable String key,
            @Valid @RequestBody BusinessSettingUpdateRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return businessSettingsService.update(key, request.value(), actor.getEmployeeId(), request.reason());
    }

    @GetMapping("/{key}/history")
    public List<BusinessSettingHistoryResponse> history(@PathVariable String key) {
        return businessSettingsService.history(key);
    }
}
