Stand-ins for androidx.test:monitor

Robolectric 4.17 starts an activity through its RoboMonitoringInstrumentation, which refers to a
few classes of the library androidx.test:monitor. That library is published only on Google's Maven
host, which a session may not download from, so the classes Robolectric loads on this path are
written out here: the lifecycle and intent monitor interfaces, their registries, plain
implementations of them, and InstrumentationRegistry.

They are not the real library. They hold just the behavior Robolectric calls: registering
callbacks and passing activity and application lifecycle stages on to them. They are compiled with
the harness into build/ui-host/<name>/classes/host and are used only by tooling/ui_shots.sh.

If Robolectric is updated and a class is reported missing (NoClassDefFoundError: androidx/test/...),
add the class here with the methods Robolectric calls; `javap -c` on the Robolectric jar shows them.
