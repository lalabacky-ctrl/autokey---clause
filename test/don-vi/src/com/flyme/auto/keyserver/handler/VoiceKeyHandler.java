package com.flyme.auto.keyserver.handler;

import android.content.Context;

public final class VoiceKeyHandler implements com.flyme.auto.keyserver.interf.IConfirmKeyEventCallback {
    public void onDisposeDefault(Context context, int state) {
        Calls.LOG.add("voice:" + state);
    }

    public void handleLongPress(Context context, boolean provisioned) {
        Calls.LOG.add("voice:giu");
    }
}
