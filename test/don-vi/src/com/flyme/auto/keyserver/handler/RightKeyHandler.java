package com.flyme.auto.keyserver.handler;

import android.content.Context;

public final class RightKeyHandler implements com.flyme.auto.keyserver.interf.IKeyHandler {
    @Override public void onDispose(Context context, int state) { Calls.LOG.add("ke:" + state); }
}
