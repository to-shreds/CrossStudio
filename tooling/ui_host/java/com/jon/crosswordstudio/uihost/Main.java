package com.jon.crosswordstudio.uihost;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Map;
import org.junit.runner.JUnitCore;
import org.junit.runner.Result;
import org.junit.runner.notification.Failure;

/**
 * Entry point used by tooling/ui_host/run.py (started by tooling/ui_shots.sh). "--list" prints the scenarios; otherwise it runs the
 * scenarios named in the uihost.scenarios system property and exits non-zero if any failed.
 */
public final class Main {
    private Main() { }

    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("--list")) {
            for (Map.Entry<String, String> entry : Scenarios.list().entrySet())
                System.out.println(String.format("%-16s %s%s", entry.getKey(), entry.getValue(), entry.getKey().startsWith(Scenarios.SELFTEST) ? " (runs only when named)" : ""));
            return;
        }
        String wanted = System.getProperty("uihost.scenarios", "");
        int count = 0;
        try { for (String spec : wanted.split(",")) if (!spec.trim().isEmpty()) { Scenarios.parse(spec.trim()); count++; } }
        catch (IllegalArgumentException error) { System.out.println("FAILED: " + error.getMessage()); System.exit(2); }
        if (count == 0) { System.out.println("FAILED: no scenario was requested."); System.exit(2); }
        Result result = new JUnitCore().run(UiShots.class);
        for (Failure failure : result.getFailures()) {
            // A scenario has already printed its own FAILED line for a control or a state it did not
            // find (UiHost.Failure, loaded inside the sandbox, so it is recognized by name here).
            if (failure.getException() != null && failure.getException().getClass().getName().endsWith("UiHost$Failure")) continue;
            StringWriter trace = new StringWriter();
            if (failure.getException() != null) failure.getException().printStackTrace(new PrintWriter(trace));
            System.out.println("FAILED " + failure.getTestHeader() + " with an unexpected error:\n" + trace);
        }
        boolean complete = result.getRunCount() == count && result.getIgnoreCount() == 0;
        if (!complete) System.out.println("FAILED: " + count + " scenario(s) were requested but " + result.getRunCount() + " ran.");
        System.out.println("RESULT " + (result.getRunCount() - result.getFailureCount()) + " of " + count + " scenario(s) passed in " + result.getRunTime() / 100 / 10.0 + " s");
        // Engine threads are not daemons; exit explicitly so a failed scenario cannot hang the run.
        System.exit(result.wasSuccessful() && complete ? 0 : 1);
    }
}
