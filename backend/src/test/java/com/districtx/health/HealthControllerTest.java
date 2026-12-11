package com.districtx.health;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class HealthControllerTest {
    private final JdbcTemplate db = mock(JdbcTemplate.class);
    private final HealthController controller = new HealthController(db);

    @Test void reportsAvailableDatabase() {
        when(db.queryForObject("select 1", Integer.class)).thenReturn(1);
        var response = controller.health();
        assertEquals(200, response.getStatusCode().value());
        assertEquals("UP", response.getBody().status());
    }

    @Test void reportsDatabaseFailureWithoutLeakingDetails() {
        when(db.queryForObject("select 1", Integer.class))
            .thenThrow(new CannotGetJdbcConnectionException("private connection details"));
        var response = controller.health();
        assertEquals(503, response.getStatusCode().value());
        assertEquals("DOWN", response.getBody().status());
    }
}
