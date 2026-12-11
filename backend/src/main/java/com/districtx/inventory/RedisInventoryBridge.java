package com.districtx.inventory;

import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name="districtx.redis.enabled",havingValue="true")
class RedisInventoryBridge {
    private final String node=UUID.randomUUID().toString();
    private final StringRedisTemplate redis;
    private final RedisMessageListenerContainer listener=new RedisMessageListenerContainer();
    private volatile boolean available;
    RedisInventoryBridge(StringRedisTemplate redis,RedisConnectionFactory factory,ObjectProvider<InventoryUpdates> updates){
        this.redis=redis;listener.setConnectionFactory(factory);listener.setAutoStartup(false);listener.setMaxSubscriptionRegistrationWaitingTime(1000);
        listener.addMessageListener((message,pattern)->{
            String[] data=new String(message.getBody(),StandardCharsets.UTF_8).split("\\|",2);
            if(data.length==2&&!data[0].equals(node)&&data[1].matches("(cinema|event):[0-9]{1,18}"))updates.getObject().hint(data[1]);
        },new ChannelTopic("districtx:inventory"));
        listener.afterPropertiesSet();
    }
    @Scheduled(fixedDelayString="${districtx.redis.reconnect-ms:30000}")
    void reconnect(){
        try(var connection=redis.getConnectionFactory().getConnection()){connection.ping();if(!listener.isRunning())listener.start();available=true;}
        catch(Exception e){available=false;LoggerFactory.getLogger(getClass()).warn("Local Redis unavailable; PostgreSQL inventory polling remains active");}
    }
    void publish(String key){if(!available)return;try{redis.convertAndSend("districtx:inventory",node+"|"+key);}catch(Exception e){available=false;}}
    @PreDestroy void stop() throws Exception {listener.destroy();}
}
