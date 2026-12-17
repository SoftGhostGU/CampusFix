package campus;

import java.security.Principal;
import java.util.*;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@SpringBootApplication
@RestController
@RequestMapping("/api")
public class Application {
    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
        SpringApplication.run(Application.class, args);
    }
    private final JdbcTemplate db;
    public Application(JdbcTemplate db) {this.db=db;}

    @Bean BCryptPasswordEncoder encoder() {return new BCryptPasswordEncoder();}
    @Bean UserDetailsService accounts() {
        return name -> db.query("select * from users where username=?", (rs,i) ->
            User.withUsername(rs.getString("username")).password(rs.getString("password_hash"))
                .roles(rs.getString("role")).build(),name)
            .stream().findFirst().orElseThrow(()->new UsernameNotFoundException("用户不存在"));
    }
    @Bean SecurityFilterChain chain(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(auth->auth
                .requestMatchers("/api/auth/csrf","/error").permitAll()
                .requestMatchers("/api/admins","/api/stats/**").hasRole("ADMIN")
                .anyRequest().authenticated())
            .exceptionHandling(e->e.authenticationEntryPoint((q,r,x)->r.setStatus(401)))
            .formLogin(f->f.loginProcessingUrl("/api/auth/login")
                .successHandler((q,r,a)->r.setStatus(204)).failureHandler((q,r,x)->r.setStatus(401)).permitAll())
            .logout(l->l.logoutUrl("/api/auth/logout").logoutSuccessHandler((q,r,a)->r.setStatus(204)))
            .build();
    }
    @GetMapping("/auth/csrf") public CsrfToken token(CsrfToken csrf){return csrf;}
    @GetMapping("/me") public Map<String,Object> me(Principal p){
        return db.queryForMap("select id,username,name,role,phone,email from users where username=?",p.getName());
    }
    @PatchMapping("/me") public Map<String,Object> edit(Principal p,@RequestBody Map<String,String> fields){
        String name=fields.getOrDefault("name","").strip(),phone=fields.getOrDefault("phone","").strip(),email=fields.getOrDefault("email","").strip();
        if(name.isEmpty()||name.length()>40||!phone.matches("([0-9]{11})?")||email.length()>120||!email.matches("([^@ ]+@[^@ ]+[.][^@ ]+)?"))
            throw new ResponseStatusException(BAD_REQUEST);
        db.update("update users set name=?,phone=?,email=? where username=?",name,phone,email,p.getName());
        return me(p);
    }
    @GetMapping("/admins") public List<?> admins(){return db.queryForList("select id,name from users where role='ADMIN' order by id");}
    @GetMapping("/options") public Map<String,Object> options(){return Map.of("categories",Orders.CATS,"buildings",Orders.BUILDINGS);}
}
