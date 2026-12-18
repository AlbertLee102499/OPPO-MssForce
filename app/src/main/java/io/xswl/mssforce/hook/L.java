package io.xswl.mssforce.hook;

import android.util.Log;

final class L {
    static final String TAG = "MssForce";

    private L() {
    }

    static void i(String msg) {
        ModuleMain m = ModuleMain.peek();
        if (m != null) {
            try {
                m.log(Log.INFO, TAG, msg);
                return;
            } catch (Throwable ignored) {
            }
        }
        Log.i(TAG, msg);
    }

    static void e(String msg, Throwable t) {
        ModuleMain m = ModuleMain.peek();
        if (m != null) {
            try {
                m.log(Log.ERROR, TAG, msg, t);
                return;
            } catch (Throwable ignored) {
            }
        }
        Log.e(TAG, msg, t);
    }
}
