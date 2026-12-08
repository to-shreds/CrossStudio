package com.jon.crosswordstudio.pdfsmoke;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.MediaStore;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;

/** Exercise the app's regular import menu and activity result with a real local Android content URI. */
public final class ImportResult extends Instrumentation {
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }

    @Override public void onStart() {
        Context context = getTargetContext();
        ContentResolver resolver = context.getContentResolver();
        Bundle result = new Bundle();
        Uri document = null;
        int outcome = Activity.RESULT_CANCELED;
        try {
            File dir = context.getFilesDir();
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, "CrossStudio-test-document.json");
            values.put(MediaStore.Downloads.MIME_TYPE, "application/json");
            document = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (document == null) throw new IllegalStateException("Could not create the synthetic document");
            try (InputStream input = Files.newInputStream(new File(dir,"qa-exchange-input").toPath());
                 OutputStream output = resolver.openOutputStream(document)) {
                if (output == null) throw new IllegalStateException("Missing output stream");
                byte[] buffer = new byte[8192];
                int count;
                while ((count=input.read(buffer)) != -1) output.write(buffer,0,count);
            }
            IntentFilter filter = new IntentFilter(Intent.ACTION_OPEN_DOCUMENT);
            filter.addCategory(Intent.CATEGORY_OPENABLE);
            filter.addDataType("*/*");
            Intent data = new Intent().setData(document).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ActivityMonitor monitor = addMonitor(filter,new ActivityResult(Activity.RESULT_OK,data),true);
            SharedPreferences prefs = context.getSharedPreferences("studio",0);
            String original = prefs.getString("current", "");
            startActivitySync(new Intent().setClassName(context.getPackageName(),"com.jon.crosswordstudio.MainActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            Files.write(new File(dir,"qa-import-ready").toPath(),new byte[]{1});
            long deadline = SystemClock.elapsedRealtime() + 60000;
            while (SystemClock.elapsedRealtime() < deadline) {
                String id = prefs.getString("current", "");
                if (monitor.getHits() > 0 && !original.equals(id) && new File(dir,"puzzles/"+id+".json").isFile()) {
                    outcome = Activity.RESULT_OK;
                    result.putString("projectId",id);
                    break;
                }
                SystemClock.sleep(150);
            }
            if (outcome != Activity.RESULT_OK) result.putString("error","No new durable project after import, menu hits " + monitor.getHits());
            removeMonitor(monitor);
        } catch (Exception error) {
            result.putString("error",error.toString());
        } finally {
            if (document != null) resolver.delete(document,null,null);
        }
        finish(outcome,result);
    }
}
