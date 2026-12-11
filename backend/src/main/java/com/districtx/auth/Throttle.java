package com.districtx.auth;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.scheduling.annotation.*;

@Component
@EnableScheduling
class Throttle {
    private final JdbcTemplate db;
    Throttle(JdbcTemplate db) { this.db = db; }

    // Called before the identity transaction so failures still count.
    void hit(String scope, String value, int max) {
        int count = db.queryForObject("""
            insert into auth_throttle values (?,1,now()+interval '10 minutes')
            on conflict(bucket) do update set
            hits=case when auth_throttle.until_at<=now() then 1 else least(auth_throttle.hits+1,1000) end,
            until_at=case when auth_throttle.until_at<=now() then excluded.until_at else auth_throttle.until_at end
            returning hits
            """, Integer.class, Tokens.digest(scope+":"+value));
        if (count>max) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Try again later");
    }
    @Scheduled(fixedDelay=600000) void clean() {
        db.update("delete from auth_throttle where until_at<=now()");
        db.update("delete from account_challenge where expires_at<=now()");
        db.update("delete from login_session where expires_at<=now()");
    }
}
