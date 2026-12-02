package cn.frame;

import static cn.frame.Database.args;
import java.time.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
class Accounts {
    record Credentials(@NotBlank @Size(min=3,max=48) String username,@NotNull @Size(min=8,max=72) String password) {}
    private final Database db;
    private final BCryptPasswordEncoder passwords;
    private final JwtEncoder encoder;
    private final boolean secure;
    Accounts(Database db, BCryptPasswordEncoder passwords,JwtEncoder encoder,@Value("${frame.secure-cookie}") boolean secure) {
        this.db=db; this.passwords=passwords; this.encoder=encoder; this.secure=secure;
    }
    private Object user(Jwt jwt) { return Map.of("id",Long.valueOf(jwt.getSubject()),"username",jwt.getClaimAsString("username")); }
    @GetMapping("/me") Api me(@AuthenticationPrincipal Jwt jwt) { return Api.ok(user(jwt)); }
    private String cookie(String value,long seconds) {
        return ResponseCookie.from("FRAME_SESSION",value).path("/api").httpOnly(true).secure(secure)
            .sameSite("Strict").maxAge(seconds).build().toString();
    }
    @PostMapping("/register") Api register(@Valid @RequestBody Credentials f) {
        String name=f.username().strip();
        if(name.length()<3 || f.password().getBytes(StandardCharsets.UTF_8).length>72) throw new Problem(400,"用户名过短或密码超过 72 字节");
        db.write("register",args("username",name,"hash",passwords.encode(f.password())));
        return Api.ok(null);
    }
    @PostMapping("/login") ResponseEntity<Api> login(@Valid @RequestBody Credentials f) {
        Map<String,Object> account=db.one("account",args("username",f.username().strip()));
        if(account==null || f.password().getBytes(StandardCharsets.UTF_8).length>72 || !passwords.matches(f.password(),(String)account.get("hash")))
            throw new Problem(401,"用户名或密码不正确");
        Instant now=Instant.now();
        var claims=JwtClaimsSet.builder().subject(account.get("id").toString()).claim("username",account.get("username"))
            .issuedAt(now).expiresAt(now.plusSeconds(28800)).build();
        var token=encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),claims));
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE,cookie(token.getTokenValue(),28800)).body(Api.ok(user(token)));
    }
    @PostMapping("/logout") ResponseEntity<Api> logout() {
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE,cookie("",0)).body(Api.ok(null));
    }
}
