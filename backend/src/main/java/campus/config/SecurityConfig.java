package campus.config;

import campus.exception.ApiError;
import campus.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {
    private final ObjectMapper json;

    public SecurityConfig(ObjectMapper json) {
        this.json = json;
    }

    @Bean
    BCryptPasswordEncoder encoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    UserDetailsService accounts(UserRepository users) {
        return name -> users.credentials(name)
                .map(account -> User.withUsername(account.username()).password(account.hash())
                        .roles(account.role()).build())
                .orElseThrow(() -> new UsernameNotFoundException("用户不存在"));
    }

    @Bean
    SecurityFilterChain chain(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(auth -> auth
                        // Only the server's completion dispatch can outlive the authenticated session.
                        .requestMatchers(request -> request.getDispatcherType() == jakarta.servlet.DispatcherType.ASYNC
                                && "/api/notices/stream".equals(request.getServletPath())).permitAll()
                        .requestMatchers("/api/auth/csrf", "/error").permitAll()
                        .requestMatchers("/api/ops/**", "/api/docs", "/api/docs/**", "/api/docs.yaml",
                                "/api/swagger-ui.html", "/api/swagger-ui/**", "/swagger-ui/**",
                                "/api/admin/**", "/api/admins", "/api/stats/**", "/api/ai/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((q, r, e) -> reject(r, HttpStatus.UNAUTHORIZED, "请重新登录"))
                        .accessDeniedHandler((q, r, e) -> reject(r, HttpStatus.FORBIDDEN, "登录已过期或无操作权限，请刷新")))
                .formLogin(form -> form.loginProcessingUrl("/api/auth/login")
                        .successHandler((q, r, a) -> r.setStatus(204))
                        .failureHandler((q, r, e) -> reject(r, HttpStatus.UNAUTHORIZED, "账号或密码错误"))
                        .permitAll())
                .logout(logout -> logout.logoutUrl("/api/auth/logout")
                        .logoutSuccessHandler((q, r, a) -> r.setStatus(204)))
                .build();
    }

    private void reject(HttpServletResponse response, HttpStatus status, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType("application/json;charset=UTF-8");
        json.writeValue(response.getOutputStream(), ApiError.of(status, message));
    }
}
