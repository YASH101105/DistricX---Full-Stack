package com.districtx.ticket;

import com.districtx.auth.Tokens.Identity;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.common.BitMatrix;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.*;
import java.sql.Timestamp;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
class Tickets {
 private final JdbcTemplate db;
 Tickets(JdbcTemplate db){this.db=db;}
 private Map<String,Object> owned(UUID owner,UUID booking){
  var rows=db.queryForList("select t.id as ticket_id,t.redeemed_at,b.* from demo_ticket t join booking b on b.id=t.booking_id where b.id=? and b.owner_id=?",booking,owner);
  if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);return rows.getFirst();
 }
 private BitMatrix matrix(Map<String,Object> b) throws Exception{return new QRCodeWriter().encode("DX-DEMO:"+b.get("ticket_id"),BarcodeFormat.QR_CODE,240,240);}
 @GetMapping("/api/v1/me/bookings/{id}/ticket") Map<String,Object> ticket(@AuthenticationPrincipal Identity who,@PathVariable UUID id){var b=owned(who.user(),id);b.put("code","DX-DEMO:"+b.get("ticket_id"));return b;}
 @GetMapping("/api/v1/me/bookings/{id}/ticket.svg") ResponseEntity<String> svg(@AuthenticationPrincipal Identity who,@PathVariable UUID id) throws Exception{
  var b=owned(who.user(),id);var m=matrix(b);var svg=new StringBuilder("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 240 240\" role=\"img\" aria-label=\"DEMO ticket QR code\"><rect width=\"240\" height=\"240\" fill=\"white\"/><path fill=\"black\" d=\"");
  for(int y=0;y<240;y++)for(int x=0;x<240;x++)if(m.get(x,y))svg.append("M").append(x).append(' ').append(y).append("h1v1h-1z");svg.append("\"/></svg>");
  return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.valueOf("image/svg+xml")).body(svg.toString());
 }
 @GetMapping("/api/v1/me/bookings/{id}/ticket.pdf") ResponseEntity<byte[]> pdf(@AuthenticationPrincipal Identity who,@PathVariable UUID id) throws Exception{
  var b=owned(who.user(),id);var m=matrix(b);
  try(var doc=new PDDocument();var out=new ByteArrayOutputStream()){
   var page=new PDPage(PDRectangle.A4);doc.addPage(page);
   try(var canvas=new PDPageContentStream(doc,page)){
    canvas.setNonStrokingColor(0.08f,0.06f,0.10f);canvas.addRect(0,0,595,842);canvas.fill();
    canvas.setNonStrokingColor(0.76f,0.59f,1f);text(canvas,"districtX",42,785,30);
    canvas.setNonStrokingColor(1f,1f,1f);text(canvas,"DEMO TICKET - NOT VALID FOR REAL ADMISSION",42,747,13);
    text(canvas,b.get("title").toString(),42,708,19);text(canvas,b.get("venue_name")+", "+b.get("city"),42,678,12);
    text(canvas,DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a 'IST'").withZone(ZoneId.of("Asia/Kolkata")).format(((Timestamp)b.get("starts_at")).toInstant()),42,654,12);
    String summary=b.get("summary").toString();if(summary.length()>288)summary=summary.substring(0,285)+"...";for(int i=0;i<summary.length();i+=72)text(canvas,summary.substring(i,Math.min(i+72,summary.length())),42,625-(i/72)*18,10);
    text(canvas,"Booking: "+id,42,540,10);text(canvas,"Status: "+b.get("status")+(b.get("redeemed_at")!=null?" / REDEEMED":""),42,520,11);
    canvas.setNonStrokingColor(1f,1f,1f);canvas.addRect(42,240,240,240);canvas.fill();canvas.setNonStrokingColor(0f,0f,0f);
    for(int y=0;y<240;y++)for(int x=0;x<240;x++)if(m.get(x,y))canvas.addRect(42+x,479-y,1,1);canvas.fill();
    canvas.setNonStrokingColor(1f,1f,1f);text(canvas,"Simulated payment: INR "+b.get("paid_amount"),42,210,12);
    text(canvas,"Gift credit: INR "+b.get("gift_amount")+" / Discount: INR "+b.get("discount"),42,190,11);
    text(canvas,"No real money was charged. Present only in the DistrictX demo.",42,155,11);
    text(canvas,"Cancellation and redemption status are checked online at scan time.",42,135,10);
   }
   doc.save(out);return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_PDF).header("Content-Disposition","attachment; filename=\"DistrictX-DEMO-"+id+".pdf\"").body(out.toByteArray());
  }
 }
 private void text(PDPageContentStream c,String value,float x,float y,float size) throws IOException{
  // Standard PDF font fallback: preserve an ASCII receipt even for unsupported glyphs.
  String safe=value.replace("×","x").replace("₹","INR ").replace("·"," / ").replace("–","-").replace("—","-")
   .replace("’","'").replace("‘","'").replace("“","\"").replace("”","\"").replaceAll("[^\\x20-\\x7E]","?");
  var font=new PDType1Font(Standard14Fonts.FontName.HELVETICA);
  while(size>9 && font.getStringWidth(safe)/1000*size>511)size-=0.5f;
  if(font.getStringWidth(safe)/1000*size>511){while(safe.length()>1 && font.getStringWidth(safe+"...")/1000*size>511)safe=safe.substring(0,safe.length()-1);safe+="...";}
  c.beginText();c.setFont(font,size);c.newLineAtOffset(x,y);c.showText(safe);c.endText();
 }
 record Scan(@NotBlank @Size(max=64) String code) {}
 @PostMapping("/api/v1/verification/scan") @Transactional Map<String,Object> scan(@AuthenticationPrincipal Identity who,@Valid @RequestBody Scan request){
  db.execute("select pg_advisory_xact_lock(784219)");UUID id;
  try{if(!request.code().startsWith("DX-DEMO:"))throw new IllegalArgumentException();id=UUID.fromString(request.code().substring(8));}
  catch(IllegalArgumentException e){return result(who.user(),null,"INVALID",null);}
  var rows=db.queryForList("""
   select t.id,t.redeemed_at,b.id as booking_id,b.title,b.summary,b.status,b.starts_at,b.ends_at
   from demo_ticket t join booking b on b.id=t.booking_id join verifier_assignment a on a.venue_id=b.venue_id
   where t.id=? and a.account_id=? for update of t,b
   """,id,who.user());
  if(rows.isEmpty())return result(who.user(),null,"INVALID_OR_UNASSIGNED",null);
  var b=rows.getFirst();String status;
  if(!b.get("status").equals("CONFIRMED"))status="CANCELLED";
  else if(b.get("redeemed_at")!=null)status="ALREADY_REDEEMED";
  else {Instant now=db.queryForObject("select clock_timestamp()",Timestamp.class).toInstant();
   if(now.isBefore(((Timestamp)b.get("starts_at")).toInstant().minusSeconds(7200)))status="TOO_EARLY";
   else if(!now.isBefore(((Timestamp)b.get("ends_at")).toInstant()))status="EXPIRED";
   else {db.update("update demo_ticket set redeemed_at=now(),redeemed_by=? where id=?",who.user(),id);status="ADMITTED";}
  }
  return result(who.user(),id,status,b);
 }
 private Map<String,Object> result(UUID actor,UUID ticket,String status,Map<String,Object> booking){
  db.update("insert into ticket_scan_audit(actor_id,ticket_id,result) values(?,?,?)",actor,ticket,status);
  return booking==null?Map.of("result",status,"mode","DEMO"):Map.of("result",status,"mode","DEMO","title",booking.get("title"),"summary",booking.get("summary"));
 }
}
