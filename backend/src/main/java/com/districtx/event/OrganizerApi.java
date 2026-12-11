package com.districtx.event;

import com.districtx.auth.Tokens.Identity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/event-management")
class OrganizerApi {
    record TierInput(@NotBlank @Size(max=60) String label,@NotNull @DecimalMin("0") @Digits(integer=8,fraction=2) BigDecimal price,
                     @NotNull @Min(0) @Max(100000) Integer capacity,
                     @DecimalMin("0") @Digits(integer=8,fraction=2) BigDecimal earlyPrice,Instant earlyUntil) {}
    record Draft(@NotBlank @Size(max=120) String title,@NotBlank @Size(max=80) String genre,
                 @NotBlank @Size(max=2000) String description,@NotBlank @Size(max=50) String language,
                 @Positive long venueId,@NotBlank @Size(max=1500) String rules,@Min(0) @Max(100) int minimumAge,
                 @NotNull @Future Instant startsAt,@NotNull Instant endsAt,@NotNull Instant opensAt,@NotNull Instant closesAt,
                 @NotEmpty @Size(max=12) List<@NotNull @Valid TierInput> tiers) {}
    record Created(long listingId,long sessionId) {}
    record Capacity(@NotNull @Min(0) @Max(100000) Integer capacity) {}
    record Venue(long id,String name,String city) {}
    record Owned(long listingId,long sessionId,String title,Instant startsAt,boolean cancelled) {}
    private final JdbcTemplate db;
    OrganizerApi(JdbcTemplate db) {this.db=db;}

    @GetMapping("/venues") List<Venue> venues() {
        return db.query("select v.id,v.name,c.name from venue v join city c on c.id=v.city_id order by c.name,v.name",
            (r,i)->new Venue(r.getLong(1),r.getString(2),r.getString(3)));
    }
    @GetMapping("/sessions") List<Owned> owned(@AuthenticationPrincipal Identity who) {
        return db.query("""
            select p.listing_id,s.id,e.title,s.starts_at,s.cancelled from organizer o
            join event_programme p on p.organizer_id=o.id join event_session s on s.listing_id=p.listing_id
            join listing l on l.id=p.listing_id join experience e on e.id=l.experience_id
            where o.owner_id=? order by s.starts_at,s.id
            """,(r,i)->new Owned(r.getLong(1),r.getLong(2),r.getString(3),r.getTimestamp(4).toInstant(),r.getBoolean(5)),who.user());
    }

    @PostMapping("/events") @ResponseStatus(HttpStatus.CREATED) @Transactional
    Created publish(@AuthenticationPrincipal Identity who,@Valid @RequestBody Draft d) {
        if(!d.endsAt().isAfter(d.startsAt()) || !d.opensAt().isBefore(d.closesAt()) || d.closesAt().isAfter(d.startsAt()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid event or sales window");
        if(d.tiers().stream().map(t->t.label().strip().toLowerCase(Locale.ROOT)).distinct().count()!=d.tiers().size())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Use distinct ticket tier names");
        for(var tier:d.tiers()) {
            if((tier.earlyPrice()==null)!=(tier.earlyUntil()==null) || (tier.earlyPrice()!=null &&
                    (tier.earlyPrice().compareTo(tier.price())>0 || !tier.earlyUntil().isAfter(d.opensAt()) ||
                     tier.earlyUntil().isAfter(d.closesAt()))))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid early-bird price or deadline");
        }
        var zones=db.queryForList("select c.time_zone from venue v join city c on c.id=v.city_id where v.id=?",String.class,d.venueId());
        if(zones.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unknown venue");
        var local=d.startsAt().atZone(ZoneId.of(zones.getFirst()));
        var organizer=db.queryForMap("""
            insert into organizer(owner_id,name) select id,display_name from account where id=?
            on conflict(owner_id) do update set name=excluded.name returning id,name
            """,who.user());
        long experience=db.queryForObject("""
            insert into experience(slug,category_code,title,genre,description,host_name,language,photo,keywords,editorial_rank)
            values(?,'EVENTS',?,?,?,?,?,'stage','event',100) returning id
            """,Long.class,UUID.randomUUID().toString(),d.title().strip(),d.genre().strip(),d.description().strip(),organizer.get("name"),d.language().strip());
        long listing=db.queryForObject("""
            insert into listing(experience_id,venue_id,iso_weekday,local_start,price_inr) values(?,?,?,?,?) returning id
            """,Long.class,experience,d.venueId(),local.getDayOfWeek().getValue(),java.sql.Time.valueOf(local.toLocalTime()),
            d.tiers().stream().map(TierInput::price).min(BigDecimal::compareTo).orElseThrow());
        db.update("insert into event_programme(listing_id,organizer_id,rules,minimum_age) values(?,?,?,?)",
            listing,organizer.get("id"),d.rules().strip(),d.minimumAge());
        long session=db.queryForObject("""
            insert into event_session(listing_id,starts_at,ends_at,opens_at,closes_at) values(?,?,?,?,?) returning id
            """,Long.class,listing,Timestamp.from(d.startsAt()),Timestamp.from(d.endsAt()),Timestamp.from(d.opensAt()),Timestamp.from(d.closesAt()));
        for(var tier:d.tiers()) db.update("insert into admission_tier(session_id,label,price,capacity,early_price,early_until) values(?,?,?,?,?,?)",
            session,tier.label().strip(),tier.price(),tier.capacity(),tier.earlyPrice(),tier.earlyUntil()==null?null:Timestamp.from(tier.earlyUntil()));
        return new Created(listing,session);
    }

    @PutMapping("/tiers/{id}/capacity") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    void capacity(@AuthenticationPrincipal Identity who,@PathVariable long id,@Valid @RequestBody Capacity value) {
        var sessions=db.queryForList("""
            select s.id from admission_tier t join event_session s on s.id=t.session_id
            join event_programme p on p.listing_id=s.listing_id join organizer o on o.id=p.organizer_id
            where t.id=? and o.owner_id=? and not s.cancelled and s.closes_at>now() for update of s
            """,Long.class,id,who.user());
        if(sessions.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if(db.update("update admission_tier set capacity=? where id=? and allocated<=?",value.capacity(),id,value.capacity())==0)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Capacity below allocated tickets");
    }

    @PostMapping("/sessions/{id}/cancel") @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@AuthenticationPrincipal Identity who,@PathVariable long id) {
        if(db.update("""
            update event_session s set cancelled=true from event_programme p join organizer o on o.id=p.organizer_id
            where s.listing_id=p.listing_id and o.owner_id=? and s.id=?
            """,who.user(),id)==0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
