package app.chant.aumnamahshivaya.platform

import android.content.Context
import android.content.pm.ApplicationInfo

/** Whether this is a debuggable build: the debug launch's options (DebugLaunch) and the sky's frame count are read only then. */
internal val Context.isDebuggable: Boolean
    get() = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
