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
    private Resources resources;
    private Function1<? super Context, Unit> openSettings;

    public Resources getResources() {
        return resources;
    }

    public void setResources(Resources resources) {
        this.resources = resources;
    }

    public Function1<? super Context, Unit> getOpenSettings() {
        return openSettings;
    }

    public void setOpenSettings(Function1<? super Context, Unit> openSettings) {
        this.openSettings = openSettings;
    }

    public void load(Context context) throws Throwable {
        load();
    }
}
