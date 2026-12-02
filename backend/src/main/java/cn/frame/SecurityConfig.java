package cn.frame;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
class SecurityConfig {
    @Bean SecretKey signingKey(@Value("${frame.secret}") String value) {
        byte[] bytes=value.getBytes(StandardCharsets.UTF_8);
        if(bytes.length<32) throw new IllegalArgumentException("JWT_SECRET 至少需要 32 字节");
        return new SecretKeySpec(bytes,"HmacSHA256");
    }
    @Bean JwtEncoder encoder(SecretKey key) { return new NimbusJwtEncoder(new ImmutableSecret<>(key)); }
    @Bean JwtDecoder decoder(SecretKey key) { return NimbusJwtDecoder.withSecretKey(key).build(); }
    @Bean BCryptPasswordEncoder passwords() { return new BCryptPasswordEncoder(); }

    static void reject(HttpServletResponse response,int status,String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":"+status+",\"message\":\""+message+"\",\"data\":null}");
    }
    @Bean SecurityFilterChain chain(HttpSecurity http) throws Exception {
        // Mutation requests require a custom header. No cross-origin CORS grants are configured.
        var requestHeader = new OncePerRequestFilter() {
            protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain next)
                    throws ServletException,IOException {
                if (!Set.of("GET","HEAD","OPTIONS").contains(req.getMethod()) &&
                    !"1".equals(req.getHeader("X-Frame-Request"))) {
                    reject(res,403,"缺少请求校验标记"); return;
                }
                next.doFilter(req,res);
            }
        };
        return http.csrf(c->c.disable()).sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .addFilterBefore(requestHeader,BearerTokenAuthenticationFilter.class)
            .authorizeHttpRequests(a->a
                .requestMatchers(HttpMethod.POST,"/api/auth/login","/api/auth/register","/api/auth/logout").permitAll()
                .requestMatchers("/api/docs","/api/openapi/**","/api/swagger-ui/**","/swagger-ui/**","/error").permitAll()
                .anyRequest().authenticated())
            .oauth2ResourceServer(o->o.bearerTokenResolver(req->{
                String path=req.getServletPath();
                if (path.equals("/api/auth/login") || path.equals("/api/auth/register") || path.equals("/api/auth/logout")) return null;
                if(req.getCookies()!=null) for(var c:req.getCookies())
                    if(c.getName().equals("FRAME_SESSION") && !c.getValue().isBlank()) return c.getValue();
                return null;
            }).jwt(j->{}).authenticationEntryPoint((req,res,e)->reject(res,401,"请先登录或重新登录")))
            .build();
    }
}
