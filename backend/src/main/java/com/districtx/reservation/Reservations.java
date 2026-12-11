package com.districtx.reservation;

import com.districtx.auth.Tokens.Identity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Service
class ReservationService {
    private final JdbcTemplate db;
    private final TransactionTemplate transactions;
    private final int seconds;
    ReservationService(JdbcTemplate db,TransactionTemplate transactions,@Value("${districtx.hold-seconds:300}") int seconds) {
        this.db=db;this.transactions=transactions;this.seconds=seconds;
        if(seconds<1||seconds>900) throw new IllegalArgumentException("Hold lifetime must be 1–900 seconds");
    }
    private void lock() {
        // One short serialization point for M6 holds. PostgreSQL owns this across all application instances.
        db.execute("select pg_advisory_xact_lock(784219)");
    }
    private void expire() {
        db.update("""
            update reservation r set status='EXPIRED' where status='RESERVED'
            and (expires_at<=clock_timestamp() or exists(
              select 1 from reservation_item i join admission_tier t on t.id=i.tier_id
              join event_session s on s.id=t.session_id
              where i.reservation_id=r.id and s.cancelled) or exists(
              select 1 from reservation_item i join activity_slot a on a.id=i.slot_id
              where i.reservation_id=r.id and a.cancelled) or exists(
              select 1 from reservation_item i join movie_show m on m.id=i.show_id where i.reservation_id=r.id and m.cancelled))
            """);
    }
    @Scheduled(fixedDelay=1000)
    public void cleanup() {transactions.executeWithoutResult(s->{lock();expire();});}
    private static ResponseStatusException conflict(String message) {return new ResponseStatusException(HttpStatus.CONFLICT,message);}
    private Map<String,Object> read(UUID owner,UUID id) {
        var rows=db.queryForList("select id,status,expires_at,total,clock_timestamp() as server_time from reservation where id=? and owner_id=?",id,owner);
        if(rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var row=rows.getFirst();
        row.put("items",db.queryForList("select show_id,seat_id,tier_id,slot_id,quantity,unit_price from reservation_item where reservation_id=?",id));
        return row;
    }
    public Map<String,Object> get(UUID owner,UUID id,boolean cancel) {
        return transactions.execute(s->{
            lock();expire();
            if(cancel) db.update("update reservation set status='CANCELLED' where id=? and owner_id=? and status='RESERVED'",id,owner);
            return read(owner,id);
        });
    }
    public Map<String,Object> reserve(UUID owner,ReservationApi.Request request) {
        var seats=request.seatIds().stream().sorted().toList();
        if((request.tierId()!=null?1:0)+(request.showId()!=null?1:0)+(request.slotId()!=null?1:0)!=1 || seats.size()!=new HashSet<>(seats).size()
            || (request.showId()!=null&&(seats.isEmpty()||request.quantity()!=1))
            || (request.showId()==null&&!seats.isEmpty()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose cinema seats, an event tier, or a table/court slot");
        String fingerprint=request.showId()+":"+seats+":"+request.tierId()+":"+request.quantity()+(request.slotId()==null?"":":slot:"+request.slotId());
        return transactions.execute(tx->{
            lock();expire();
            // Serializes account deletion against hold creation.
            if(db.queryForList("select id from account where id=? for update",UUID.class,owner).isEmpty())
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
            var prior=db.queryForList("select id,request_body from reservation where owner_id=? and request_key=?",owner,request.key());
            if(!prior.isEmpty()) {
                if(!fingerprint.equals(prior.getFirst().get("request_body"))) throw conflict("Request key already used for a different selection");
                return read(owner,(UUID)prior.getFirst().get("id"));
            }
            if(db.queryForObject("select count(*) from reservation where owner_id=? and status='RESERVED'",Integer.class,owner)>=3)
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Release an existing reservation first");
            UUID id=UUID.randomUUID();
            db.update("insert into reservation(id,owner_id,request_key,request_body,expires_at) values(?,?,?,?,clock_timestamp()+make_interval(secs=>?))",
                id,owner,request.key(),fingerprint,seconds);
            if(request.showId()!=null) {
                var shows=db.queryForList("select id from movie_show where id=? and not cancelled and starts_at>clock_timestamp() for update",Long.class,request.showId());
                if(shows.isEmpty()) throw conflict("Show has started or is unavailable");
                for(long seat:seats) {
                    int added=db.update("""
                        insert into reservation_item(reservation_id,show_id,seat_id,quantity,unit_price)
                        select ?,show_id,seat_id,1,price_inr from show_seat where show_id=? and seat_id=? and status='AVAILABLE'
                        """,id,request.showId(),seat);
                    if(added!=1) throw conflict("A selected seat is unavailable");
                    db.update("update show_seat set status='HELD',reservation_id=? where show_id=? and seat_id=?",id,request.showId(),seat);
                }
                db.update("update reservation set expires_at=least(expires_at,(select starts_at from movie_show where id=?)) where id=?",request.showId(),id);
            } else if(request.slotId()!=null) {
                var slots=db.queryForList("""
                    select a.id,a.price,a.starts_at,b.capacity from activity_slot a
                    join bookable_resource b on b.id=a.resource_id
                    join listing l on l.id=a.listing_id
                    where a.id=? and l.mode='DEMO' and not a.cancelled and b.active and a.starts_at>clock_timestamp() for update of a
                    """,request.slotId());
                if(slots.isEmpty())throw conflict("Slot is unavailable or has started");
                var slot=slots.getFirst();
                if(request.quantity()>((Number)slot.get("capacity")).intValue())throw conflict("Party exceeds table or court capacity");
                if(db.queryForObject("select count(*) from reservation_item i join reservation r on r.id=i.reservation_id where i.slot_id=? and r.status IN ('RESERVED','CONFIRMED')",Integer.class,request.slotId())>0)
                    throw conflict("This slot is already reserved");
                // Price is for the entire resource; quantity records guests/players.
                db.update("insert into reservation_item(reservation_id,slot_id,quantity,unit_price) values(?,?,?,?)",id,request.slotId(),request.quantity(),slot.get("price"));
                db.update("update reservation set expires_at=least(expires_at,?) where id=?",slot.get("starts_at"),id);
            } else {
                var sessions=db.queryForList("""
                    select s.id from event_session s join admission_tier t on t.session_id=s.id
                    join listing l on l.id=s.listing_id
                    where t.id=? and l.mode='DEMO' for update of s
                    """,Long.class,request.tierId());
                if(sessions.isEmpty()) throw conflict("Ticket tier unavailable");
                int added=db.update("""
                    insert into reservation_item(reservation_id,tier_id,quantity,unit_price)
                    select ?,id,?,effective_price from event_ticket_inventory where id=? and sale_status='ON_SALE' and remaining>=?
                    """,id,request.quantity(),request.tierId(),request.quantity());
                if(added!=1) throw conflict("Ticket quantity unavailable or sales closed");
                db.update("update admission_tier set allocated=allocated+? where id=?",request.quantity(),request.tierId());
                db.update("""
                    update reservation set expires_at=least(expires_at,(select s.closes_at from event_session s
                    join admission_tier t on t.session_id=s.id where t.id=?)) where id=?
                    """,request.tierId(),id);
            }
            db.update("update reservation set total=(select sum(CASE WHEN slot_id IS NOT NULL THEN unit_price ELSE quantity*unit_price END) from reservation_item where reservation_id=?) where id=?",id,id);
            return read(owner,id);
        });
    }
}
@RestController
@RequestMapping("/api/v1/me/reservations")
class ReservationApi {
    record Request(@NotNull UUID key,@Positive Long showId,@NotNull @Size(max=10) List<@NotNull @Positive Long> seatIds,
                   @Positive Long tierId,@Positive Long slotId,@Min(1) @Max(10) int quantity) {}
    private final ReservationService service;
    ReservationApi(ReservationService service) {this.service=service;}
    @PostMapping Map<String,Object> create(@AuthenticationPrincipal Identity who,@Valid @RequestBody Request request) {
        return service.reserve(who.user(),request);
    }
    @GetMapping("/{id}") Map<String,Object> get(@AuthenticationPrincipal Identity who,@PathVariable UUID id) {
        return service.get(who.user(),id,false);
    }
    @DeleteMapping("/{id}") Map<String,Object> cancel(@AuthenticationPrincipal Identity who,@PathVariable UUID id) {
        return service.get(who.user(),id,true);
    }
}
