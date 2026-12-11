package com.districtx.activity;

import com.districtx.auth.Tokens.Identity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/activity-management")
class ActivityManagement {
 record Resource(@NotBlank @Size(max=80) String name,@Min(1) @Max(10) int capacity) {}
 record Slot(@Positive long listingId,@NotNull Instant startsAt,@NotNull Instant endsAt,@NotNull @DecimalMin("0") @Digits(integer=8,fraction=2) BigDecimal price) {}
 record Capacity(@Min(1) @Max(10) int capacity,boolean active) {}
 record Profile(@NotBlank @Size(max=200) String cuisineOrSport,@NotBlank @Size(max=1000) String facilities,
   @NotBlank @Size(max=1000) String policy,@NotNull LocalTime opensAt,@NotNull LocalTime closesAt,
   @DecimalMin("0") @Digits(integer=8,fraction=2) BigDecimal priceForTwo) {}
 record Menu(@NotBlank @Size(max=120) String name,@NotBlank @Size(max=150) String dietary,
   @NotNull @DecimalMin("0") @Digits(integer=8,fraction=2) BigDecimal price) {}
 private final JdbcTemplate db;
 ActivityManagement(JdbcTemplate db){this.db=db;}
 private void lock(){db.execute("select pg_advisory_xact_lock(784219)");}
 private Map<String,Object> owner(long venue,UUID owner){
  var rows=db.queryForList("""
   select a.*,c.time_zone from activity_venue a join venue v on v.id=a.venue_id join city c on c.id=v.city_id
   join account u on u.id=a.manager_id where a.venue_id=? and a.manager_id=?
   and ((a.category='DINING' and u.role='RESTAURANT_MANAGER') or (a.category='SPORTS' and u.role='SPORTS_VENUE_MANAGER')) for update of a
   """,venue,owner);
  if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);return rows.getFirst();
 }
 @GetMapping("/venues") List<Map<String,Object>> venues(@AuthenticationPrincipal Identity who){
  return db.queryForList("select a.venue_id,v.name,a.category,c.name as city from activity_venue a join venue v on v.id=a.venue_id join city c on c.id=v.city_id where a.manager_id=? order by v.name",who.user());
 }
 @GetMapping("/venues/{venue}") @Transactional Map<String,Object> view(@AuthenticationPrincipal Identity who,@PathVariable long venue){
  var profile=owner(venue,who.user());profile.remove("manager_id");
  profile.put("menu",db.queryForList("select id,name,dietary,price from menu_item where venue_id=? order by id",venue));
  profile.put("resources",db.queryForList("select id,name,capacity,active from bookable_resource where venue_id=? order by id",venue));
  profile.put("listings",db.queryForList("select l.id,e.title from listing l join experience e on e.id=l.experience_id where l.venue_id=? and e.category_code=?",venue,profile.get("category")));
  profile.put("slots",db.queryForList("select s.*,r.name from activity_slot s join bookable_resource r on r.id=s.resource_id where r.venue_id=? and s.ends_at>now() order by s.starts_at limit 200",venue));return profile;
 }
 @PutMapping("/venues/{venue}/profile") @Transactional void profile(@AuthenticationPrincipal Identity who,@PathVariable long venue,@Valid @RequestBody Profile input){
  lock();var profile=owner(venue,who.user());
  if(!input.closesAt().isAfter(input.opensAt()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Closing time must follow opening time on the same day");
  Integer outside=db.queryForObject("""
   select count(*) from activity_slot s join bookable_resource r on r.id=s.resource_id
   where r.venue_id=? and not s.cancelled and s.ends_at>now()
   and ((s.starts_at at time zone ?)::time < ? or (s.ends_at at time zone ?)::time > ?)
   """,Integer.class,venue,profile.get("time_zone"),java.sql.Time.valueOf(input.opensAt()),profile.get("time_zone"),java.sql.Time.valueOf(input.closesAt()));
  if(outside>0)throw new ResponseStatusException(HttpStatus.CONFLICT,"Cancel slots outside the new opening hours first");
  db.update("update activity_venue set cuisine_or_sport=?,facilities=?,policy=?,opens_at=?,closes_at=?,price_for_two=? where venue_id=?",
   input.cuisineOrSport().trim(),input.facilities().trim(),input.policy().trim(),java.sql.Time.valueOf(input.opensAt()),java.sql.Time.valueOf(input.closesAt()),
   profile.get("category").equals("DINING")?input.priceForTwo():null,venue);
 }
 @PostMapping("/venues/{venue}/menu") @Transactional @ResponseStatus(HttpStatus.CREATED)
 Map<String,Object> menu(@AuthenticationPrincipal Identity who,@PathVariable long venue,@Valid @RequestBody Menu input){
  lock();if(!owner(venue,who.user()).get("category").equals("DINING"))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Menus belong to dining venues");
  return db.queryForMap("insert into menu_item(venue_id,name,dietary,price) values(?,?,?,?) returning id",venue,input.name().trim(),input.dietary().trim(),input.price());
 }
 @DeleteMapping("/venues/{venue}/menu/{item}") @Transactional void removeMenu(@AuthenticationPrincipal Identity who,@PathVariable long venue,@PathVariable long item){
  lock();owner(venue,who.user());if(db.update("delete from menu_item where id=? and venue_id=?",item,venue)!=1)throw new ResponseStatusException(HttpStatus.NOT_FOUND);
 }
 @PostMapping("/venues/{venue}/resources") @Transactional @ResponseStatus(HttpStatus.CREATED)
 Map<String,Object> resource(@AuthenticationPrincipal Identity who,@PathVariable long venue,@Valid @RequestBody Resource input){
  lock();owner(venue,who.user());
  try{return db.queryForMap("insert into bookable_resource(venue_id,name,capacity) values(?,?,?) returning id,name,capacity",venue,input.name().trim(),input.capacity());}
  catch(DataIntegrityViolationException ex){throw new ResponseStatusException(HttpStatus.CONFLICT,"Resource name already exists");}
 }
 private long resourceVenue(long id){var rows=db.queryForList("select venue_id from bookable_resource where id=?",Long.class,id);if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);return rows.getFirst();}
 @PatchMapping("/resources/{id}") @Transactional void update(@AuthenticationPrincipal Identity who,@PathVariable long id,@Valid @RequestBody Capacity input){
  lock();owner(resourceVenue(id),who.user());
  Integer held=db.queryForObject("select count(*) from activity_slot s join reservation_item i on i.slot_id=s.id join reservation h on h.id=i.reservation_id where s.resource_id=? and (h.status='CONFIRMED' or (h.status='RESERVED' and h.expires_at>now())) and (?<i.quantity or not ?)",Integer.class,id,input.capacity(),input.active());
  if(held>0)throw new ResponseStatusException(HttpStatus.CONFLICT,"Resource has active reservations");
  db.update("update bookable_resource set capacity=?,active=? where id=?",input.capacity(),input.active(),id);
 }
 @PostMapping("/resources/{id}/slots") @Transactional @ResponseStatus(HttpStatus.CREATED)
 Map<String,Object> slot(@AuthenticationPrincipal Identity who,@PathVariable long id,@Valid @RequestBody Slot input){
  lock();long venue=resourceVenue(id);var profile=owner(venue,who.user());
  if(db.queryForObject("select count(*) from listing l join experience e on e.id=l.experience_id where l.id=? and l.venue_id=? and e.category_code=?",Integer.class,input.listingId(),venue,profile.get("category"))!=1)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose a listing for this venue");
  ZoneId zone=ZoneId.of((String)profile.get("time_zone"));var start=input.startsAt().atZone(zone);var end=input.endsAt().atZone(zone);
  if(!input.startsAt().isAfter(Instant.now())||!input.endsAt().isAfter(input.startsAt())||!start.toLocalDate().equals(end.toLocalDate())||start.toLocalTime().isBefore(((java.sql.Time)profile.get("opens_at")).toLocalTime())||end.toLocalTime().isAfter(((java.sql.Time)profile.get("closes_at")).toLocalTime()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose a future slot within opening hours on one day");
  try{return db.queryForMap("insert into activity_slot(resource_id,listing_id,starts_at,ends_at,price) values(?,?,?,?,?) returning id",id,input.listingId(),Timestamp.from(input.startsAt()),Timestamp.from(input.endsAt()),input.price());}
  catch(DataIntegrityViolationException ex){throw new ResponseStatusException(HttpStatus.CONFLICT,"This resource has an overlapping slot or invalid duration");}
 }
 @DeleteMapping("/slots/{id}") @Transactional void cancel(@AuthenticationPrincipal Identity who,@PathVariable long id){
  lock();var rows=db.queryForList("select r.venue_id from activity_slot s join bookable_resource r on r.id=s.resource_id where s.id=?",Long.class,id);if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  owner(rows.getFirst(),who.user());db.update("update activity_slot set cancelled=true where id=?",id);
  db.update("update reservation set status='CANCELLED' where status='RESERVED' and id in(select reservation_id from reservation_item where slot_id=?)",id);
 }
}
