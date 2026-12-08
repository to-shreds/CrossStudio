package com.jon.crosswordstudio.pdfsmoke;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.os.Bundle;
import android.os.SystemClock;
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
            long deadline = SystemClock.elapsedRealtime() + 12000;
            while (SystemClock.elapsedRealtime() < deadline) {
                AccessibilityNodeInfo root = automation.getRootInActiveWindow();
                if (root != null && String.valueOf(root.getPackageName()).endsWith("documentsui")) {
                    AccessibilityNodeInfo document = row(root);
                    if (document != null && (document.isFocused() || document.performAction(AccessibilityNodeInfo.ACTION_FOCUS))) {
                        result.putString("focused", filename);
                        finish(Activity.RESULT_OK, result);
                        return;
                    }
                }
                SystemClock.sleep(250);
            }
            result.putString("error", "The system picker did not expose a focusable row for " + filename);
        } catch (Exception error) {
            result.putString("error", error.toString());
        }
        finish(Activity.RESULT_CANCELED, result);
    }
}
