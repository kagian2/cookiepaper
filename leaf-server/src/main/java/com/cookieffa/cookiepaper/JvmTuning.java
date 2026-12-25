package com.cookieffa.cookiepaper;

import com.sun.management.HotSpotDiagnosticMXBean;
import com.sun.management.VMOption;
import java.lang.management.ManagementFactory;

/**
 * Java options that can still be changed after the JVM has started, for hosts where the start command is fixed.
 * They stop the heap from growing far beyond what is in use; an option set on the command line is left alone.
 * Measured with 24 bots and -Xmx3G: about 3.0 GB for the process instead of 3.7 GB, same mspt, more but shorter collections.
 */
public final class JvmTuning {

    private JvmTuning() {
    }

    public static void apply() {
        if (Boolean.getBoolean("cookiepaper.noJvmTuning")) {
            return;
        }
        try {
            final HotSpotDiagnosticMXBean vm = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
            if (vm == null || !Boolean.parseBoolean(vm.getVMOption("UseG1GC").getValue())) {
                return;
            }
            // By default G1 keeps up to 70% of the heap free. The lower bound has to be set first, it may not exceed the upper one.
            set(vm, "MinHeapFreeRatio", "20");
            set(vm, "MaxHeapFreeRatio", "40");
        } catch (final Throwable ignored) {
            // Not HotSpot, or a Java build without the management module: keep the defaults.
        }
    }

    private static void set(final HotSpotDiagnosticMXBean vm, final String name, final String value) {
        final VMOption option = vm.getVMOption(name);
        if (option.isWriteable() && (option.getOrigin() == VMOption.Origin.DEFAULT || option.getOrigin() == VMOption.Origin.ERGONOMIC)) {
            vm.setVMOption(name, value);
        }
    }
}
