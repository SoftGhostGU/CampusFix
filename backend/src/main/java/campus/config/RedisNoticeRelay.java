package campus.config;

import campus.controller.NoticeController;
import campus.service.NoticeService.Change;
import campus.service.NoticeService.Read;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@ConditionalOnProperty(name="campus.redis",havingValue="true")
public class RedisNoticeRelay implements MessageListener {
    static final String CHANNEL = "campusfix:notice:v1";
    private final String origin = UUID.randomUUID().toString();
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final NoticeController clients;
    private final MeterRegistry meters;
    private record Signal(String origin, Change change, Read read) {}

    public RedisNoticeRelay(StringRedisTemplate redis, ObjectMapper json, NoticeController clients,
                            MeterRegistry meters) {
        this.redis = redis;
        this.json = json;
        this.clients = clients;
        this.meters = meters;
    }

    @TransactionalEventListener
    public void publish(Change change) { send(new Signal(origin,change,null)); }

    @TransactionalEventListener
    public void publishRead(Read read) { send(new Signal(origin,null,read)); }

    private void send(Signal signal) {
        try {
            redis.convertAndSend(CHANNEL,json.writeValueAsString(signal));
            meters.counter("campus.notice.relay","result","sent").increment();
        } catch (IOException | RuntimeException ex) {
            // MySQL has committed. Never report a rolled-back order on a delivery failure.
            failure("send",ex);
        }
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            var signal = json.readValue(message.getBody(),Signal.class);
            // Local sockets already receive the transaction event. Never re-publish incoming messages.
            if (origin.equals(signal.origin())) return;
            if (signal.change()!=null) clients.changed(signal.change());
            if (signal.read()!=null) clients.readChanged(signal.read());
            meters.counter("campus.notice.relay","result","received").increment();
        } catch (IOException | RuntimeException ex) {
            failure("receive",ex);
        }
    }

    private void failure(String stage,Exception ex) {
        meters.counter("campus.notice.relay","result",stage+"_error").increment();
        LoggerFactory.getLogger(getClass()).warn("Notice relay {} failed ({})",stage,ex.getClass().getSimpleName());
    }
}
