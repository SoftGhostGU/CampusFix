package campus;

import campus.config.CampusEndpoint;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class CampusEndpointTest {
    @Test
    void separatesConflictsFromServerErrorsAndExcludesTelemetryAndPush() {
        var registry = new SimpleMeterRegistry();
        try {
            var endpoint = new CampusEndpoint(registry);
            assertThat(endpoint.summary()).containsEntry("serverErrorPercent",0.0);
            for (String status : new String[]{"200","200","409","500"})
                registry.timer("http.server.requests","uri","/api/repair_orders","status",status)
                        .record(15,TimeUnit.MILLISECONDS);
            for (String path : new String[]{"/api/ops/campus","/api/docs","/api/notices/stream"})
                registry.timer("http.server.requests","uri",path,"status","200").record(7,TimeUnit.SECONDS);
            registry.counter("campus.repository.slow","operation","OrderQueryRepository.list").increment();
            assertThat(endpoint.summary()).containsEntry("requests",4L).containsEntry("clientErrors",1L)
                    .containsEntry("serverErrors",1L).containsEntry("serverErrorPercent",25.0)
                    .containsEntry("meanMs",15.0).containsEntry("slowCalls",1L);
        } finally {
            registry.close();
        }
    }
}
