package com.tcagent.controller;

import com.tcagent.model.SystemMetrics;
import com.tcagent.service.MetricsCollectorService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/health")
@RequiredArgsConstructor
public class HealthController {
    
    private final MetricsCollectorService metricsCollectorService;

    @GetMapping
    public ResponseEntity<Map<String, Object>> healthCheck() {
        Map<String, Object> health = new HashMap<>();
        try {
            SystemMetrics metrics = metricsCollectorService.collectMetrics();
            health.put("status", "UP");
            health.put("hostId", metrics.getHostId());
            health.put("osName", metrics.getOsName());
            health.put("osVersion", metrics.getOsVersion());
            return ResponseEntity.ok(health);
        } catch (Exception e) {
            health.put("status", "DOWN");
            health.put("error", e.getMessage());
            return ResponseEntity.internalServerError().body(health);
        }
    }
} 