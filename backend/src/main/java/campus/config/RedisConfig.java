package campus.config;

import campus.exception.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.*;
import org.springframework.data.redis.cache.*;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.session.data.redis.config.annotation.web.http.EnableRedisHttpSession;
import org.springframework.session.web.http.DefaultCookieSerializer;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.*;

@Configuration
@ConditionalOnProperty(name="campus.redis",havingValue="true")
@EnableRedisHttpSession(redisNamespace="campusfix:session",maxInactiveIntervalInSeconds=28800)
@EnableCaching
public class RedisConfig implements WebMvcConfigurer {
    private final StringRedisTemplate redis;
    private static final DefaultRedisScript<Long> LIMIT = new DefaultRedisScript<>("""
            local requests = redis.call('INCR', KEYS[1])
            if requests == 1 then redis.call('EXPIRE', KEYS[1], 60) end
            return requests
            """,Long.class);

    public RedisConfig(StringRedisTemplate redis) { this.redis = redis; }

    @Bean
    DefaultCookieSerializer cookieSerializer() {
        var cookie = new DefaultCookieSerializer();
        cookie.setCookieName("CAMPUSFIX_REDIS");
        cookie.setSameSite("Lax");
        return cookie;
    }

    @Bean
    org.springframework.data.redis.listener.RedisMessageListenerContainer noticeListeners(
            RedisConnectionFactory connection, RedisNoticeRelay relay) {
        var listeners = new org.springframework.data.redis.listener.RedisMessageListenerContainer();
        listeners.setConnectionFactory(connection);
        listeners.addMessageListener(relay, new org.springframework.data.redis.listener.ChannelTopic(RedisNoticeRelay.CHANNEL));
        return listeners;
    }

    @Bean
    RedisCacheManager cacheManager(RedisConnectionFactory connection) {
        var defaults = RedisCacheConfiguration.defaultCacheConfig()
                .prefixCacheNameWith("campusfix:").entryTtl(Duration.ofMinutes(5));
        return RedisCacheManager.builder(connection).cacheDefaults(defaults).transactionAware().build();
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest req,HttpServletResponse res,Object handler) {
                if (!"POST".equals(req.getMethod()) || req.getDispatcherType()!=jakarta.servlet.DispatcherType.REQUEST)
                    return true;
                Long count = redis.execute(LIMIT,List.of("campusfix:ai-limit:" + req.getUserPrincipal().getName()));
                if (count!=null && count>30) {
                    res.setHeader("Retry-After","60");
                    throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,"操作频繁，请一分钟后重试");
                }
                return true;
            }
        }).addPathPatterns("/api/ai/**").excludePathPatterns("/api/ai/admin/confirm");
    }
}
