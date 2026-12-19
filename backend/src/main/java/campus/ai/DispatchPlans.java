package campus.ai;

import campus.ai.DispatchService.Plan;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

public interface DispatchPlans {
    void save(Plan plan);
    Plan get(String token);
    boolean consume(Plan plan);

    @Component
    @ConditionalOnProperty(name="campus.redis",havingValue="false",matchIfMissing=true)
    class Local implements DispatchPlans {
        private final ConcurrentHashMap<String, Plan> plans = new ConcurrentHashMap<>();
        public void save(Plan plan) { plans.put(plan.token(),plan); }
        public Plan get(String token) { return plans.get(token); }
        public boolean consume(Plan plan) { return plans.remove(plan.token(),plan); }

        @Scheduled(fixedDelay=60000)
        public void purge() { plans.values().removeIf(p -> !p.expiry().isAfter(Instant.now())); }
    }

    @Component
    @ConditionalOnProperty(name="campus.redis",havingValue="true")
    class Redis implements DispatchPlans {
        private static final String PREFIX = "campusfix:plan:";
        private final StringRedisTemplate redis;
        private final ObjectMapper json;

        public Redis(StringRedisTemplate redis,ObjectMapper json) {
            this.redis = redis;
            this.json = json;
        }
        public void save(Plan plan) {
            try {
                redis.opsForValue().set(PREFIX + plan.token(),json.writeValueAsString(plan),Duration.ofMinutes(5));
            } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
        }
        public Plan get(String token) {
            String value = redis.opsForValue().get(PREFIX + token);
            try {
                return value == null ? null : json.readValue(value,Plan.class);
            } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
        }
        // A plan has an immutable, server-generated UUID. Only one confirmation can claim it.
        public boolean consume(Plan plan) {
            return redis.opsForValue().getAndDelete(PREFIX + plan.token()) != null;
        }
    }
}
