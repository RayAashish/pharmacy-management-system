package com.raysi.pharmaflow.compliance.controller;

import com.raysi.pharmaflow.compliance.dto.RevisionDtos;
import com.raysi.pharmaflow.compliance.service.UniversalRevisionService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/revisions")
public class RevisionController {

    private final UniversalRevisionService revisionService;

    public RevisionController(UniversalRevisionService revisionService) {
        this.revisionService = revisionService;
    }

    @GetMapping("/{entityType}/{entityId}")
    public RevisionDtos.RevisionPageDto getEntityRevisions(
            @PathVariable String entityType,
            @PathVariable String entityId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size
    ) {
        return revisionService.getRevisions(entityType, entityId, page, size);
    }

    @GetMapping("/recent")
    public RevisionDtos.RevisionPageDto getRecentRevisions(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size
    ) {
        return revisionService.getRecentRevisions(page, size);
    }
}
