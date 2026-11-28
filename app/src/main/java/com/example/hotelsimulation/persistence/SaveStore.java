package com.example.hotelsimulation.persistence;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Reads and writes the single save slot: one JSON text file in the app's
 * private storage. Knows nothing about what the JSON means.
 */
public final class SaveStore {

    private static final String FILE_NAME = "savegame.json";

    private SaveStore() {}

    public static boolean exists(Context context) {
        return file(context).isFile();
    }

    /**
     * Write the save. Goes to a temp file first and is then renamed over the
     * old save, so a crash mid-write can't leave a half-written file behind.
     * Returns false if the save could not be written.
     */
    public static boolean save(Context context, String json) {
        File target = file(context);
        File temp = new File(target.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        } catch (IOException e) {
            temp.delete();
            return false;
        }
        if (!temp.renameTo(target)) {
            temp.delete();
            return false;
        }
        return true;
    }

    /** The saved JSON text, or null if there is no (readable) save. */
    public static String load(Context context) {
        File source = file(context);
        if (!source.isFile()) return null;
        try (FileInputStream in = new FileInputStream(source)) {
            byte[] bytes = new byte[(int) source.length()];
            int read = 0;
            while (read < bytes.length) {
                int n = in.read(bytes, read, bytes.length - read);
                if (n < 0) break;
                read += n;
            }
            return new String(bytes, 0, read, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    public static void delete(Context context) {
        file(context).delete();
    }

    private static File file(Context context) {
        return new File(context.getFilesDir(), FILE_NAME);
    }
}
