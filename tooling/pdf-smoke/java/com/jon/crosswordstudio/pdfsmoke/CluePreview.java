package com.jon.crosswordstudio.pdfsmoke;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CountDownLatch;

/** Provides synthetic historical rows to the QA app while its real Autoclue dialog runs. */
public final class CluePreview extends Instrumentation {
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }

    @Override public void onStart() {
        Context context=getTargetContext();
        ClassLoader loader=context.getClassLoader();
        File dir=context.getFilesDir();
        Bundle result=new Bundle();
        int outcome=Activity.RESULT_CANCELED;
        Set<String> answers=new HashSet<>();
        CountDownLatch delivered=new CountDownLatch(1);
        long[] last={-1}, minimum={Long.MAX_VALUE};
        try {
            String base="com.jon.crosswordstudio.";
            Class<?> lookup=loader.loadClass(base+"ReferenceLookup");
            Class<?> clock=loader.loadClass(lookup.getName()+"$Clock");
            Class<?> gate=loader.loadClass(lookup.getName()+"$Gate");
            Class<?> transport=loader.loadClass(lookup.getName()+"$Transport");
            Method rows=loader.loadClass(lookup.getName()+"$Receiver").getMethod("rows",java.util.List.class);
            Constructor<?> clue=loader.loadClass(base+"ReferenceTools$ClueRow").getConstructor(String.class,boolean.class,int.class,int.class,double.class);
            Object source=Proxy.newProxyInstance(loader,new Class<?>[]{transport},(proxy,method,values)->{
                String url=(String)values[0];
                String prefix="https://crosshare.org/api/clues/";
                if(!url.startsWith(prefix)) throw new AssertionError("Unexpected clue endpoint");
                String answer=url.substring(prefix.length());
                if(!answer.matches("[A-Z]{2,100}") || !answers.add(answer)) throw new AssertionError("Unexpected or repeated answer");
                long now=SystemClock.elapsedRealtime();
                if(last[0]>=0) minimum[0]=Math.min(minimum[0],now-last[0]);
                last[0]=now;
                int request=answers.size();
                Object row=clue.newInstance("Controlled online wording "+request,true,2020,3,request%2==0?12.0:9.0);
                if (request==1) {
                    // Wait for the outside driver to observe the actual progress view before responding.
                    File observed=new File(dir,"qa-online-continue");
                    Handler main=new Handler(Looper.getMainLooper());
                    main.post(new Runnable() {
                        public void run() {
                            if (!observed.isFile()) { main.postDelayed(this,150); return; }
                            try { rows.invoke(values[1],Collections.singletonList(row)); }
                            catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
                        }
                    });
                } else rows.invoke(values[1],Collections.singletonList(row));
                if(request==70) delivered.countDown();
                return null;
            });
            Object queue=lookup.getConstructor(clock,transport,gate).newInstance(
                Proxy.newProxyInstance(loader,new Class<?>[]{clock},(p,m,v)->SystemClock.elapsedRealtime()),
                source,Proxy.newProxyInstance(loader,new Class<?>[]{gate},(p,m,v)->false));
            Field shared=loader.loadClass(base+"ReferenceTools").getDeclaredField("shared");
            shared.setAccessible(true);shared.set(null,queue);
            startActivitySync(new Intent().setClassName(context.getPackageName(),base+"MainActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            Files.write(new File(dir,"qa-online-ready").toPath(),new byte[]{1});
            File done=new File(dir,"qa-online-done");
            long deadline=SystemClock.elapsedRealtime()+360000;
            while(!done.isFile() && delivered.getCount()!=0 && SystemClock.elapsedRealtime()<deadline) SystemClock.sleep(160);
            boolean deliveredInTime=delivered.getCount()==0;
            // Finishing instrumentation stops the app. Keep its Undo stack alive while the driver
            // exports the applied, undone and redone projects through the system file picker.
            if(deliveredInTime) {
                long exportDeadline=SystemClock.elapsedRealtime()+360000;
                while(!done.isFile() && SystemClock.elapsedRealtime()<exportDeadline) SystemClock.sleep(160);
            }
            int[] count={0};long[] spacing={0};
            runOnMainSync(()->{count[0]=answers.size();spacing[0]=minimum[0];});
            result.putInt("requests",count[0]);result.putLong("minimumSpacingMs",spacing[0]);
            if(!deliveredInTime || count[0]!=70 || spacing[0]<2200) throw new IllegalStateException("Controlled retrieval failed its time, count or spacing check");
            if(!done.isFile()) throw new IllegalStateException("The driver did not finish checking its exports");
            outcome=Activity.RESULT_OK;
        } catch(Exception error) { result.putString("error",error.toString()); }
        finish(outcome,result);
    }
}
