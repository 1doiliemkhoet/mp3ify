package io.mp3ify.android.music.data.artwork;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import io.mp3ify.android.music.model.Track;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Locale;

/** Embedded artwork cache. Audio content is read only and is never copied. */
public class ArtworkCache {
    private final Context context;
    private final File directory;

    public ArtworkCache(Context context) {
        this.context = context.getApplicationContext();
        this.directory = new File(this.context.getCacheDir(), "music-artwork");
    }

    /** Call off the main thread. Returns null when the audio item has no embedded artwork. */
    public File getCachedArtwork(Track track) throws IOException {
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("Cannot create artwork cache");
        }

        // .img is deliberately format-neutral: embedded pictures may be JPEG, PNG, WebP, etc.
        File target = new File(directory, key(track.id + ":" + track.dateModified) + ".img");
        if (target.isFile() && target.length() > 0) return target;

        // A unique temp file prevents simultaneous requests for the same track from clobbering
        // one another while extracting/writing the embedded picture.
        File temp = File.createTempFile(target.getName() + ".", ".tmp", directory);
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(context, Uri.parse(track.contentUri));
            byte[] picture = retriever.getEmbeddedPicture();
            if (picture == null || picture.length == 0) return null;

            try (FileOutputStream out = new FileOutputStream(temp)) {
                out.write(picture);
                out.getFD().sync();
            }

            // Another caller may have published the same cache entry while we extracted.
            if (target.isFile() && target.length() > 0) return target;
            try {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.FileAlreadyExistsException race) {
                if (!target.isFile() || target.length() == 0) throw race;
            } catch (IOException atomicMoveUnavailable) {
                if (target.isFile() && target.length() > 0) return target;
                try {
                    Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException publishFailure) {
                    if (!target.isFile() || target.length() == 0) throw publishFailure;
                }
            }
            return target;
        } catch (RuntimeException e) {
            throw new IOException("Unable to extract embedded artwork", e);
        } finally {
            try {
                retriever.release();
            } catch (RuntimeException ignored) {
            }
            if (temp.exists()) temp.delete();
        }
    }

    public void clear() {
        File[] files = directory.listFiles();
        if (files != null) {
            for (File file : files) if (file.isFile()) file.delete();
        }
    }

    private static String key(String value) throws IOException {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes("UTF-8"));
            StringBuilder out = new StringBuilder();
            for (byte b : bytes) out.append(String.format(Locale.ROOT, "%02x", b));
            return out.toString();
        } catch (Exception e) {
            throw new IOException(e);
        }
    }
}