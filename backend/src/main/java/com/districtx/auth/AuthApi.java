package com.districtx.auth;

import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class AuthApi {
    record Registration(@NotBlank @Email @Size(max=254) String email,@NotNull @Size(max=72) String password,
                        @NotBlank @Size(max=80) String displayName) {}
    record Login(@NotBlank @Email @Size(max=254) String email,@NotBlank @Size(max=72) String password) {}
    record Address(@NotBlank @Email @Size(max=254) String email) {}
    record Code(@NotBlank @Size(max=128) String token) {}
    record Reset(@NotBlank @Size(max=128) String token,@NotNull @Size(max=72) String password) {}
    record Google(@NotBlank @Size(max=8192) String credential) {}
    record Password(@NotBlank @Size(max=72) String password) {}
    record Settings(@NotBlank @Size(max=80) String displayName,@Pattern(regexp="MOVIES|EVENTS|DINING|SPORTS") String category,
                    @NotNull Boolean marketing,@NotNull @Size(max=10) Set<@NotBlank @Size(max=80) String> favouriteCities) {}
    private final Accounts accounts;
    private final Throttle throttle;
    private final GoogleIdentity google;
    private final boolean secure;
    AuthApi(Accounts accounts, Throttle throttle, GoogleIdentity google,@Value("${districtx.auth.secure-cookie}") boolean secure) {
        this.accounts=accounts; this.throttle=throttle; this.google=google; this.secure=secure;
    }
    private void limit(HttpServletRequest req, String group, String address, int max) {
        throttle.hit("ip:"+group,req.getRemoteAddr(),60);
        throttle.hit(group,Accounts.email(address),max);
    }
    @PostMapping("/auth/register") @ResponseStatus(HttpStatus.ACCEPTED)
    void register(@Valid @RequestBody Registration form,HttpServletRequest req) {
        limit(req,"register",form.email(),5);
        accounts.register(form.email(),form.password(),form.displayName());
    }
    @PostMapping("/auth/resend") @ResponseStatus(HttpStatus.ACCEPTED)
    void resend(@Valid @RequestBody Address form,HttpServletRequest req) {
        limit(req,"verify",form.email(),4);
        accounts.requestChallenge(form.email(),"verify");
    }
    @PostMapping("/auth/forgot") @ResponseStatus(HttpStatus.ACCEPTED)
    void forgot(@Valid @RequestBody Address form,HttpServletRequest req) {
        limit(req,"reset",form.email(),4);
        accounts.requestChallenge(form.email(),"reset");
    }
    @PostMapping("/auth/verify") @ResponseStatus(HttpStatus.NO_CONTENT)
    void verify(@Valid @RequestBody Code form,HttpServletRequest req) {
        throttle.hit("consume",req.getRemoteAddr(),60);
        accounts.complete(form.token(),"verify",null);
    }
    @PostMapping("/auth/reset") @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@Valid @RequestBody Reset form,HttpServletRequest req) {
        throttle.hit("consume",req.getRemoteAddr(),60);
        accounts.complete(form.token(),"reset",form.password());
    }
    @PostMapping("/auth/login")
    Map<String,String> login(@Valid @RequestBody Login form,HttpServletRequest req,HttpServletResponse res) {
        limit(req,"login",form.email(),10);
        return deliver(accounts.login(form.email(),form.password()),res);
    }
    @PostMapping("/auth/google")
    Map<String,String> googleLogin(@Valid @RequestBody Google data,HttpServletRequest req,HttpServletResponse res) {
        throttle.hit("google",req.getRemoteAddr(),30);
        var id=google.verify(data.credential());
        return deliver(accounts.google(id.getSubject(),id.getClaimAsString("email"),
            Optional.ofNullable(id.getClaimAsString("name")).orElse("Customer")),res);
    }
    @PostMapping("/auth/refresh")
    Map<String,String> refresh(@CookieValue(name="dx_refresh",required=false) String raw,HttpServletResponse res) {
        return deliver(accounts.rotate(raw).orElseThrow(Accounts::denied),res);
    }
    @PostMapping("/auth/logout") @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@CookieValue(name="dx_refresh",required=false) String raw,HttpServletResponse res) {
        accounts.logout(raw); cookie(res,"",0);
    }
    private void cookie(HttpServletResponse res,String value,long age) {
        res.addHeader(HttpHeaders.SET_COOKIE,ResponseCookie.from("dx_refresh",value).httpOnly(true).secure(secure)
            .sameSite("Strict").path("/api/v1/auth").maxAge(age).build().toString());
    }
    private Map<String,String> deliver(Accounts.SessionTokens pair,HttpServletResponse res) {
        cookie(res,pair.refresh(),Duration.between(Instant.now(),pair.expires()).toSeconds());
        return Map.of("accessToken",pair.access(),"tokenType","Bearer");
    }

    @GetMapping("/me") Map<String,Object> profile(@AuthenticationPrincipal Tokens.Identity who) {
        return accounts.profile(who.user());
    }
    @PutMapping("/me") @ResponseStatus(HttpStatus.NO_CONTENT)
    void settings(@AuthenticationPrincipal Tokens.Identity who,@Valid @RequestBody Settings form) {
        accounts.update(who.user(),form);
    }
    @GetMapping("/me/sessions")
    List<Map<String,Object>> sessions(@AuthenticationPrincipal Tokens.Identity who) { return accounts.sessions(who.user()); }
    @DeleteMapping("/me/sessions/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@AuthenticationPrincipal Tokens.Identity who,@PathVariable UUID id) { accounts.revoke(who.user(),id); }
    @DeleteMapping("/me") @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Tokens.Identity who,@Valid @RequestBody Password data,HttpServletResponse res) {
        throttle.hit("delete",who.user().toString(),10);
        accounts.delete(who.user(),data.password()); cookie(res,"",0);
    }
    @GetMapping("/admin/access") Map<String,Boolean> admin() { return Map.of("authorized",true); }
}
