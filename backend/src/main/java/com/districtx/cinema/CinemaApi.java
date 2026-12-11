package com.districtx.cinema;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/cinema")
class CinemaApi {
    record Credit(String name,String role) {}
    record Film(long id,String title,String language,String genre,int minutes,String certification,LocalDate releaseDate) {}
    record Screening(long id,String cinema,String area,String chain,String screen,String format,Instant startsAt,
                     Instant endsAt,BigDecimal fromPrice,int seatsAvailable) {}
    record Programme(Film film,String city,String zone,List<Credit> credits,List<Screening> shows) {}
    record Seat(long id,String row,int number,String tier,boolean accessible,String status,BigDecimal price) {}
    record Layout(long showId,List<Seat> seats) {}
    private final JdbcTemplate db;
    CinemaApi(JdbcTemplate db) {this.db=db;}

    @Scheduled(fixedDelayString="PT6H")
    void refreshDemoShows() { db.execute("select extend_demo_programme()"); }

    @GetMapping("/listings/{id}")
    Programme programme(@PathVariable long id) {
        record Context(Film film,long cityId,String city,String zone) {}
        var context=db.query("""
            select f.*,e.title,e.language,e.genre,c.id as city_id,c.name,c.time_zone from listing l
            join experience e on e.id=l.experience_id join film f on f.experience_id=e.id
            join venue v on v.id=l.venue_id join city c on c.id=v.city_id where l.id=?
            """,(r,i)->new Context(new Film(r.getLong("experience_id"),r.getString("title"),r.getString("language"),
            r.getString("genre"),r.getInt("duration_minutes"),r.getString("certification"),
            r.getObject("released_on",LocalDate.class)),r.getLong("city_id"),r.getString("name"),r.getString("time_zone")),id)
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Movie listing unavailable"));
        var credits=db.query("select person,contribution from film_credit where film_id=? order by position",
            (r,i)->new Credit(r.getString(1),r.getString(2)),context.film().id());
        var shows=db.query("""
            select m.id,v.name,v.street_address,ch.name,s.name,s.projection,m.starts_at,m.ends_at,
              min(ss.price_inr) filter(where ss.status='AVAILABLE'),count(*) filter(where ss.status='AVAILABLE')
            from movie_show m join screen s on s.id=m.screen_id join cinema ci on ci.venue_id=s.cinema_id
            join cinema_chain ch on ch.id=ci.chain_id join venue v on v.id=ci.venue_id
            join show_seat ss on ss.show_id=m.id
            where not m.cancelled and v.city_id=? and m.film_id=? and m.starts_at>now() and m.starts_at<now()+interval '29 days'
            group by m.id,v.id,ch.id,s.id order by m.starts_at,m.id
            """,(r,i)->new Screening(r.getLong(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5),
            r.getString(6),r.getTimestamp(7).toInstant(),r.getTimestamp(8).toInstant(),r.getBigDecimal(9),r.getInt(10)),
            context.cityId(),context.film().id());
        return new Programme(context.film(),context.city(),context.zone(),credits,shows);
    }

    @GetMapping("/shows/{id}/seats") Layout layout(@PathVariable long id) {
        var seats=db.query("""
            select a.id,a.row_label,a.seat_number,a.tier,a.accessible,ss.status,ss.price_inr
            from show_seat ss join auditorium_seat a on a.id=ss.seat_id join movie_show m on m.id=ss.show_id
            where ss.show_id=? and m.starts_at>now() order by a.row_label,a.seat_number
            """,(r,i)->new Seat(r.getLong(1),r.getString(2),r.getInt(3),r.getString(4),r.getBoolean(5),
            r.getString(6),r.getBigDecimal(7)),id);
        if(seats.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Show unavailable");
        return new Layout(id,seats);
    }
}
