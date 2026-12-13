package com.districtx.notification;

import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Local delivery sink: no paid SMS, push or mail provider. In-app notifications are committed with booking state. */
@Service
class OutboxDelivery {
 private final JdbcTemplate db;private final Path directory;
 OutboxDelivery(JdbcTemplate db,@Value("${districtx.notification-dir:.districtx-notifications}") String directory){this.db=db;this.directory=Path.of(directory);}
 @Scheduled(fixedDelay=5000) @Transactional public void deliver(){
  var rows=db.queryForList("""
   select o.id,n.owner_id,n.booking_id,n.waitlist_id,n.message from notification_outbox o join booking_notification n on n.id=o.notification_id
   where o.delivered_at is null and o.attempts<10 order by o.id limit 20 for update of o skip locked
   """);
  if(rows.isEmpty())return;
  try{Files.createDirectories(directory);try{Files.setPosixFilePermissions(directory,PosixFilePermissions.fromString("rwx------"));}catch(UnsupportedOperationException ignored){}}
  catch(IOException ex){
   for(var row:rows)db.update("update notification_outbox set attempts=attempts+1,last_error='Local delivery directory unavailable' where id=?",row.get("id"));
   return;
  }
  for(var row:rows){
   try{
    Path file=directory.resolve("notice-"+row.get("id")+".txt");
    String content="DistrictX DEMO notification\nAccount: "+row.get("owner_id")+"\n"+(row.get("booking_id")==null?"Availability alert: "+row.get("waitlist_id"):"Booking: "+row.get("booking_id"))+"\n"+row.get("message")+"\n";
    // Deterministic file name makes delivery retries idempotent after a process crash.
    Path temp=Files.createTempFile(directory,"notice-",".tmp");
    try{Files.writeString(temp,content);try{Files.setPosixFilePermissions(temp,PosixFilePermissions.fromString("rw-------"));}catch(UnsupportedOperationException ignored){}
     Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
    }finally{Files.deleteIfExists(temp);}
    db.update("update notification_outbox set delivered_at=now(),attempts=attempts+1,last_error=null where id=?",row.get("id"));
   }catch(IOException ex){db.update("update notification_outbox set attempts=attempts+1,last_error='Local delivery failed' where id=?",row.get("id"));}
  }
 }
}
