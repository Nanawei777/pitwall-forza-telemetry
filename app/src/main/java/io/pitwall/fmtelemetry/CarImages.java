package io.pitwall.fmtelemetry;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

final class CarImages {
    static final int DEFAULT = -1;
    enum Source {
        CUSTOM("自定义图"), MODEL("车型图"), FALLBACK("默认图");
        final String label;
        Source(String label) { this.label = label; }
    }

    static final class Photo {
        final Bitmap image;
        final Source source;
        Photo(Bitmap image, Source source) { this.image = image; this.source = source; }
    }

    static Photo load(Context context, int car) {
        if (car != DEFAULT) {
            Bitmap custom = read(context, car);
            if (custom != null) return new Photo(custom, Source.CUSTOM);
            try (InputStream source = context.getAssets().open("car-top/" + car + ".png")) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = 2;
                Bitmap model = BitmapFactory.decodeStream(source, null, options);
                if (model != null) return new Photo(model, Source.MODEL);
            } catch (IOException ignored) {
                // The catalog includes cars without a bundled photo.
            }
        }
        return new Photo(read(context, DEFAULT), Source.FALLBACK);
    }

    private static Bitmap read(Context context, int car) {
        try (InputStream source = storage(context, car).openRead()) {
            return BitmapFactory.decodeStream(source);
        } catch (IOException ignored) {
            return null;
        }
    }

    static boolean customized(Context context, int car) { return storage(context, car).getBaseFile().isFile(); }

    static void remove(Context context, int car) { storage(context, car).delete(); }

    static void save(Context context, int car, Uri uri) throws IOException {
        Bitmap original = TrackPhoto.readImage(context, uri);
        float factor = Math.min(1, 640f / Math.max(original.getWidth(), original.getHeight()));
        Bitmap image = Bitmap.createScaledBitmap(original, Math.max(1, Math.round(original.getWidth() * factor)),
                Math.max(1, Math.round(original.getHeight() * factor)), true);
        AtomicFile file = storage(context, car);
        FileOutputStream stream = file.startWrite();
        try {
            if (!image.compress(Bitmap.CompressFormat.PNG, 100, stream)) throw new IOException("Could not save car image");
            file.finishWrite(stream);
        } catch (IOException | RuntimeException error) {
            file.failWrite(stream);
            throw error;
        }
    }

    private static AtomicFile storage(Context context, int car) {
        return new AtomicFile(new File(context.getFilesDir(), "car-top-" + car + ".png"));
    }
}
