package com.districtx.discovery;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/discovery")
class Catalog {
    private final NamedParameterJdbcTemplate db;
    Catalog(NamedParameterJdbcTemplate db) { this.db = db; }

    record Option(String code,String label) {}
    record Options(List<Option> cities,List<Option> categories) {}
    record Card(long id,String title,String category,String genre,String description,String venue,
                String area,String city,String host,String language,String photo,BigDecimal price,
                Instant startsAt,String timeZone,String mode,Double distanceKm) {}
    record Page(List<Card> items,boolean hasMore) {}
    enum Order { featured, price, soonest, distance }

    @GetMapping("/options") Options options() {
        return new Options(options("select slug,name from city order by name"),
                           options("select code,label from category order by display_order"));
    }
    private List<Option> options(String sql) {
        return db.query(sql,(rs,i)->new Option(rs.getString(1),rs.getString(2)));
    }

    @GetMapping("/listings")
    Page search(@RequestParam(defaultValue="delhi") @Size(max=60) String city,
                @RequestParam(defaultValue="") @Size(max=20) String category,
                @RequestParam(defaultValue="") @Size(max=100) String q,
                @RequestParam(defaultValue="") @Size(max=50) String language,
                @RequestParam(required=false) @PositiveOrZero BigDecimal maxPrice,
                @RequestParam(required=false) LocalDate date,
                @RequestParam(defaultValue="featured") Order sort,
                @RequestParam(required=false) @DecimalMin("-90") @DecimalMax("90") Double lat,
                @RequestParam(required=false) @DecimalMin("-180") @DecimalMax("180") Double lon,
                @RequestParam(required=false) @Positive @Max(500) Integer radiusKm,
                @RequestParam(defaultValue="0") @Min(0) @Max(10000) int page,
                @RequestParam(defaultValue="8") @Min(1) @Max(48) int size) {
        if ((lat==null)!=(lon==null) || ((radiusKm!=null || sort==Order.distance) && lat==null))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Supply both coordinates for nearby search");
        var params=new MapSqlParameterSource("city",city).addValue("size",size+1).addValue("offset",page*size);
        var where=new StringBuilder(" where c.slug=:city");
        if (!category.isBlank()) { where.append(" and e.category_code=:category"); params.addValue("category",category); }
        if (!language.isBlank()) { where.append(" and lower(e.language)=lower(:lang)"); params.addValue("lang",language); }
        if (maxPrice!=null) { where.append(" and coalesce(ev.price,ms.standard_inr,l.price_inr)<=:price"); params.addValue("price",maxPrice); }
        if (!q.isBlank()) {
            where.append("""
                 and (e.search_terms @@ websearch_to_tsquery('simple',:q)
                  or strpos(lower(concat_ws(' ',e.title,e.genre,e.host_name,v.name,v.street_address,c.name)),lower(:q))>0)
                """);
            params.addValue("q",q.strip());
        }
        String distance="null::double precision";
        if (lat!=null) {
            distance="""
                case when v.latitude is not null then 6371.009*acos(least(1,greatest(-1,
                sin(radians(:lat))*sin(radians(v.latitude))+cos(radians(:lat))*cos(radians(v.latitude))
                *cos(radians(v.longitude-:lon))))) end
                """;
            params.addValue("lat",lat).addValue("lon",lon);
        }
        String day="local_now::date + mod(l.iso_weekday - extract(isodow from local_now)::int + 7, 7)";
        if (date!=null) {
            day="cast(:date as date)";
            params.addValue("date",date);
            where.append(" and (e.category_code in ('MOVIES','EVENTS') or extract(isodow from cast(:date as date))=l.iso_weekday)");
        }
        String occurrence=date==null
            ? "(candidate + case when candidate<=local_now then interval '7 days' else interval '0' end)"
            : "candidate";
        String showDay=date==null?"":" and (m.starts_at at time zone c.time_zone)::date=cast(:date as date)";
        String showPrice=maxPrice==null?"":" and m.standard_inr<=:price";
        String eventDay=date==null?"":" and (es.starts_at at time zone c.time_zone)::date=cast(:date as date)";
        String eventPrice=maxPrice==null?"":" having coalesce(min(t.effective_price) filter(where t.remaining>0),min(t.effective_price))<=:price";
        String sql="""
            with matches as (select l.id,e.title,e.category_code,e.genre,e.description,v.name as venue,
            v.street_address,c.name as city,e.host_name,e.language,e.photo,coalesce(ev.price,ms.standard_inr,l.price_inr) as price_inr,c.time_zone,l.mode,
            e.editorial_rank, %s as km, case when e.category_code='MOVIES' then ms.starts_at when e.category_code='EVENTS' then ev.starts_at else %s at time zone c.time_zone end as starts_at
            from listing l join experience e on e.id=l.experience_id join venue v on v.id=l.venue_id
            join city c on c.id=v.city_id cross join lateral (select now() at time zone c.time_zone as local_now) n
            left join lateral (select m.starts_at,m.standard_inr from movie_show m join screen s on s.id=m.screen_id
                where m.film_id=e.id and s.cinema_id=v.id and m.starts_at>now() %s %s
                order by m.starts_at,m.id limit 1) ms on true
            left join lateral (select es.starts_at,coalesce(min(t.effective_price) filter(where t.remaining>0),min(t.effective_price)) as price
                from event_session es join event_ticket_inventory t on t.session_id=es.id
                where es.listing_id=l.id and not es.cancelled and es.starts_at>now() %s
                group by es.id %s order by es.starts_at,es.id limit 1) ev on true
            cross join lateral (select (%s)+l.local_start as candidate) d %s)
            select * from matches where starts_at>now()
            """.formatted(distance,occurrence,showDay,showPrice,eventDay,eventPrice,day,where);
        if (radiusKm!=null) { sql+=" and km<=:radius"; params.addValue("radius",radiusKm); }
        sql+=" order by "+switch(sort) {
            case featured -> "editorial_rank"; case price -> "price_inr"; case soonest -> "starts_at";
            case distance -> "km nulls last";
        }+",id limit :size offset :offset";
        var cards=db.query(sql,params,(r,i)->new Card(r.getLong("id"),r.getString("title"),r.getString("category_code"),
            r.getString("genre"),r.getString("description"),r.getString("venue"),r.getString("street_address"),
            r.getString("city"),r.getString("host_name"),r.getString("language"),r.getString("photo"),
            r.getBigDecimal("price_inr"),r.getTimestamp("starts_at").toInstant(),r.getString("time_zone"),
            r.getString("mode"),r.getObject("km",Double.class)));
        return new Page(cards.stream().limit(size).toList(),cards.size()>size);
    }
}
