package com.districtx.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/events")
class Events {
    record Session(long id,Instant startsAt,Instant endsAt,Instant opensAt,Instant closesAt,boolean cancelled) {}
    record Programme(String organizer,String rules,int minimumAge,List<Session> sessions) {}
    record Tier(long id,String label,BigDecimal price,BigDecimal effectivePrice,Instant earlyUntil,int remaining,String status) {}
    private final JdbcTemplate db;
    Events(JdbcTemplate db) {this.db=db;}

    @Scheduled(fixedDelayString="PT6H")
    void refresh() {db.execute("select extend_demo_events()");}

    @GetMapping("/listings/{id}") Programme programme(@PathVariable long id) {
        var info=db.queryForList("""
            select o.name,p.rules,p.minimum_age from event_programme p join organizer o on o.id=p.organizer_id
            where p.listing_id=?
            """,id);
        if(info.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var sessions=db.query("""
            select id,starts_at,ends_at,opens_at,closes_at,cancelled from event_session
            where listing_id=? and ends_at>now() order by starts_at,id
            """,(r,i)->new Session(r.getLong(1),r.getTimestamp(2).toInstant(),r.getTimestamp(3).toInstant(),
            r.getTimestamp(4).toInstant(),r.getTimestamp(5).toInstant(),r.getBoolean(6)),id);
        var p=info.getFirst();
        return new Programme((String)p.get("name"),(String)p.get("rules"),((Number)p.get("minimum_age")).intValue(),sessions);
    }

    @GetMapping("/sessions/{id}/tiers") List<Tier> tiers(@PathVariable long id) {
        var tiers=db.query("""
            select id,label,price,effective_price,early_until,remaining,sale_status from event_ticket_inventory
            where session_id=? order by effective_price,id
            """,(r,i)->new Tier(r.getLong(1),r.getString(2),r.getBigDecimal(3),r.getBigDecimal(4),
            r.getTimestamp(5)==null?null:r.getTimestamp(5).toInstant(),r.getInt(6),r.getString(7)),id);
        if(tiers.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return tiers;
    }
}
