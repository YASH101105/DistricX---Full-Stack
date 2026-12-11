package com.districtx.auth;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.List;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
class Security {
    @Bean BCryptPasswordEncoder passwords() { return new BCryptPasswordEncoder(12); }

    @Bean SecurityFilterChain routes(HttpSecurity http, Tokens tokens, JdbcTemplate db) throws Exception {
        var guard = new OncePerRequestFilter() {
            @Override protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain next)
                    throws IOException, ServletException {
                // A custom header requires a CORS preflight. This API accepts only same-origin browser clients.
                if (!List.of("GET","HEAD","OPTIONS").contains(req.getMethod())
                        && !"1".equals(req.getHeader("X-DistrictX-Request"))) {
                    res.setStatus(403);
                    return;
                }
                String header = req.getHeader("Authorization");
                if (header != null && header.startsWith("Bearer ")) {
                    tokens.verify(header.substring(7), "access").ifPresent(who -> {
                        var authorities = db.query("""
                            select r.name, r.permission from login_session s join account a on a.id=s.account_id
                            join app_role r on a.role=r.name where s.id=? and s.account_id=?
                            and not s.revoked and s.expires_at>now() and a.verified
                            """, (rs,i) -> List.of(new SimpleGrantedAuthority("ROLE_"+rs.getString(1)),
                                new SimpleGrantedAuthority(rs.getString(2))), who.session(), who.user());
                        if (!authorities.isEmpty()) SecurityContextHolder.getContext().setAuthentication(
                            UsernamePasswordAuthenticationToken.authenticated(who, null, authorities.getFirst()));
                    });
                }
                next.doFilter(req,res);
            }
        };
        return http.csrf(c -> c.disable()).sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .requestCache(c -> c.disable()).addFilterBefore(guard, UsernamePasswordAuthenticationFilter.class)
            .authorizeHttpRequests(a -> a.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .requestMatchers("/api/v1/health","/actuator/health","/api/v1/auth/**").permitAll()
                .requestMatchers(org.springframework.http.HttpMethod.GET,"/api/v1/discovery/**","/api/v1/cinema/**","/api/v1/events/**","/api/v1/activities/**").permitAll()
                .requestMatchers("/api/v1/activity-management/**").hasAnyRole("RESTAURANT_MANAGER","SPORTS_VENUE_MANAGER")
                .requestMatchers("/api/v1/verification/**").hasRole("TICKET_VERIFIER")
                .requestMatchers("/api/v1/event-management/**").hasRole("EVENT_ORGANIZER")
                .requestMatchers("/api/v1/cinema-management/**").hasRole("CINEMA_MANAGER")
                .requestMatchers("/api/v1/admin/**").hasAnyRole("ADMIN","SUPER_ADMIN")
                .requestMatchers("/api/v1/support/**").hasAnyRole("SUPPORT_AGENT","ADMIN","SUPER_ADMIN")
                .requestMatchers("/api/v1/business/**").hasAnyRole("CINEMA_MANAGER","EVENT_ORGANIZER","RESTAURANT_MANAGER","SPORTS_VENUE_MANAGER")
                .requestMatchers("/api/v1/me","/api/v1/me/**").authenticated().anyRequest().denyAll())
            .exceptionHandling(e -> e.authenticationEntryPoint((req,res,ex) -> res.setStatus(401))).build();
    }
}
