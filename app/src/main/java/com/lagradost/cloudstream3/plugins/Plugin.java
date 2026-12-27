package com.lagradost.cloudstream3.plugins;

import android.content.Context;
import android.content.res.Resources;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;

/**
 * Small Android-side compatibility surface expected by CloudStream .cs3 plugins.
 * The actual provider API (BasePlugin/MainAPI) is supplied by the pinned CloudStream library.
 */
public abstract class Plugin extends BasePlugin {
    public Resources resources;
    public Function1<? super Context, Unit> openSettings;

    public void load(Context context) throws Throwable {
        load();
    }
}
