package com.districtx.activity;

import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/api/v1/activities")
class Activities {
 private final JdbcTemplate db;
 Activities(JdbcTemplate db){this.db=db;}
 @Scheduled(fixedDelay=3600000,initialDelay=10000) void extend(){db.execute("select extend_demo_activity_slots()");}
 @GetMapping("/listings/{id}") Map<String,Object> programme(@PathVariable long id,@RequestParam(required=false) LocalDate date){
  var rows=db.queryForList("""
   select a.*,v.name,c.time_zone,l.mode from listing l join activity_venue a on a.venue_id=l.venue_id
   join experience e on e.id=l.experience_id and e.category_code=a.category
   join venue v on v.id=a.venue_id join city c on c.id=v.city_id where l.id=?
   """,id);
  if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  var row=rows.getFirst();row.remove("manager_id");
  ZoneId zone=ZoneId.of((String)row.get("time_zone"));LocalDate day=date==null?LocalDate.now(zone):date;
  row.put("menu",db.queryForList("select id,name,dietary,price from menu_item where venue_id=? order by id",row.get("venue_id")));
  row.put("dates",db.queryForList("select distinct (s.starts_at at time zone ?)::date as day from activity_slot s where s.listing_id=? and s.starts_at>now() and not s.cancelled order by day limit 28",LocalDate.class,zone.toString(),id));
  row.put("slots",db.queryForList("""
   select s.id,r.name,r.capacity,s.starts_at,s.ends_at,s.price,
   case when s.cancelled or not r.active or s.starts_at<=now() then 'CLOSED'
        when exists(select 1 from reservation_item i join reservation h on h.id=i.reservation_id
          where i.slot_id=s.id and (h.status='CONFIRMED' or (h.status='RESERVED' and h.expires_at>now()))) then 'HELD' else 'AVAILABLE' end as status
   from activity_slot s join bookable_resource r on r.id=s.resource_id
   where s.listing_id=? and s.starts_at>=? and s.starts_at<? order by s.starts_at,r.name,s.id
   """,id,java.sql.Timestamp.from(day.atStartOfDay(zone).toInstant()),java.sql.Timestamp.from(day.plusDays(1).atStartOfDay(zone).toInstant())));
  return row;
 }
}
