package com.healthbridge.healthbridge.replay;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dlq")
public class DlqController {

    private final DlqService dlqService;

    public DlqController(DlqService dlqService) {
        this.dlqService = dlqService;
    }

    @GetMapping
    public Page<DlqEntry> list(
            @RequestParam(defaultValue = "QUARANTINED") DlqStatus status,
            Pageable pageable) {
        return dlqService.list(status == null ? DlqStatus.QUARANTINED : status, pageable);
    }

    @PostMapping("/{id}/replay")
    public ResponseEntity<Void> replay(@PathVariable String id) {
        dlqService.replay(id);
        return ResponseEntity.accepted().build();
    }
}
