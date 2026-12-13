package com.districtx.operations;

import com.districtx.auth.Tokens.Identity;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Reports are simulated money, grouped by the original booking creation date in IST. */
@RestController
class OperationsReports {
 private final JdbcTemplate db;
 OperationsReports(JdbcTemplate db){this.db=db;}
 record Money(long bookings,long confirmed,long cancelled,BigDecimal subtotal,BigDecimal discounts,
   BigDecimal giftCredit,BigDecimal paid,BigDecimal refunded,BigDecimal giftRestored,BigDecimal retained) {}
 record Group(String label,Money totals) {}
 record Report(String mode,String currency,LocalDate from,LocalDate to,String basis,Money totals,List<Group> daily,List<Group> venues) {}
 record Health(String database,Instant checkedAt,long migrations,long activeHolds,long pendingNotifications,long exhaustedNotifications,Long oldestPendingSeconds) {}
 record Delivery(long id,long attempts,String state,String lastError,Instant createdAt,Instant deliveredAt) {}
 static final String SCOPE="""
  exists(select 1 from reservation_item i join movie_show s on s.id=i.show_id join screen sc on sc.id=s.screen_id
   join cinema c on c.venue_id=sc.cinema_id join account u on u.id=c.manager_id
   where i.reservation_id=b.reservation_id and c.manager_id=? and u.role='CINEMA_MANAGER')
  or exists(select 1 from reservation_item i join activity_slot s on s.id=i.slot_id join bookable_resource r on r.id=s.resource_id
   join activity_venue a on a.venue_id=r.venue_id join account u on u.id=a.manager_id
   where i.reservation_id=b.reservation_id and a.manager_id=? and
    ((a.category='DINING' and u.role='RESTAURANT_MANAGER') or (a.category='SPORTS' and u.role='SPORTS_VENUE_MANAGER')))
  or exists(select 1 from reservation_item i join admission_tier t on t.id=i.tier_id join event_session s on s.id=t.session_id
   join event_programme p on p.listing_id=s.listing_id join organizer o on o.id=p.organizer_id join account u on u.id=o.owner_id
   where i.reservation_id=b.reservation_id and o.owner_id=? and u.role='EVENT_ORGANIZER')
  """;
 private static final String TOTALS="""
  count(*) as bookings,count(*) filter(where status='CONFIRMED') as confirmed,
  count(*) filter(where status='CANCELLED') as cancelled,
  coalesce(sum(subtotal),0) as subtotal,coalesce(sum(discount),0) as discounts,
  coalesce(sum(gift_amount),0) as gift_credit,coalesce(sum(paid_amount),0) as paid,
  coalesce(sum(refunded),0) as refunded,coalesce(sum(gift_restored),0) as gift_restored,
  coalesce(sum(paid_amount-refunded),0) as retained
  """;
 private Money money(Map<String,Object> r){return new Money(((Number)r.get("bookings")).longValue(),((Number)r.get("confirmed")).longValue(),((Number)r.get("cancelled")).longValue(),(BigDecimal)r.get("subtotal"),(BigDecimal)r.get("discounts"),(BigDecimal)r.get("gift_credit"),(BigDecimal)r.get("paid"),(BigDecimal)r.get("refunded"),(BigDecimal)r.get("gift_restored"),(BigDecimal)r.get("retained"));}
 @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
 @GetMapping("/api/v1/business/reports") Report business(@AuthenticationPrincipal Identity who,@RequestParam(required=false) LocalDate from,@RequestParam(required=false) LocalDate to){return report(who.user(),from,to);}
 @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
 @GetMapping("/api/v1/admin/reports") Report admin(@RequestParam(required=false) LocalDate from,@RequestParam(required=false) LocalDate to){return report(null,from,to);}
 private Report report(UUID owner,LocalDate from,LocalDate to){
  LocalDate today=LocalDate.now(ZoneId.of("Asia/Kolkata"));if(to==null)to=today;if(from==null)from=to.minusDays(29);
  if(from.isAfter(to)||ChronoUnit.DAYS.between(from,to)>365)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose an ordered date range of at most 366 days");
  var args=new ArrayList<Object>();args.add(Timestamp.from(from.atStartOfDay(ZoneId.of("Asia/Kolkata")).toInstant()));args.add(Timestamp.from(to.plusDays(1).atStartOfDay(ZoneId.of("Asia/Kolkata")).toInstant()));
  String scope="";if(owner!=null){scope=" and ("+SCOPE+")";args.add(owner);args.add(owner);args.add(owner);}
  String cte="""
   with scoped as(select b.*,coalesce(f.amount,0) as refunded,coalesce(f.gift_amount,0) as gift_restored
    from booking b left join demo_refund f on f.booking_id=b.id where b.created_at>=? and b.created_at<?
   """+scope+") ";
  var totals=money(db.queryForMap(cte+"select "+TOTALS+" from scoped",args.toArray()));
  var daily=db.queryForList(cte+"select (created_at at time zone 'Asia/Kolkata')::date::text as label,"+TOTALS+" from scoped group by (created_at at time zone 'Asia/Kolkata')::date order by label",args.toArray()).stream().map(r->new Group((String)r.get("label"),money(r))).toList();
  var venues=db.queryForList(cte+"select venue_name||' · '||city as label,"+TOTALS+" from scoped group by venue_id,venue_name,city order by label",args.toArray()).stream().map(r->new Group((String)r.get("label"),money(r))).toList();
  return new Report("DEMO","INR",from,to,"Bookings created during this IST date range; refunds reflect their current state. No real payouts.",totals,daily,venues);
 }
 @GetMapping("/api/v1/admin/health") Health health(){
  return db.queryForObject("""
   select clock_timestamp() as checked_at,(select count(*) from flyway_schema_history where success) as migrations,
    (select count(*) from reservation where status='RESERVED' and expires_at>now()) as holds,
    count(*) filter(where o.delivered_at is null) as pending,
    count(*) filter(where o.delivered_at is null and o.attempts>=10) as exhausted,
    extract(epoch from now()-min(n.created_at) filter(where o.delivered_at is null))::bigint as oldest
   from notification_outbox o join booking_notification n on n.id=o.notification_id
   """,(r,i)->new Health("UP",r.getTimestamp("checked_at").toInstant(),r.getLong("migrations"),r.getLong("holds"),r.getLong("pending"),r.getLong("exhausted"),r.getObject("oldest",Long.class)));
 }
 @GetMapping("/api/v1/admin/outbox") List<Delivery> outbox(){return db.query("""
  select o.id,o.attempts,o.last_error,o.delivered_at,n.created_at from notification_outbox o
  join booking_notification n on n.id=o.notification_id
  order by (o.delivered_at is null) desc,o.id desc limit 100
  """,(r,i)->new Delivery(r.getLong("id"),r.getLong("attempts"),r.getTimestamp("delivered_at")!=null?"DELIVERED":r.getLong("attempts")>=10?"EXHAUSTED":"PENDING",r.getString("last_error")==null?null:"Local notification delivery failed",r.getTimestamp("created_at").toInstant(),r.getTimestamp("delivered_at")==null?null:r.getTimestamp("delivered_at").toInstant()));}
 @PostMapping("/api/v1/admin/outbox/{id}/retry") @Transactional @ResponseStatus(HttpStatus.NO_CONTENT)
 void retry(@AuthenticationPrincipal Identity who,@PathVariable long id){
  var rows=db.queryForList("select delivered_at,attempts from notification_outbox where id=? for update",id);
  if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  if(rows.getFirst().get("delivered_at")!=null)throw new ResponseStatusException(HttpStatus.CONFLICT,"This notification was already delivered");
  if(((Number)rows.getFirst().get("attempts")).intValue()==0)throw new ResponseStatusException(HttpStatus.CONFLICT,"This notification is already queued");
  db.update("update notification_outbox set attempts=0,last_error=null where id=?",id);
  db.update("insert into operations_audit(actor_id,action,target) values(?,'RETRY_LOCAL_NOTIFICATION',?)",who.user(),Long.toString(id));
 }
}
