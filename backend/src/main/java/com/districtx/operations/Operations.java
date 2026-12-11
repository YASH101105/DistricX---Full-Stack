package com.districtx.operations;

import com.districtx.auth.Tokens.Identity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
class Operations {
 private final JdbcTemplate db;
 Operations(JdbcTemplate db){this.db=db;}
 private void audit(UUID actor,String action,String target){db.update("insert into operations_audit(actor_id,action,target) values(?,?,?)",actor,action,target);}
 @GetMapping("/api/v1/admin/overview") Map<String,Object> overview(){return Map.of(
  "accounts",db.queryForObject("select count(*) from account",Long.class),
  "bookings",db.queryForObject("select count(*) from booking",Long.class),
  "confirmed",db.queryForObject("select count(*) from booking where status='CONFIRMED'",Long.class),
  "simulatedRevenue",db.queryForObject("select coalesce(sum(paid_amount),0) from booking where status='CONFIRMED'",java.math.BigDecimal.class),
  "openCases",db.queryForObject("select count(*) from support_case where status='OPEN'",Long.class),
  "pendingNotifications",db.queryForObject("select count(*) from notification_outbox where delivered_at is null",Long.class));}
 @GetMapping("/api/v1/admin/users") List<Map<String,Object>> users(@RequestParam(defaultValue="") @Size(max=100) String q){return db.queryForList("select id,email,display_name,role,verified from account where email ilike ? or display_name ilike ? order by email limit 100","%"+q+"%","%"+q+"%");}
 @GetMapping("/api/v1/admin/venues") List<Map<String,Object>> venues(){return db.queryForList("select v.id,v.name,c.name as city,ci.manager_id as cinema_manager,a.manager_id as activity_manager,a.category from venue v join city c on c.id=v.city_id left join cinema ci on ci.venue_id=v.id left join activity_venue a on a.venue_id=v.id order by c.name,v.name");}
 @GetMapping("/api/v1/admin/audit") List<Map<String,Object>> audit(){return db.queryForList("select * from operations_audit order by created_at desc limit 100");}
 @GetMapping("/api/v1/admin/reviews") List<Map<String,Object>> reviews(){return db.queryForList("select r.*,b.title from booking_review r join booking b on b.id=r.booking_id order by r.created_at desc limit 100");}
 record Visibility(boolean hidden) {}
 @PutMapping("/api/v1/admin/reviews/{id}") @Transactional void moderate(@AuthenticationPrincipal Identity who,@PathVariable UUID id,@RequestBody Visibility visibility){if(db.update("update booking_review set hidden=? where booking_id=?",visibility.hidden(),id)!=1)throw new ResponseStatusException(HttpStatus.NOT_FOUND);audit(who.user(),visibility.hidden()?"HIDE_REVIEW":"RESTORE_REVIEW",id.toString());}
 record Role(@NotBlank String role) {}
 @PutMapping("/api/v1/admin/users/{id}/role") @Transactional void role(@AuthenticationPrincipal Identity who,@PathVariable UUID id,@Valid @RequestBody Role input){
  db.execute("select pg_advisory_xact_lock(784219)");
  if(!"SUPER_ADMIN".equals(db.queryForObject("select role from account where id=?",String.class,who.user())))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
  var users=db.queryForList("select role,verified from account where id=? for update",id);if(users.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  if(!Boolean.TRUE.equals(users.getFirst().get("verified")))throw new ResponseStatusException(HttpStatus.CONFLICT,"Verify the account first");
  if(db.queryForObject("select count(*) from app_role where name=?",Integer.class,input.role())!=1)throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
  if("SUPER_ADMIN".equals(users.getFirst().get("role"))&&!input.role().equals("SUPER_ADMIN")&&db.queryForObject("select count(*) from account where role='SUPER_ADMIN'",Integer.class)<2)throw new ResponseStatusException(HttpStatus.CONFLICT,"Keep at least one super administrator");
  db.update("update account set role=? where id=?",input.role(),id);audit(who.user(),"SET_ROLE_"+input.role(),id.toString());
 }
 record Assignment(@NotNull UUID accountId,@Positive long venueId,@NotBlank String kind) {}
 @PostMapping("/api/v1/admin/assignments") @Transactional void assign(@AuthenticationPrincipal Identity who,@Valid @RequestBody Assignment input){
  db.execute("select pg_advisory_xact_lock(784219)");
  var roles=db.queryForList("select role from account where id=? and verified",String.class,input.accountId());if(roles.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  int changed=0;String role=roles.getFirst();
  if(input.kind().equals("CINEMA")&&role.equals("CINEMA_MANAGER"))changed=db.update("update cinema set manager_id=? where venue_id=?",input.accountId(),input.venueId());
  else if(input.kind().equals("ACTIVITY")&&(role.equals("RESTAURANT_MANAGER")||role.equals("SPORTS_VENUE_MANAGER")))changed=db.update("update activity_venue set manager_id=? where venue_id=? and category=?",input.accountId(),input.venueId(),role.equals("RESTAURANT_MANAGER")?"DINING":"SPORTS");
  else if(input.kind().equals("VERIFY")&&role.equals("TICKET_VERIFIER"))changed=db.update("insert into verifier_assignment(account_id,venue_id) select ?,id from venue where id=? on conflict do nothing",input.accountId(),input.venueId());
  else if(input.kind().equals("EVENT")&&role.equals("EVENT_ORGANIZER")){
   if(db.queryForObject("select count(*) from organizer where owner_id=?",Integer.class,input.accountId())>0)throw new ResponseStatusException(HttpStatus.CONFLICT,"This organizer already has an assigned programme");
   changed=db.update("update organizer set owner_id=? where id=?",input.accountId(),input.venueId());
  }
  if(changed==0)throw new ResponseStatusException(HttpStatus.CONFLICT,"Check the account role and target; assignment may already exist");audit(who.user(),"ASSIGN_"+input.kind(),input.accountId()+":"+input.venueId());
 }
 @GetMapping("/api/v1/admin/organizers") List<Map<String,Object>> organizers(){return db.queryForList("select id,name,owner_id from organizer order by id");}
 @GetMapping("/api/v1/business/bookings") List<Map<String,Object>> business(@AuthenticationPrincipal Identity who){return db.queryForList("""
  select b.id,b.title,b.venue_name,b.city,b.status,b.starts_at,b.summary,b.paid_amount,b.gift_amount,b.mode
  from booking b where exists(select 1 from cinema c join account u on u.id=c.manager_id where c.venue_id=b.venue_id and c.manager_id=? and u.role='CINEMA_MANAGER')
   or exists(select 1 from activity_venue a join account u on u.id=a.manager_id where a.venue_id=b.venue_id and a.manager_id=? and ((a.category='DINING' and u.role='RESTAURANT_MANAGER') or (a.category='SPORTS' and u.role='SPORTS_VENUE_MANAGER')))
   or exists(select 1 from reservation_item i join admission_tier t on t.id=i.tier_id join event_session s on s.id=t.session_id
    join event_programme p on p.listing_id=s.listing_id join organizer o on o.id=p.organizer_id join account u on u.id=o.owner_id where i.reservation_id=b.reservation_id and o.owner_id=? and u.role='EVENT_ORGANIZER')
  order by b.created_at desc limit 200
  """,who.user(),who.user(),who.user());}
 record CaseInput(@NotNull UUID bookingId,@NotBlank @Size(max=120) String subject,@NotBlank @Size(max=2000) String body) {}
 @PostMapping("/api/v1/me/support") @Transactional Map<String,Object> open(@AuthenticationPrincipal Identity who,@Valid @RequestBody CaseInput input){
  if(db.queryForObject("select count(*) from booking where id=? and owner_id=?",Integer.class,input.bookingId(),who.user())!=1)throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  if(db.queryForObject("select count(*) from support_case where owner_id=? and status='OPEN'",Integer.class,who.user())>=5)throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
  UUID id=UUID.randomUUID();db.update("insert into support_case(id,owner_id,booking_id,subject,body) values(?,?,?,?,?)",id,who.user(),input.bookingId(),input.subject().strip(),input.body().strip());return Map.of("id",id);
 }
 @GetMapping("/api/v1/me/support") List<Map<String,Object>> ownCases(@AuthenticationPrincipal Identity who){return db.queryForList("select id,booking_id,subject,body,status,response,created_at from support_case where owner_id=? order by created_at desc",who.user());}
 @GetMapping("/api/v1/support/cases") List<Map<String,Object>> cases(){return db.queryForList("select * from support_case order by created_at desc limit 100");}
 record Answer(@NotBlank @Size(max=2000) String response,boolean resolved) {}
 @PutMapping("/api/v1/support/cases/{id}") @Transactional void answer(@AuthenticationPrincipal Identity who,@PathVariable UUID id,@Valid @RequestBody Answer input){
  if(db.update("update support_case set response=?,status=?,agent_id=?,updated_at=now() where id=?",input.response().strip(),input.resolved()?"RESOLVED":"OPEN",who.user(),id)!=1)throw new ResponseStatusException(HttpStatus.NOT_FOUND);audit(who.user(),"SUPPORT_RESPONSE",id.toString());
 }
 record Review(@Min(1) @Max(5) int rating,@NotBlank @Size(max=1000) String body) {}
 @PutMapping("/api/v1/me/bookings/{id}/review") @Transactional void review(@AuthenticationPrincipal Identity who,@PathVariable UUID id,@Valid @RequestBody Review input){
  if(db.queryForObject("select count(*) from booking where id=? and owner_id=? and status='CONFIRMED' and ends_at<=now()",Integer.class,id,who.user())!=1)throw new ResponseStatusException(HttpStatus.CONFLICT,"Reviews open after attending a confirmed experience");
  db.update("insert into booking_review(booking_id,owner_id,rating,body) values(?,?,?,?) on conflict(booking_id) do update set rating=excluded.rating,body=excluded.body",id,who.user(),input.rating(),input.body().strip());
 }
 @GetMapping("/api/v1/activities/venues/{id}/reviews") List<Map<String,Object>> publicReviews(@PathVariable long id){return db.queryForList("select r.rating,r.body,r.created_at from booking_review r join booking b on b.id=r.booking_id where b.venue_id=? and not r.hidden order by r.created_at desc limit 50",id);}
}
