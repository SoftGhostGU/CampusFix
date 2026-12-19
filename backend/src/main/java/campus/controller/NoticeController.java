package campus.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import campus.domain.Actor;
import campus.repository.UserRepository;
import campus.service.NoticeService;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Tag(name="工单通知")
@RestController
@RequestMapping("/api/notices")
public class NoticeController {
    private final NoticeService notices;
    private final UserRepository users;
    private final Map<SseEmitter, Client> clients = new ConcurrentHashMap<>();
    private record Client(Actor actor, HttpSession session) {}

    public NoticeController(NoticeService notices, UserRepository users) {
        this.notices = notices;
        this.users = users;
    }

    @Operation(summary="最近 30 条可见通知及已读位置")
    @GetMapping
    public List<Map<String, Object>> recent(Principal user) {
        return notices.recent(user.getName());
    }

    @Operation(summary="将当前账号的可见通知标为已读，进度只增不减")
    @PutMapping("/read")
    public Map<String,Long> read(Principal user,@RequestParam long through) {
        return Map.of("readThrough", notices.markRead(user.getName(),through));
    }

    @Operation(summary="订阅工单和已读变更（SSE）")
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter subscribe(Principal user, HttpSession session) {
        var emitter = new SseEmitter(600_000L);
        var client = new Client(users.actor(user.getName()), session);
        emitter.onCompletion(() -> clients.remove(emitter));
        emitter.onError(error -> clients.remove(emitter));
        emitter.onTimeout(emitter::complete);
        clients.put(emitter, client);
        send(emitter, client, SseEmitter.event().name("ready").data(client.actor().id()));
        return emitter;
    }

    @TransactionalEventListener
    public void changed(NoticeService.Change event) {
        clients.forEach((emitter, client) -> {
            var actor = client.actor();
            if (actor.admin() || actor.id() == event.reporter()) {
                send(emitter, client, SseEmitter.event().name("order").data(Map.of(
                        "id", event.orderId(), "kind", event.kind(), "own", Long.valueOf(actor.id()).equals(event.actor()))));
            }
        });
    }

    @TransactionalEventListener
    public void readChanged(NoticeService.Read event) {
        clients.forEach((emitter,client) -> {
            if (client.actor().id() == event.userId())
                send(emitter,client,SseEmitter.event().name("read").data(event.through()));
        });
    }

    @Scheduled(fixedDelay = 20000)
    public void heartbeat() {
        clients.forEach((emitter, client) -> send(emitter, client, SseEmitter.event().comment("ping")));
    }

    private void send(SseEmitter emitter, Client client, SseEmitter.SseEventBuilder event) {
        try {
            client.session().getCreationTime(); // Reject invalidated sessions before sending updates.
        } catch (IllegalStateException expired) {
            clients.remove(emitter);
            try {
                emitter.complete();
            } catch (IllegalStateException disconnected) {
                // The browser closed while the session was being invalidated.
            }
            return;
        }
        try {
            emitter.send(event);
        } catch (IllegalStateException | IOException ex) {
            // Tomcat owns completion after an I/O failure. A second dispatch can abort the broadcast.
            clients.remove(emitter);
        }
    }
}
