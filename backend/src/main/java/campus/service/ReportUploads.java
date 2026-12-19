package campus.service;

import campus.domain.OrderImage;
import campus.exception.ApiException;
import campus.repository.UserRepository;
import java.util.HexFormat;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import static campus.exception.ApiException.require;
import static org.springframework.http.HttpStatus.*;

@Service
public class ReportUploads {
    private final JdbcTemplate db;
    private final UserRepository users;
    private final ImageService images;

    public ReportUploads(JdbcTemplate db, UserRepository users, ImageService images) {
        this.db = db;
        this.users = users;
        this.images = images;
    }

    @Transactional
    public String stage(String username, MultipartFile file) {
        var actor = users.actor(username);
        require(!actor.admin(), FORBIDDEN, "仅普通用户可以上传报修照片");
        var photo = images.decode(file);
        String token = digest(photo);
        // Bound storage per reporter, even with multiple tabs or backend instances.
        db.queryForObject("select id from users where id=? for update",Long.class,actor.id());
        db.update("""
                insert into report_uploads(owner_id,token,mime,content,expires_at)
                values(?,?,?,?,now(6)+interval 30 minute)
                on duplicate key update expires_at=now(6)+interval 30 minute
                """, actor.id(),token,photo.mime(),photo.content());
        int count = db.queryForObject("select count(*) from report_uploads where owner_id=?",Integer.class,actor.id());
        if (count > 15) db.update("delete from report_uploads where owner_id=? order by expires_at limit ?",actor.id(),count-15);
        return token;
    }

    static String digest(OrderImage photo) {
        try {
            return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(photo.content()));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    // Called inside the order transaction. Rollback also restores consumed files.
    public List<OrderImage> consume(long owner, List<String> tokens) {
        var photos = tokens.stream().map(token -> db.query("""
                select mime,content from report_uploads
                where owner_id=? and token=? and expires_at>now(6) for update
                """, (rs,n) -> new OrderImage(rs.getString(1),rs.getBytes(2)),owner,token)
                .stream().findFirst().orElseThrow(() -> new ApiException(GONE,"照片暂存已过期，请重试上传"))).toList();
        for (String token : tokens)
            db.update("delete from report_uploads where owner_id=? and token=?",owner,token);
        return photos;
    }

    @Scheduled(fixedDelay = 300000)
    public void purge() {
        db.update("delete from report_uploads where expires_at <= now(6)");
    }
}
