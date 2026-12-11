package com.districtx.cinema;

import java.time.*;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/cinema/directory")
class DirectoryGalleryApi {
 record Photo(long id,Long auditoriumId,String category,String kind,String path,String caption,String author,LocalDate capturedOn,String sourceUrl,String license,String licenseUrl) {}
 record Auditorium(long id,String name,String sourceUrl,LocalDate checkedOn) {}
 record Show(long id,Long auditoriumId,String movieTitle,Instant startsAt,String sourceUrl,Instant checkedAt,Instant validUntil) {}
 record Gallery(List<Photo> photos,List<Auditorium> auditoriums,List<Show> shows) {}
 private final JdbcTemplate db;
 DirectoryGalleryApi(JdbcTemplate db){this.db=db;}
 @GetMapping("/{id}/gallery") Gallery gallery(@PathVariable long id){
  if(db.queryForObject("select count(*) from cinema_directory where id=?",Integer.class,id)==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  var photos=db.query("select * from directory_photo where cinema_id=? order by category,id",(r,i)->new Photo(r.getLong("id"),r.getObject("auditorium_id",Long.class),r.getString("category"),r.getString("kind"),r.getString("path"),r.getString("caption"),r.getString("author"),r.getObject("captured_on",LocalDate.class),r.getString("source_url"),r.getString("license"),r.getString("license_url")),id);
  var auditoriums=db.query("select * from directory_auditorium where cinema_id=? order by name,id",(r,i)->new Auditorium(r.getLong("id"),r.getString("name"),r.getString("source_url"),r.getObject("checked_on",LocalDate.class)),id);
  var shows=db.query("select * from directory_showtime where cinema_id=? and starts_at>now() and valid_until>now() and checked_at<=now() order by starts_at,id",(r,i)->new Show(r.getLong("id"),r.getObject("auditorium_id",Long.class),r.getString("movie_title"),r.getTimestamp("starts_at").toInstant(),r.getString("source_url"),r.getTimestamp("checked_at").toInstant(),r.getTimestamp("valid_until").toInstant()),id);
  return new Gallery(photos,auditoriums,shows);
 }
}
