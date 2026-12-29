package com.flyme.auto.keyserver.handler;

import android.content.Context;

public final class ConfirmKeyHandler implements com.flyme.auto.keyserver.interf.IKeyHandler {
    public ConfirmKeyHandler(com.flyme.auto.keyserver.interf.IConfirmKeyEventCallback callback) {}

    @Override public void onDispose(Context context, int state) { Calls.LOG.add("phat:" + state); }
}
