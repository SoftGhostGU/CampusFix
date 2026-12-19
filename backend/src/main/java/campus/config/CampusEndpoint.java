package campus.config;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.stereotype.Component;

@Component
@Endpoint(id="campus")
public class CampusEndpoint {
    private final MeterRegistry registry;

    public CampusEndpoint(MeterRegistry registry) { this.registry = registry; }

    public record Latency(String operation,long calls,double meanMs,double maxMs) {}

    @ReadOperation
    public Map<String,Object> summary() {
        long requests=0, clientErrors=0, serverErrors=0;
        double elapsed=0;
        for (Timer timer : registry.find("http.server.requests").timers()) {
            String uri = timer.getId().getTag("uri");
            if (uri==null || !uri.startsWith("/api/") || uri.startsWith("/api/ops")
                    || uri.startsWith("/api/docs") || uri.startsWith("/api/swagger")
                    || "/api/notices/stream".equals(uri)) continue;
            long count = timer.count();
            requests += count;
            elapsed += timer.totalTime(TimeUnit.MILLISECONDS);
            String status = timer.getId().getTag("status");
            if (status!=null && status.startsWith("4")) clientErrors += count;
            if (status!=null && status.startsWith("5")) serverErrors += count;
        }
        var slowest = registry.find("campus.repository.duration").timers().stream()
                .map(t -> new Latency(t.getId().getTag("operation"),t.count(),
                        t.mean(TimeUnit.MILLISECONDS),t.max(TimeUnit.MILLISECONDS)))
                .sorted(Comparator.comparingDouble(Latency::meanMs).reversed()).limit(10).toList();
        long slow = registry.find("campus.repository.slow").counters().stream()
                .mapToLong(c -> (long)c.count()).sum();
        return Map.of("requests",requests,"clientErrors",clientErrors,"serverErrors",serverErrors,
                "serverErrorPercent",requests==0 ? 0 : 100.0*serverErrors/requests,
                "meanMs",requests==0 ? 0 : elapsed/requests,"slowCalls",slow,"slowest",slowest);
    }
}
