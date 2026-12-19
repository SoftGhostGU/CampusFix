package campus.service;

import campus.domain.OrderImage;
import campus.exception.ApiException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Locale;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import static campus.exception.ApiException.require;
import static org.springframework.http.HttpStatus.*;

@Service
public class ImageService {
    private static final String INVALID = "请选择有效的 JPG 或 PNG 图片";

    public List<OrderImage> decodeAll(List<MultipartFile> files) {
        require(files != null && !files.isEmpty() && files.size() <= 5, BAD_REQUEST, "每次请上传 1–5 张照片");
        return files.stream().map(this::decode).toList();
    }

    public OrderImage decode(MultipartFile file) {
        require(!file.isEmpty(), BAD_REQUEST, "请上传现场照片");
        require(file.getSize() <= 5 * 1024 * 1024, PAYLOAD_TOO_LARGE, "图片不能超过 5 MiB");
        try {
            byte[] bytes = file.getBytes();
            try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers = ImageIO.getImageReaders(input);
                require(readers.hasNext(), UNSUPPORTED_MEDIA_TYPE, INVALID);
                var reader = readers.next();
                try {
                    reader.setInput(input);
                    String mime = "image/" + reader.getFormatName().toLowerCase(Locale.ROOT);
                    require(Set.of("image/jpeg", "image/png").contains(mime), UNSUPPORTED_MEDIA_TYPE, INVALID);
                    require((long) reader.getWidth(0) * reader.getHeight(0) <= 25_000_000,
                            PAYLOAD_TOO_LARGE, "图片像素过高，请缩小后重试");
                    reader.read(0);
                    return new OrderImage(mime, bytes);
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException | IllegalArgumentException ex) {
            throw new ApiException(UNSUPPORTED_MEDIA_TYPE, INVALID);
        }
    }
}
