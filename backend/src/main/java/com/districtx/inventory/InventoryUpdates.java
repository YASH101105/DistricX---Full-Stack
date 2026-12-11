package com.districtx.inventory;

import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public class InventoryUpdates {
    private final JdbcTemplate db;
    private final ObjectProvider<RedisInventoryBridge> redis;
    private final ConcurrentHashMap<String,Group> groups=new ConcurrentHashMap<>();
    private final ExecutorService sender=Executors.newVirtualThreadPerTaskExecutor();
    private static class Group {volatile long version;final Set<Client> clients=ConcurrentHashMap.newKeySet();Group(long v){version=v;}}
    private static class Client {final SseEmitter emitter=new SseEmitter(120000L);final String ip;final AtomicBoolean sending=new AtomicBoolean();Client(String ip){this.ip=ip;}}
    public InventoryUpdates(JdbcTemplate db,ObjectProvider<RedisInventoryBridge> redis){this.db=db;this.redis=redis;}
    public synchronized SseEmitter subscribe(String kind,long id,String ip){
        int total=groups.values().stream().mapToInt(g->g.clients.size()).sum();
        long fromIp=groups.values().stream().flatMap(g->g.clients.stream()).filter(c->c.ip.equals(ip)).count();
        if(total>=256||fromIp>=8)throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Live connection limit reached; periodic refresh remains available");
        var versions=db.queryForList("select version from inventory_revision where kind=? and resource_id=?",Long.class,kind,id);
        if(versions.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Inventory unavailable");
        String key=kind+":"+id;var group=groups.computeIfAbsent(key,k->new Group(versions.getFirst()));var client=new Client(ip);group.clients.add(client);
        Runnable remove=()->remove(key,group,client);
        client.emitter.onCompletion(remove);client.emitter.onTimeout(()->{remove.run();client.emitter.complete();});client.emitter.onError(e->remove.run());
        send(key,group,client,"inventory",versions.getFirst());
        return client.emitter;
    }
    private synchronized void remove(String key,Group group,Client client){group.clients.remove(client);if(group.clients.isEmpty())groups.remove(key,group);}
    private void send(String key,Group group,Client client,String name,long version){
        if(!client.sending.compareAndSet(false,true))return;
        sender.execute(()->{try{client.emitter.send(SseEmitter.event().name(name).id(Long.toString(version)).reconnectTime(3000).data(Map.of("version",version)));}
            catch(Exception ex){remove(key,group,client);client.emitter.complete();}finally{client.sending.set(false);}});
    }
    // Redis is a refresh hint, never the source of seat ownership or availability.
    public void hint(String key){var group=groups.get(key);if(group!=null)for(var c:group.clients)send(key,group,c,"invalidate",group.version);}
    @Scheduled(fixedDelay=1000)
    public void poll(){
        groups.forEach((key,group)->{
            String[] parts=key.split(":");
            long version=db.queryForObject("select version from inventory_revision where kind=? and resource_id=?",Long.class,parts[0],Long.parseLong(parts[1]));
            if(version!=group.version){group.version=version;for(var c:group.clients)send(key,group,c,"inventory",version);var bridge=redis.getIfAvailable();if(bridge!=null)bridge.publish(key);}
        });
    }
    @Scheduled(fixedDelay=15000)
    public void heartbeat(){groups.forEach((key,g)->g.clients.forEach(c->send(key,g,c,"heartbeat",g.version)));}
    @PreDestroy void stop(){groups.values().forEach(g->g.clients.forEach(c->c.emitter.complete()));sender.shutdownNow();}
}
@RestController
class InventoryStreamApi {
    private final InventoryUpdates updates;
    InventoryStreamApi(InventoryUpdates updates){this.updates=updates;}
    @GetMapping(value="/api/v1/cinema/shows/{id}/stream",produces=MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<SseEmitter> cinema(@PathVariable long id,HttpServletRequest request){return stream("cinema",id,request);}
    @GetMapping(value="/api/v1/events/sessions/{id}/stream",produces=MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<SseEmitter> event(@PathVariable long id,HttpServletRequest request){return stream("event",id,request);}
    private ResponseEntity<SseEmitter> stream(String kind,long id,HttpServletRequest request){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Accel-Buffering","no").body(updates.subscribe(kind,id,request.getRemoteAddr()));
    }
}
