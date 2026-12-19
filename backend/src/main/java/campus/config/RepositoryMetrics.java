package campus.config;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.TimeUnit;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Aspect
@Component
public class RepositoryMetrics {
    private final MeterRegistry registry;
    private final long threshold;

    public RepositoryMetrics(MeterRegistry registry, @Value("${campus.slow-query-ms:300}") long millis) {
        this.registry = registry;
        this.threshold = TimeUnit.MILLISECONDS.toNanos(Math.max(1,millis));
    }

    // One operation can execute several statements. No SQL parameters or user data in labels/logs.
    @Around("execution(public * campus.repository.*.*(..))")
    public Object measure(ProceedingJoinPoint call) throws Throwable {
        var method = call.getSignature();
        String operation = method.getDeclaringType().getSimpleName() + "." + method.getName();
        long start = System.nanoTime();
        try {
            return call.proceed();
        } finally {
            long nanos = System.nanoTime()-start;
            registry.timer("campus.repository.duration","operation",operation).record(nanos,TimeUnit.NANOSECONDS);
            if (nanos >= threshold) {
                registry.counter("campus.repository.slow","operation",operation).increment();
                LoggerFactory.getLogger(getClass()).warn("Slow repository call {} took {} ms",
                        operation,TimeUnit.NANOSECONDS.toMillis(nanos));
            }
        }
    }
}
