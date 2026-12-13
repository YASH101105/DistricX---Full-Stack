package com.districtx.personalization;

import com.districtx.auth.Tokens.Identity;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Deterministic, private recommendations over supported, available demo inventory. */
@RestController
@RequestMapping("/api/v1/me")
class Personalization {
    record SavedState(boolean saved) {}
    record Card(long id, String title, String category, String genre, String description,
                String venue, String area, String city, String citySlug, String photo,
                BigDecimal price, Instant startsAt, String timeZone, String mode,
                boolean saved, boolean available, List<String> reasons) {}
    private final NamedParameterJdbcTemplate db;
    Personalization(NamedParameterJdbcTemplate db) { this.db=db; }

    @GetMapping("/favourites/{id}")
    SavedState state(@AuthenticationPrincipal Identity who, @PathVariable long id) {
        var rows=db.queryForList("""
            select exists(select 1 from saved_listing s where s.listing_id=l.id and s.account_id=:owner) as saved
            from listing l where l.id=:id and l.mode='DEMO'
            """,Map.of("owner",who.user(),"id",id),Boolean.class);
        if(rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Demo experience not found");
        return new SavedState(rows.getFirst());
    }

    @PostMapping("/favourites/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    void save(@AuthenticationPrincipal Identity who, @PathVariable long id) {
        var args=Map.of("owner",who.user(),"id",id);
        // Serialise additions for the same owner so concurrent requests cannot bypass the limit.
        if(db.queryForList("select id from account where id=:owner for update",args,UUID.class).isEmpty())
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        if(db.queryForList("select id from listing where id=:id and mode='DEMO' for share",args,Long.class).isEmpty())
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Demo experience not found");
        if(Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from saved_listing where account_id=:owner and listing_id=:id)",args,Boolean.class))) return;
        if(db.queryForObject("select count(*) from saved_listing where account_id=:owner",args,Integer.class)>=200)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"You can save up to 200 experiences. Remove one to make room.");
        db.update("insert into saved_listing(account_id,listing_id) values(:owner,:id) on conflict do nothing",args);
    }

    @DeleteMapping("/favourites/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal Identity who, @PathVariable long id) {
        db.update("delete from saved_listing where account_id=:owner and listing_id=:id",Map.of("owner",who.user(),"id",id));
    }

    @GetMapping("/favourites")
    List<Card> favourites(@AuthenticationPrincipal Identity who) { return cards(who.user(),null,true); }

    @GetMapping("/recommendations")
    List<Card> recommendations(@AuthenticationPrincipal Identity who, @RequestParam(required=false) String city) {
        if(city!=null && !city.isBlank()) {
            if(city.length()>80 || db.queryForObject("select count(*) from city where slug=:city",Map.of("city",city),Integer.class)!=1)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose a supported city");
        } else city=null;
        return cards(who.user(),city,false);
    }

    private List<Card> cards(UUID owner, String city, boolean savedOnly) {
        var args=new HashMap<String,Object>();args.put("owner",owner);
        String scope=savedOnly ? " and saved.listing_id is not null" : " and upcoming.starts_at is not null";
        if(city!=null) { args.put("city",city);scope+=" and c.slug=:city"; }
        String order=savedOnly ? " order by saved.created_at desc,l.id" : """
            order by (case when flags.category_match then 60 else 0 end
                     +case when flags.city_match then 40 else 0 end
                     +case when flags.saved_category then 20 else 0 end
                     +case when flags.booked_venue then 10 else 0 end) desc,
                     e.editorial_rank,upcoming.starts_at,l.id limit 12
            """;
        return db.query("""
            select l.id,e.title,e.category_code,e.genre,e.description,v.name as venue,v.street_address,
                   c.name as city,c.slug,c.time_zone,e.photo,l.mode,upcoming.starts_at,upcoming.price,
                   saved.listing_id is not null as saved,flags.*
            from listing l join experience e on e.id=l.experience_id
            join venue v on v.id=l.venue_id join city c on c.id=v.city_id
            join account a on a.id=:owner
            left join saved_listing saved on saved.listing_id=l.id and saved.account_id=:owner
            cross join lateral (
                select coalesce(a.category=e.category_code,false) as category_match,
                       exists(select 1 from favourite_city fc where fc.account_id=:owner and fc.city_id=c.id) as city_match,
                       exists(select 1 from saved_listing s join listing other on other.id=s.listing_id
                              join experience x on x.id=other.experience_id
                              where s.account_id=:owner and other.mode='DEMO' and other.id<>l.id
                                    and x.category_code=e.category_code) as saved_category,
                       exists(select 1 from booking b where b.owner_id=:owner and b.venue_id=v.id
                              and b.status='CONFIRMED') as booked_venue
            ) flags
            left join lateral (
                select schedule.starts_at,schedule.price from (
                    select m.starts_at,min(ss.price_inr) as price
                    from movie_show m join screen s on s.id=m.screen_id
                    join show_seat ss on ss.show_id=m.id and ss.status='AVAILABLE'
                    where e.category_code='MOVIES' and m.film_id=e.id and s.cinema_id=v.id
                          and not m.cancelled and m.starts_at>now()
                    group by m.id
                    union all
                    select es.starts_at,min(t.effective_price) as price
                    from event_session es join event_ticket_inventory t on t.session_id=es.id
                    where e.category_code='EVENTS' and es.listing_id=l.id and es.starts_at>now()
                          and not es.cancelled and t.sale_status='ON_SALE' and t.remaining>0
                    group by es.id
                    union all
                    select s.starts_at,s.price
                    from activity_slot s join bookable_resource r on r.id=s.resource_id and r.active
                    where e.category_code in ('DINING','SPORTS') and s.listing_id=l.id
                          and not s.cancelled and s.starts_at>now()
                          and not exists(select 1 from reservation_item i join reservation h on h.id=i.reservation_id
                              where i.slot_id=s.id and (h.status='CONFIRMED' or (h.status='RESERVED' and h.expires_at>now())))
                ) schedule order by schedule.starts_at,schedule.price limit 1
            ) upcoming on true
            where l.mode='DEMO'
            """+scope+" "+order,args,(r,n)-> {
            var reasons=new ArrayList<String>();
            if(r.getBoolean("category_match")) reasons.add("Matches your preferred category");
            if(r.getBoolean("city_match")) reasons.add("In one of your favourite cities");
            if(r.getBoolean("saved_category")) reasons.add("Similar to a category you saved");
            if(r.getBoolean("booked_venue")) reasons.add("At a venue you booked before");
            if(reasons.isEmpty()) reasons.add("Selected from the demo catalogue");
            var start=r.getTimestamp("starts_at");
            return new Card(r.getLong("id"),r.getString("title"),r.getString("category_code"),r.getString("genre"),
                r.getString("description"),r.getString("venue"),r.getString("street_address"),r.getString("city"),
                r.getString("slug"),r.getString("photo"),r.getBigDecimal("price"),start==null?null:start.toInstant(),
                r.getString("time_zone"),r.getString("mode"),r.getBoolean("saved"),start!=null,List.copyOf(reasons));
        });
    }
}
