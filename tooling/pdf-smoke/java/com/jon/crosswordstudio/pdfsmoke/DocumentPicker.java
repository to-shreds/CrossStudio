package com.jon.crosswordstudio.pdfsmoke;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/** Select a named synthetic document in the real Android system picker, in a separate QA process. */
public final class DocumentPicker extends Instrumentation {
    private String filename;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        filename = args.getString("filename", "");
        start();
    }

    private AccessibilityNodeInfo row(AccessibilityNodeInfo root) {
        for (AccessibilityNodeInfo title : root.findAccessibilityNodeInfosByText(filename)) {
            if (!filename.contentEquals(title.getText() == null ? "" : title.getText())) continue;
            for (AccessibilityNodeInfo node = title; node != null; node = node.getParent()) {
                String id = node.getViewIdResourceName();
                if (id != null && id.endsWith(":id/item_root")) return node;
            }
        }
        return null;
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            UiAutomation automation = getUiAutomation();
            AccessibilityServiceInfo info = automation.getServiceInfo();
            info.flags |= AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
            automation.setServiceInfo(info);
            boolean activated = false;
            long deadline = SystemClock.elapsedRealtime() + 16000;
            while (SystemClock.elapsedRealtime() < deadline) {
                AccessibilityNodeInfo root = automation.getRootInActiveWindow();
                String activePackage = root == null ? "" : String.valueOf(root.getPackageName());
                if (activated && activePackage.equals("com.jon.crosswordstudio.qa")) {
                    result.putString("selection", filename);
                    finish(Activity.RESULT_OK, result);
                    return;
                }
                if (root != null && activePackage.endsWith("documentsui")) {
                    AccessibilityNodeInfo document = row(root);
                    if (document != null) {
                        boolean clicked = !activated && document.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                        if (clicked) activated = true;
                        else if (document.performAction(AccessibilityNodeInfo.ACTION_FOCUS)) {
                            KeyEvent down = new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER);
                            KeyEvent up = KeyEvent.changeAction(down, KeyEvent.ACTION_UP);
                            activated = automation.injectInputEvent(down,true) && automation.injectInputEvent(up,true);
                        }
                    }
                }
                SystemClock.sleep(400);
            }
            result.putString("error", "Picker did not return to the test app. Row activated: " + activated);
        } catch (Exception error) {
            result.putString("error", error.toString());
        }
        finish(Activity.RESULT_CANCELED, result);
    }
}
