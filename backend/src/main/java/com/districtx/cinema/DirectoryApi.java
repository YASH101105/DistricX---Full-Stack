package com.districtx.cinema;

import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/cinema/directory")
class DirectoryApi {
    record Venue(long id,String name,String area,String sourceUrl,LocalDate checkedOn) {}
    private final JdbcTemplate db;
    DirectoryApi(JdbcTemplate db){this.db=db;}
    @GetMapping List<Venue> venues(@RequestParam String city){
        return db.query("""
            select d.id,d.name,d.area,d.source_url,d.checked_on from cinema_directory d
            join city c on c.id=d.city_id where c.slug=? order by d.name
            """,(r,i)->new Venue(r.getLong(1),r.getString(2),r.getString(3),r.getString(4),r.getObject(5,LocalDate.class)),city);
    }
}
