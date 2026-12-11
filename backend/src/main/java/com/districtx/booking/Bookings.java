package com.districtx.booking;

import com.districtx.auth.Tokens.Identity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.*;
import java.sql.Timestamp;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/me")
class Bookings {
 record Checkout(@NotNull UUID reservationId,@NotNull UUID key,@Size(max=32) String coupon,boolean useGiftCard,boolean simulateFailure) {}
 record Quote(@NotNull UUID reservationId,@Size(max=32) String coupon,boolean useGiftCard) {}
 private final JdbcTemplate db;
 Bookings(JdbcTemplate db){this.db=db;}
 private void lock(){db.execute("select pg_advisory_xact_lock(784219)");}
 private ResponseStatusException conflict(String s){return new ResponseStatusException(HttpStatus.CONFLICT,s);}
 private String coupon(String s){return s==null?"":s.strip().toUpperCase(Locale.ROOT);}
 private Map<String,Object> hold(UUID owner,UUID id){
  var rows=db.queryForList("select * from reservation where id=? and owner_id=? for update",id,owner);
  if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  var r=rows.getFirst();
  boolean available=db.queryForObject("""
   select r.status='RESERVED' and r.expires_at>clock_timestamp()
    and not exists(select 1 from reservation_item i
      left join admission_tier t on t.id=i.tier_id left join event_session e on e.id=t.session_id
      left join activity_slot a on a.id=i.slot_id join listing l on l.id=coalesce(e.listing_id,a.listing_id)
      where i.reservation_id=r.id and l.mode<>'DEMO')
    and not exists(select 1 from reservation_item i join admission_tier t on t.id=i.tier_id join event_session s on s.id=t.session_id where i.reservation_id=r.id and (s.cancelled or s.closes_at<=clock_timestamp()))
    and not exists(select 1 from reservation_item i join activity_slot s on s.id=i.slot_id join bookable_resource b on b.id=s.resource_id where i.reservation_id=r.id and (s.cancelled or not b.active or s.starts_at<=clock_timestamp()))
    and not exists(select 1 from reservation_item i join movie_show s on s.id=i.show_id where i.reservation_id=r.id and (s.cancelled or s.starts_at<=clock_timestamp()))
   from reservation r where r.id=?
   """,Boolean.class,id);
  if(!available)throw conflict("Reservation is no longer available. Select a new time or seats.");return r;
 }
 private Map<String,Object> quote(UUID owner,Quote input){
  var h=hold(owner,input.reservationId());BigDecimal subtotal=(BigDecimal)h.get("total"),discount=BigDecimal.ZERO;
  String code=coupon(input.coupon());
  if(!code.isEmpty()){
   var coupons=db.queryForList("select * from demo_coupon where code=? and active and expires_at>now()",code);
   if(coupons.isEmpty())throw conflict("Coupon is unavailable");var c=coupons.getFirst();
   if(subtotal.compareTo((BigDecimal)c.get("min_spend"))<0)throw conflict("Coupon minimum spend is not met");
   if(db.queryForObject("select count(*) from booking where coupon=?",Integer.class,code)>=(Integer)c.get("max_uses")||db.queryForObject("select count(*) from booking where coupon=? and owner_id=?",Integer.class,code,owner)>0)throw conflict("Coupon has already been used or reached its limit");
   discount=subtotal.multiply(new BigDecimal((Integer)c.get("percent"))).divide(new BigDecimal(100),2,RoundingMode.HALF_UP).min((BigDecimal)c.get("max_discount")).min(subtotal);
  }
  BigDecimal after=subtotal.subtract(discount),gift=BigDecimal.ZERO;
  if(input.useGiftCard()){
   var balances=db.queryForList("select balance from demo_gift_card where owner_id=? for update",BigDecimal.class,owner);
   if(balances.isEmpty())throw conflict("Create your free demo gift card first");gift=balances.getFirst().min(after);
  }
  return Map.of("subtotal",subtotal,"discount",discount,"giftAmount",gift,"amount",after.subtract(gift),"fee",0,"tax",0,"mode","DEMO","provider","SIMULATED");
 }
 @PostMapping("/checkout/quote") @Transactional Map<String,Object> quote(@AuthenticationPrincipal Identity who,@Valid @RequestBody Quote input){lock();return quote(who.user(),input);}
 @PostMapping("/checkout") @Transactional Map<String,Object> checkout(@AuthenticationPrincipal Identity who,@Valid @RequestBody Checkout input){
  lock();UUID owner=who.user();
  if(db.queryForList("select id from account where id=? for update",UUID.class,owner).isEmpty())throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
  String fingerprint=input.reservationId()+":"+coupon(input.coupon())+":"+input.useGiftCard()+":"+input.simulateFailure();
  var prior=db.queryForList("select * from payment_attempt where owner_id=? and request_key=?",owner,input.key());
  if(!prior.isEmpty()){if(!fingerprint.equals(prior.getFirst().get("fingerprint")))throw conflict("Checkout key was used for a different request");return attempt((UUID)prior.getFirst().get("id"),owner);}
  var existing=db.queryForList("select id from booking where reservation_id=? and owner_id=?",UUID.class,input.reservationId(),owner);
  if(!existing.isEmpty())return Map.of("status","SUCCEEDED","booking_id",existing.getFirst(),"provider","SIMULATED");
  var q=quote(owner,new Quote(input.reservationId(),input.coupon(),input.useGiftCard()));UUID attempt=UUID.randomUUID();
  if(input.simulateFailure()){
   db.update("insert into payment_attempt(id,owner_id,request_key,fingerprint,reservation_id,status,amount) values(?,?,?,?,?,'FAILED',?)",attempt,owner,input.key(),fingerprint,input.reservationId(),q.get("amount"));return attempt(attempt,owner);
  }
  var details=db.queryForMap("""
   select e.title,v.id as venue_id,v.name as venue_name,c.name as city,
     coalesce(ms.starts_at,es.starts_at,a.starts_at) as starts_at,
     coalesce(ms.ends_at,es.ends_at,a.ends_at) as ends_at
   from reservation_item i left join movie_show ms on ms.id=i.show_id
   left join admission_tier t on t.id=i.tier_id left join event_session es on es.id=t.session_id
   left join activity_slot a on a.id=i.slot_id
   left join screen screen on screen.id=ms.screen_id
   left join listing l on l.id=coalesce(es.listing_id,a.listing_id)
   join experience e on e.id=coalesce(ms.film_id,l.experience_id) join venue v on v.id=coalesce(screen.cinema_id,l.venue_id) join city c on c.id=v.city_id
   where i.reservation_id=? limit 1
   """,input.reservationId());
  var summary=db.queryForList("""
   select case when i.slot_id is not null then b.name||' · '||i.quantity||' guests/players'
    when i.tier_id is not null then t.label||' × '||i.quantity
    else sc.name||' · '||st.row_label||st.seat_number end as label
   from reservation_item i left join auditorium_seat st on st.id=i.seat_id left join movie_show ms on ms.id=i.show_id
   left join screen sc on sc.id=ms.screen_id left join admission_tier t on t.id=i.tier_id
   left join activity_slot a on a.id=i.slot_id left join bookable_resource b on b.id=a.resource_id
   where i.reservation_id=? order by label
   """,String.class,input.reservationId());
  UUID booking=UUID.randomUUID();
  db.update("""
   insert into booking(id,owner_id,reservation_id,venue_id,status,title,venue_name,city,starts_at,ends_at,summary,subtotal,discount,gift_amount,paid_amount,coupon)
   values(?,?,?,?,'CONFIRMED',?,?,?,?,?,?,?,?,?,?,?)
   """,booking,owner,input.reservationId(),details.get("venue_id"),details.get("title"),details.get("venue_name"),details.get("city"),details.get("starts_at"),details.get("ends_at"),String.join(", ",summary),q.get("subtotal"),q.get("discount"),q.get("giftAmount"),q.get("amount"),coupon(input.coupon()).isEmpty()?null:coupon(input.coupon()));
  db.update("update reservation set status='CONFIRMED' where id=?",input.reservationId());
  db.update("update show_seat set status='BOOKED' where reservation_id=?",input.reservationId());
  db.update("update demo_gift_card set balance=balance-? where owner_id=?",q.get("giftAmount"),owner);
  db.update("insert into payment_attempt(id,owner_id,request_key,fingerprint,reservation_id,booking_id,status,amount) values(?,?,?,?,?,?,'SUCCEEDED',?)",attempt,owner,input.key(),fingerprint,input.reservationId(),booking,q.get("amount"));
  db.update("insert into booking_notification(owner_id,booking_id,message) values(?,?,'Your DEMO booking is confirmed. This is not valid for real admission.')",owner,booking);
  return attempt(attempt,owner);
 }
 private Map<String,Object> attempt(UUID id,UUID owner){return db.queryForMap("select id,status,booking_id,amount,provider from payment_attempt where id=? and owner_id=?",id,owner);}
 @GetMapping("/bookings") List<Map<String,Object>> bookings(@AuthenticationPrincipal Identity who){return db.queryForList("select * from booking where owner_id=? order by created_at desc limit 100",who.user());}
 @GetMapping("/bookings/{id}") Map<String,Object> booking(@AuthenticationPrincipal Identity who,@PathVariable UUID id){
  var rows=db.queryForList("select * from booking where id=? and owner_id=?",id,who.user());if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);return rows.getFirst();
 }
 @PostMapping("/bookings/{id}/cancel") @Transactional Map<String,Object> cancel(@AuthenticationPrincipal Identity who,@PathVariable UUID id){
  lock();var b=booking(who,id);if(b.get("status").equals("CANCELLED"))return b;
  if(!db.queryForObject("select starts_at>clock_timestamp() from booking where id=?",Boolean.class,id))throw conflict("Cancellation closes when the experience starts");
  if(db.queryForObject("select count(*) from demo_ticket where booking_id=? and redeemed_at is not null",Integer.class,id)>0)throw conflict("A redeemed booking cannot be cancelled");
  refund(who.user(),id,b);return booking(who,id);
 }
 private void refund(UUID owner,UUID id,Map<String,Object> b){
  db.update("update booking set status='CANCELLED',cancelled_at=now() where id=?",id);
  db.update("update reservation set status='CANCELLED' where id=?",b.get("reservation_id"));
  db.update("update demo_gift_card set balance=balance+? where owner_id=?",b.get("gift_amount"),owner);
  db.update("insert into demo_refund(id,booking_id,amount,gift_amount) values(?,?,?,?)",UUID.randomUUID(),id,b.get("paid_amount"),b.get("gift_amount"));
  db.update("insert into booking_notification(owner_id,booking_id,message) values(?,?,'Your DEMO booking was cancelled and its simulated payment refunded.')",owner,id);
 }

 @org.springframework.scheduling.annotation.Scheduled(fixedDelay=2000)
 @Transactional public void cancelUnavailable(){
  lock();
  var cancelled=db.queryForList("""
   select b.* from booking b where b.status='CONFIRMED' and exists(
    select 1 from reservation_item i left join admission_tier t on t.id=i.tier_id
    left join event_session e on e.id=t.session_id left join activity_slot s on s.id=i.slot_id
    left join movie_show m on m.id=i.show_id
    where i.reservation_id=b.reservation_id and (e.cancelled or s.cancelled or m.cancelled))
   """);
  for(var b:cancelled)refund((UUID)b.get("owner_id"),(UUID)b.get("id"),b);
 }
 @GetMapping("/payments") List<Map<String,Object>> payments(@AuthenticationPrincipal Identity who){return db.queryForList("select id,reservation_id,booking_id,status,amount,provider,created_at from payment_attempt where owner_id=? order by created_at desc limit 100",who.user());}
 @GetMapping("/refunds") List<Map<String,Object>> refunds(@AuthenticationPrincipal Identity who){return db.queryForList("select f.* from demo_refund f join booking b on b.id=f.booking_id where b.owner_id=? order by f.created_at desc",who.user());}
 @PostMapping("/gift-card") @Transactional Map<String,Object> gift(@AuthenticationPrincipal Identity who){
  lock();db.update("insert into demo_gift_card(id,owner_id) values(?,?) on conflict(owner_id) do nothing",UUID.randomUUID(),who.user());return db.queryForMap("select id,balance,'DEMO · no cash value' as mode from demo_gift_card where owner_id=?",who.user());
 }
 @GetMapping("/gift-card") Map<String,Object> balance(@AuthenticationPrincipal Identity who){var rows=db.queryForList("select id,balance,'DEMO · no cash value' as mode from demo_gift_card where owner_id=?",who.user());return rows.isEmpty()?Map.of("balance",0,"mode","DEMO · no cash value"):rows.getFirst();}
 @GetMapping("/notifications") List<Map<String,Object>> notifications(@AuthenticationPrincipal Identity who){return db.queryForList("select id,booking_id,message,created_at,read_at from booking_notification where owner_id=? order by created_at desc limit 100",who.user());}
 @PostMapping("/notifications/{id}/read") void read(@AuthenticationPrincipal Identity who,@PathVariable long id){if(db.update("update booking_notification set read_at=coalesce(read_at,now()) where id=? and owner_id=?",id,who.user())!=1)throw new ResponseStatusException(HttpStatus.NOT_FOUND);}
}
