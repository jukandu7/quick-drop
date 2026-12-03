package com.example.quickdrop.thumbnails;

import com.example.quickdrop.share.ShareLinkService;
import com.example.quickdrop.share.ShareLinkService.FileReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ThumbnailServiceTests {
    @TempDir Path folder;
    private final ShareLinkService storage = mock(ShareLinkService.class);
    private final ThumbnailService thumbnails = new ThumbnailService(storage);

    private void stored(String token, String filename, Path path) {
        when(storage.findFile(token)).thenReturn(Optional.of(new FileReference(filename, path)));
    }

    @Test
    void largePhotosBecomeSmallJpegPreviews() throws Exception {
        BufferedImage photo = new BufferedImage(4000, 3000, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = photo.createGraphics();
        graphics.setColor(Color.ORANGE);
        graphics.fillRect(0, 0, 4000, 3000);
        graphics.dispose();
        Path path = folder.resolve("photo.jpg");
        ImageIO.write(photo, "jpg", path.toFile());
        stored("photo", "photo.jpg", path);

        byte[] preview = thumbnails.thumbnail("photo").orElseThrow();
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(preview));
        assertThat(image.getWidth()).isEqualTo(ThumbnailService.SIZE);
        assertThat(image.getHeight()).isEqualTo(120);
        assertThat(thumbnails.thumbnail("photo").orElseThrow()).isSameAs(preview);
    }

    @Test
    void nonImagesAndDamagedImagesHaveNoPreview() throws Exception {
        Path fake = folder.resolve("fake.jpg");
        Files.writeString(fake, "not really an image");
        stored("fake", "fake.jpg", fake);
        Path text = folder.resolve("notes.txt");
        Files.writeString(text, "hello");
        stored("text", "notes.txt", text);
        stored("gone", "gone.png", folder.resolve("missing.png"));
        when(storage.findFile("unknown")).thenReturn(Optional.empty());

        assertThat(thumbnails.thumbnail("fake")).isEmpty();
        assertThat(thumbnails.thumbnail("text")).isEmpty();
        assertThat(thumbnails.thumbnail("gone")).isEmpty();
        assertThat(thumbnails.thumbnail("unknown")).isEmpty();
    }

    @Test
    void aDeletedImageStopsServingItsCachedPreview() throws Exception {
        BufferedImage photo = new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB);
        Path path = folder.resolve("gone.png");
        ImageIO.write(photo, "png", path.toFile());
        stored("gone", "gone.png", path);
        assertThat(thumbnails.thumbnail("gone")).isPresent();

        when(storage.findFile("gone")).thenReturn(Optional.empty());

        assertThat(thumbnails.thumbnail("gone")).isEmpty();
    }

    @Test
    void typeLabelsAreShortExtensions() {
        assertThat(ThumbnailService.typeLabel("Trip.MP4")).isEqualTo("MP4");
        assertThat(ThumbnailService.typeLabel("README")).isEqualTo("FILE");
        assertThat(ThumbnailService.typeLabel("notes.markdown")).isEqualTo("FILE");
        assertThat(ThumbnailService.supports("photo.JPEG")).isTrue();
        assertThat(ThumbnailService.supports("clip.mp4")).isFalse();
    }
}
