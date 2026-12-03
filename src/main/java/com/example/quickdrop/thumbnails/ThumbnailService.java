package com.example.quickdrop.thumbnails;

import com.example.quickdrop.share.ShareLinkService;
import org.springframework.stereotype.Service;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Small previews for image files, made with Java's built-in image support.
 * Video previews would need ffmpeg, so other files show a type label instead.
 */
@Service
public class ThumbnailService {
    static final int SIZE = 160;
    static final long MAX_SOURCE_BYTES = 50L * 1024 * 1024;
    static final long MAX_PIXELS = 80_000_000L;
    private static final Set<String> IMAGE_TYPES = Set.of("jpg", "jpeg", "png", "gif", "bmp");
    private static final int CACHE_ENTRIES = 300;

    private final ShareLinkService storage;
    // Decoding is CPU- and memory-heavy; never let a page full of photos do it all at once.
    private final Semaphore decoding = new Semaphore(2);
    private final Map<String, byte[]> cache = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, byte[]> eldest) {
            return size() > CACHE_ENTRIES;
        }
    };

    public ThumbnailService(ShareLinkService storage) {
        this.storage = storage;
    }

    public static boolean supports(String filename) {
        return IMAGE_TYPES.contains(extension(filename));
    }

    /** Short type label for the file tile, such as "PDF" or "MP4". */
    public static String typeLabel(String filename) {
        String extension = extension(filename).toUpperCase(Locale.ROOT);
        return extension.isEmpty() || extension.length() > 4 ? "FILE" : extension;
    }

    /** A JPEG preview, or empty when the file is not a readable image of a reasonable size. */
    public Optional<byte[]> thumbnail(String token) throws InterruptedException {
        // Look the file up first: a deleted file must not keep serving its preview from the cache.
        var file = storage.findFile(token).filter(reference -> supports(reference.filename()));
        if (file.isEmpty()) {
            synchronized (cache) { cache.remove(token); }
            return Optional.empty();
        }
        synchronized (cache) {
            byte[] cached = cache.get(token);
            if (cached != null) return Optional.of(cached);
        }
        if (!decoding.tryAcquire(10, TimeUnit.SECONDS)) return Optional.empty();
        try {
            Optional<byte[]> preview = render(file.get().path());
            preview.ifPresent(bytes -> {
                synchronized (cache) { cache.put(token, bytes); }
            });
            return preview;
        } finally {
            decoding.release();
        }
    }

    static Optional<byte[]> render(Path path) {
        try {
            if (!Files.isRegularFile(path) || Files.size(path) > MAX_SOURCE_BYTES) return Optional.empty();
            BufferedImage source;
            try (ImageInputStream input = ImageIO.createImageInputStream(path.toFile())) {
                if (input == null) return Optional.empty();
                Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) return Optional.empty();
                ImageReader reader = readers.next();
                try {
                    reader.setInput(input, true, true);
                    int width = reader.getWidth(0);
                    int height = reader.getHeight(0);
                    if (width <= 0 || height <= 0 || (long) width * height > MAX_PIXELS) return Optional.empty();
                    // Read only every Nth pixel so a large photo never fully loads into memory.
                    ImageReadParam param = reader.getDefaultReadParam();
                    int step = Math.max(1, Math.min(width, height) / (SIZE * 2));
                    param.setSourceSubsampling(step, step, 0, 0);
                    source = reader.read(0, param);
                } finally {
                    reader.dispose();
                }
            }
            return Optional.of(jpeg(scale(source)));
        } catch (IOException | RuntimeException unreadable) {
            return Optional.empty();
        }
    }

    private static BufferedImage scale(BufferedImage source) {
        double ratio = Math.min(1.0, Math.min((double) SIZE / source.getWidth(), (double) SIZE / source.getHeight()));
        int width = Math.max(1, (int) Math.round(source.getWidth() * ratio));
        int height = Math.max(1, (int) Math.round(source.getHeight() * ratio));
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            // Transparent areas match the file list background instead of turning black.
            graphics.setColor(new Color(0x12, 0x1a, 0x25));
            graphics.fillRect(0, 0, width, height);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static byte[] jpeg(BufferedImage image) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(output);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(0.82f);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    private static String extension(String filename) {
        if (filename == null) return "";
        int dot = filename.lastIndexOf('.');
        return dot < 0 || dot == filename.length() - 1 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
