package com.neet.planner;

import android.content.*;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

final class Backup {
    private static final int KEEP = 7; // one file per day

    static synchronized void run(Context c, String json) {
        SharedPreferences p = c.getSharedPreferences("backup", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        if (json.isEmpty()) return;
        String name = "neet-planner-auto-" + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(now)) + ".json";
        List<String> files = new ArrayList<>();
        for (String f : p.getString("files", "").split("\n")) if (!f.isEmpty()) files.add(f);
        try {
            if (name.equals(p.getString("day", "")) && !files.isEmpty()) { // update today's file
                String last = files.get(files.size() - 1);
                try (OutputStream out = last.startsWith("content:")
                        ? c.getContentResolver().openOutputStream(Uri.parse(last), "wt")
                        : new FileOutputStream(last)) {
                    out.write(json.getBytes("UTF-8"));
                    return;
                } catch (Exception e) {
                    files.remove(last); // deleted by the user: make a new one
                }
            }
            String saved;
            if (Build.VERSION.SDK_INT >= 29) { // Downloads/NEETPlanner, stays after uninstall
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/NEETPlanner");
                Uri uri = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                try (OutputStream out = c.getContentResolver().openOutputStream(uri)) {
                    out.write(json.getBytes("UTF-8"));
                }
                saved = uri.toString();
            } else {
                File file = new File(c.getExternalFilesDir(null), name);
                try (OutputStream out = new FileOutputStream(file)) {
                    out.write(json.getBytes("UTF-8"));
                }
                saved = file.getPath();
            }
            files.add(saved);
            while (files.size() > KEEP) delete(c, files.remove(0));
            p.edit().putString("day", name).putString("files", String.join("\n", files)).apply();
        } catch (Exception e) {
            // try again at the next save
        }
    }

    private static void delete(Context c, String f) {
        try {
            if (f.startsWith("content:")) c.getContentResolver().delete(Uri.parse(f), null, null);
            else new File(f).delete();
        } catch (Exception e) {
            // the user may have removed it already
        }
    }
}
