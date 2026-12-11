package com.districtx.health;

import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {
    private final JdbcTemplate jdbc;

    public HealthController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Health(String status) {}

    @GetMapping("/api/v1/health")
    public ResponseEntity<Health> health() {
        try {
            jdbc.queryForObject("select 1", Integer.class);
            return ResponseEntity.ok(new Health("UP"));
        } catch (DataAccessException unavailable) {
            return ResponseEntity.status(503).body(new Health("DOWN"));
        }
    }
}
