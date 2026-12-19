package campus.service;

import campus.repository.NoticeRepository;
import campus.repository.UserRepository;
import java.util.List;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NoticeService {
    private final NoticeRepository notices;
    private final UserRepository users;
    private final ApplicationEventPublisher events;

    public NoticeService(NoticeRepository notices, UserRepository users, ApplicationEventPublisher events) {
        this.notices = notices;
        this.users = users;
        this.events = events;
    }

    public record Change(long orderId, long reporter, Long actor, String kind) {}

    public List<Map<String, Object>> recent(String name) {
        return notices.recent(users.actor(name));
    }

    public record Read(long userId,long through) {}

    @Transactional
    public long markRead(String name,long through) {
        var actor = users.actor(name);
        long saved = notices.markRead(actor,through);
        events.publishEvent(new Read(actor.id(),saved));
        return saved;
    }

    // The caller's transaction also commits the order, images and timeline.
    public void record(long id, Long actor, String kind) {
        if (notices.insert(id, actor, kind)) {
            events.publishEvent(new Change(id, actor == null ? 0 : notices.reporter(id), actor, kind));
        }
    }

    @Scheduled(fixedDelay = 60000)
    @Transactional
    public void remind() {
        for (var alert : notices.due()) record(alert.id(), null, alert.kind());
    }
}
