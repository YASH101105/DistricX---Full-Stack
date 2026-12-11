package com.districtx.cinema;

import com.districtx.auth.Tokens.Identity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/cinema-management")
class SchedulingApi {
    record Screen(long id,String cinema,String city,String name,int capacity) {}
    record NewShow(@Positive long screenId,@Positive long filmId,@NotNull Instant startsAt,
                   @NotNull @DecimalMin("0.00") @Digits(integer=8,fraction=2) BigDecimal standardPrice) {}
    record Created(long id) {}
    private final JdbcTemplate db;
    SchedulingApi(JdbcTemplate db) {this.db=db;}

    @GetMapping("/screens") List<Screen> screens(@AuthenticationPrincipal Identity who) {
        return db.query("""
            select s.id,v.name,c.name,s.name,count(a.id) from screen s join cinema ci on ci.venue_id=s.cinema_id
            join venue v on v.id=ci.venue_id join city c on c.id=v.city_id
            left join auditorium_seat a on a.screen_id=s.id where ci.manager_id=?
            group by s.id,v.id,c.id order by c.name,v.name,s.name
            """,(r,i)->new Screen(r.getLong(1),r.getString(2),r.getString(3),r.getString(4),r.getInt(5)),who.user());
    }

    @PostMapping("/shows") @ResponseStatus(HttpStatus.CREATED) @Transactional
    Created schedule(@AuthenticationPrincipal Identity who,@Valid @RequestBody NewShow show) {
        // The ownership check and write share the same transaction and cinema row lock.
        var zones=db.queryForList("""
            select c.time_zone from screen s join cinema ci on ci.venue_id=s.cinema_id
            join venue v on v.id=ci.venue_id join city c on c.id=v.city_id
            where s.id=? and ci.manager_id=? for share of ci
            """,String.class,show.screenId(),who.user());
        if(zones.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Screen unavailable");
        try {
            var time=Timestamp.from(show.startsAt());
            var ids=db.queryForList("""
                insert into movie_show(screen_id,film_id,starts_at,ends_at,standard_inr)
                select ?,experience_id,cast(? as timestamptz),cast(? as timestamptz)+make_interval(mins=>duration_minutes),?
                from film where experience_id=? and cast(? as timestamptz)>now()
                and cast(? as timestamptz)<now()+interval '28 days'
                and (cast(? as timestamptz) at time zone ?)::date>=released_on returning id
                """,Long.class,show.screenId(),time,time,show.standardPrice(),show.filmId(),time,time,time,zones.getFirst());
            if(ids.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose a released film and a future time within 28 days");
            return new Created(ids.getFirst());
        } catch(DataIntegrityViolationException failure) {
            if(failure.getMostSpecificCause() instanceof java.sql.SQLException conflict && "23P01".equals(conflict.getSQLState()))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"Screen already has a show at this time");
            throw failure;
        }
    }
    @GetMapping("/films") List<java.util.Map<String,Object>> films(){return db.queryForList("select f.experience_id as id,e.title from film f join experience e on e.id=f.experience_id order by e.title");}
    @GetMapping("/shows") List<java.util.Map<String,Object>> shows(@AuthenticationPrincipal Identity who){return db.queryForList("select m.id,e.title,s.name as screen,v.name as cinema,m.starts_at,m.cancelled from movie_show m join film f on f.experience_id=m.film_id join experience e on e.id=f.experience_id join screen s on s.id=m.screen_id join cinema ci on ci.venue_id=s.cinema_id join venue v on v.id=ci.venue_id where ci.manager_id=? and m.ends_at>now() order by m.starts_at limit 150",who.user());}
    @DeleteMapping("/shows/{id}") @Transactional void cancel(@AuthenticationPrincipal Identity who,@PathVariable long id){
        db.execute("select pg_advisory_xact_lock(784219)");
        if(db.update("update movie_show m set cancelled=true from screen s join cinema ci on ci.venue_id=s.cinema_id where m.screen_id=s.id and m.id=? and ci.manager_id=?",id,who.user())!=1)throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        db.update("update reservation set status='CANCELLED' where status='RESERVED' and id in(select reservation_id from reservation_item where show_id=?)",id);
    }

}
