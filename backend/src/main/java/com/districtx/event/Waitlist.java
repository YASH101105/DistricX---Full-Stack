package com.districtx.event;

import com.districtx.auth.Tokens.Identity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Opt-in availability alerts, without reserving inventory or promising queue priority. */
@RestController
@RequestMapping("/api/v1/me/event-waitlist")
class Waitlist {
 record Join(@Positive long tierId,@Min(1) @Max(10) int quantity) {}
 private final JdbcTemplate db;
 Waitlist(JdbcTemplate db){this.db=db;}
 private void lock(){db.execute("select pg_advisory_xact_lock(784219)");}
 private ResponseStatusException conflict(String message){return new ResponseStatusException(HttpStatus.CONFLICT,message);}

 @GetMapping List<Map<String,Object>> list(@AuthenticationPrincipal Identity who,@RequestParam(required=false) Long sessionId){
  return db.queryForList("""
   select w.id,w.tier_id,w.quantity,w.status,w.created_at,w.notified_at,w.updated_at,
     i.session_id,i.label,i.remaining,i.sale_status,e.title,s.starts_at,l.id as listing_id
   from event_waitlist w join event_ticket_inventory i on i.id=w.tier_id
   join event_session s on s.id=i.session_id join listing l on l.id=s.listing_id
   join experience e on e.id=l.experience_id
   where w.owner_id=? and (?::bigint is null or i.session_id=?) order by w.created_at desc,w.id limit 100
   """,who.user(),sessionId,sessionId);
 }

 @PostMapping @Transactional Map<String,Object> join(@AuthenticationPrincipal Identity who,@Valid @RequestBody Join input){
  lock();
  var existing=db.queryForList("select id,quantity,status from event_waitlist where owner_id=? and tier_id=? and status='WAITING'",who.user(),input.tierId());
  if(!existing.isEmpty()){
   if(((Number)existing.getFirst().get("quantity")).intValue()!=input.quantity())throw conflict("Leave the current alert before choosing another ticket quantity.");
   return existing.getFirst();
  }
  var rows=db.queryForList("""
   select i.remaining,i.sale_status,l.mode from event_ticket_inventory i
   join event_session s on s.id=i.session_id join listing l on l.id=s.listing_id where i.id=?
   """,input.tierId());
  if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  var tier=rows.getFirst();String sale=(String)tier.get("sale_status");
  if(!"DEMO".equals(tier.get("mode"))||!List.of("ON_SALE","SOLD_OUT").contains(sale))throw conflict("Availability alerts are closed for this demo event.");
  if(((Number)tier.get("remaining")).intValue()>=input.quantity())throw conflict("Tickets are available now. Choose this ticket option to reserve them.");
  if(db.queryForObject("select count(*) from event_waitlist where owner_id=? and status='WAITING'",Integer.class,who.user())>=20)
   throw conflict("You have 20 active availability alerts. Leave an existing alert first.");
  return db.queryForMap("insert into event_waitlist(id,owner_id,tier_id,quantity) values(?,?,?,?) returning id,quantity,status",UUID.randomUUID(),who.user(),input.tierId(),input.quantity());
 }

 @DeleteMapping("/{id}") @Transactional @ResponseStatus(HttpStatus.NO_CONTENT)
 void leave(@AuthenticationPrincipal Identity who,@PathVariable UUID id){
  lock();var rows=db.queryForList("select status from event_waitlist where id=? and owner_id=?",String.class,id,who.user());
  if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  if(List.of("WAITING","NOTIFIED").contains(rows.getFirst()))db.update("update event_waitlist set status='LEFT',updated_at=now() where id=?",id);
 }

 @Scheduled(fixedDelay=2000) @Transactional public void notifyAvailability(){
  lock();
  var pending=db.queryForList("""
   select w.id,w.owner_id,w.status,w.quantity,i.remaining,i.sale_status,i.label,l.mode,e.title
   from event_waitlist w join event_ticket_inventory i on i.id=w.tier_id
   join event_session s on s.id=i.session_id join listing l on l.id=s.listing_id
   join experience e on e.id=l.experience_id where w.status in ('WAITING','NOTIFIED')
   and (i.sale_status in ('CLOSED','CANCELLED') or l.mode<>'DEMO'
        or (w.status='WAITING' and i.sale_status='ON_SALE' and i.remaining>=w.quantity))
   order by w.created_at,w.id limit 100 for update of w
   """);
  for(var entry:pending){
   boolean available="DEMO".equals(entry.get("mode"))&&"ON_SALE".equals(entry.get("sale_status"));
   String next=available?"NOTIFIED":"CLOSED";
   String message=available?
    "DEMO availability alert: "+entry.get("title")+" / "+entry.get("label")+" had at least "+entry.get("quantity")+" tickets available. Open the event to check current availability. No tickets are reserved for you.":
    "Your DEMO availability alert for "+entry.get("title")+" / "+entry.get("label")+" has closed because sales ended or the event is unavailable.";
   db.update("update event_waitlist set status=?,notified_at=case when ? then now() else notified_at end,updated_at=now() where id=?",next,available,entry.get("id"));
   db.update("insert into booking_notification(owner_id,waitlist_id,message) values(?,?,?)",entry.get("owner_id"),entry.get("id"),message);
  }
 }
}
