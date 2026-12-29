package com.flyme.auto.keyserver.handler;

import android.content.Context;

public final class TopKeyHandler implements com.flyme.auto.keyserver.interf.IKeyHandler {
    @Override public void onDispose(Context context, int state) { Calls.LOG.add("to:" + state); }
}
