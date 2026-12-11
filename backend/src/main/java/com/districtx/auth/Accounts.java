package com.districtx.auth;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class Accounts {
    record SessionTokens(String access, String refresh, Instant expires) {}
    private final JdbcTemplate db;
    private final BCryptPasswordEncoder passwords;
    private final Mailbox mail;
    private final Tokens tokens;
    private final String dummy;
    private final SecureRandom random = new SecureRandom();

    Accounts(JdbcTemplate db, BCryptPasswordEncoder passwords, Mailbox mail, Tokens tokens) {
        this.db=db; this.passwords=passwords; this.mail=mail; this.tokens=tokens;
        dummy=passwords.encode(UUID.randomUUID().toString());
    }

    static ResponseStatusException denied() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid or expired credentials");
    }
    static String email(String value) { return value.strip().toLowerCase(Locale.ROOT); }
    static void checkPassword(String value) {
        if (value.length()<12 || value.getBytes(StandardCharsets.UTF_8).length>72)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Use at least 12 characters and at most 72 UTF-8 bytes");
    }
    @Transactional void register(String address, String password, String name) {
        checkPassword(password);
        UUID id=UUID.randomUUID();
        int inserted=db.update("insert into account(id,email,display_name,password_hash) values(?,?,?,?) on conflict(email) do nothing",
            id,email(address),name.strip(),passwords.encode(password));
        if (inserted==1) challenge(id,email(address),"verify");
    }
    private void challenge(UUID id, String address, String purpose) {
        byte[] bytes=new byte[32];
        random.nextBytes(bytes);
        String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        db.update("""
            insert into account_challenge values(?,?,?,now()+interval '20 minutes')
            on conflict(account_id,purpose) do update set digest=excluded.digest,expires_at=excluded.expires_at
            """,id,purpose,Tokens.digest(token));
        mail.send(address,purpose,token);
    }
    @Transactional void requestChallenge(String address, String purpose) {
        var ids=db.queryForList("select id from account where email=? and verified=? for update",
            UUID.class,email(address),purpose.equals("reset"));
        if (!ids.isEmpty()) challenge(ids.getFirst(),email(address),purpose);
    }
    @Transactional void complete(String raw, String purpose, String password) {
        if (purpose.equals("reset")) checkPassword(password);
        String digest=Tokens.digest(raw);
        var owners=db.queryForList("""
            select a.id from account a join account_challenge c on c.account_id=a.id
            where c.digest=? and c.purpose=? for update of a
            """,UUID.class,digest,purpose);
        if (owners.isEmpty() || db.update("delete from account_challenge where digest=? and purpose=? and expires_at>now()",digest,purpose)!=1)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid or expired code");
        UUID owner=owners.getFirst();
        if (purpose.equals("verify")) db.update("update account set verified=true where id=?",owner);
        else {
            db.update("update account set password_hash=? where id=?",passwords.encode(password),owner);
            db.update("update login_session set revoked=true where account_id=?",owner);
        }
    }
    @Transactional SessionTokens login(String address, String password) {
        var users=db.queryForList("select id,password_hash,verified from account where email=? for update",email(address));
        String hash=users.isEmpty()?null:(String)users.getFirst().get("password_hash");
        boolean matches=password.getBytes(StandardCharsets.UTF_8).length<=72 && passwords.matches(password,hash==null?dummy:hash);
        if (!matches || hash==null || !Boolean.TRUE.equals(users.getFirst().get("verified"))) throw denied();
        return open((UUID)users.getFirst().get("id"));
    }
    @Transactional SessionTokens google(String subject, String address, String name) {
        UUID id=UUID.randomUUID();
        db.update("""
            insert into account(id,email,display_name,google_subject,verified) values(?,?,?,?,true)
            on conflict do nothing
            """,id,email(address),name,subject);
        var ids=db.queryForList("select id from account where google_subject=? for update",UUID.class,subject);
        if(ids.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Use the existing sign-in method");
        return open(ids.getFirst());
    }
    private SessionTokens open(UUID user) {
        var who=new Tokens.Identity(user,UUID.randomUUID());
        var expires=Instant.now().plus(Duration.ofDays(14));
        var pair=issue(who,expires);
        db.update("insert into login_session(id,account_id,refresh_digest,expires_at) values(?,?,?,?)",
            who.session(),user,Tokens.digest(pair.refresh()),Timestamp.from(expires));
        return pair;
    }
    private SessionTokens issue(Tokens.Identity who, Instant expires) {
        return new SessionTokens(tokens.issue(who,"access",Instant.now().plusSeconds(600)),tokens.issue(who,"refresh",expires),expires);
    }
    @Transactional Optional<SessionTokens> rotate(String raw) {
        var who=tokens.verify(raw,"refresh").orElseThrow(Accounts::denied);
        var rows=db.queryForList("""
            select refresh_digest,expires_at from login_session where id=? and account_id=?
            and not revoked and expires_at>now() for update
            """,who.session(),who.user());
        if(rows.isEmpty()) return Optional.empty();
        var row=rows.getFirst();
        if(!Tokens.digest(raw).equals(row.get("refresh_digest"))) {
            db.update("update login_session set revoked=true where id=?",who.session());
            return Optional.empty(); // Commit replay revocation before the controller returns 401.
        }
        var pair=issue(who,((Timestamp)row.get("expires_at")).toInstant());
        db.update("update login_session set refresh_digest=? where id=?",Tokens.digest(pair.refresh()),who.session());
        return Optional.of(pair);
    }
    void logout(String raw) {
        tokens.verify(raw,"refresh").ifPresent(w -> revoke(w.user(),w.session()));
    }
    void revoke(UUID owner, UUID session) {
        db.update("update login_session set revoked=true where account_id=? and id=?",owner,session);
    }
    Map<String,Object> profile(UUID owner) {
        var result=db.queryForMap("""
            select a.email,a.display_name,a.role,r.permission,a.category,a.marketing
            from account a join app_role r on r.name=a.role where a.id=?
            """,owner);
        result.put("favouriteCities",db.queryForList("""
            select c.slug from city c join favourite_city f on f.city_id=c.id where f.account_id=? order by c.slug
            """,String.class,owner));
        return result;
    }
    @Transactional void update(UUID owner, AuthApi.Settings settings) {
        db.update("update account set display_name=?,category=?,marketing=? where id=?",
            settings.displayName().strip(),settings.category(),settings.marketing(),owner);
        db.update("delete from favourite_city where account_id=?",owner);
        for(String slug:settings.favouriteCities()) {
            if(db.update("insert into favourite_city select ?,id from city where slug=?",owner,slug)!=1)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unknown city");
        }
    }
    List<Map<String,Object>> sessions(UUID owner) {
        return db.queryForList("""
            select id,created_at,expires_at from login_session where account_id=? and not revoked
            and expires_at>now() order by created_at desc
            """,owner);
    }
    @Transactional void delete(UUID owner, String password) {
        db.execute("select pg_advisory_xact_lock(784219)");
        String hash=db.queryForObject("select password_hash from account where id=? for update",String.class,owner);
        if(hash==null || password.getBytes(StandardCharsets.UTF_8).length>72 || !passwords.matches(password,hash)) throw denied();
        if(db.queryForObject("select count(*) from booking where owner_id=? and status='CONFIRMED' and ends_at>now()",Integer.class,owner)>0)
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"Cancel confirmed demo bookings before deleting your account");
        db.update("delete from account where id=?",owner);
    }
}
