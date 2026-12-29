package com.flyme.auto.keyserver.handler;

import android.content.Context;

import com.flyme.auto.keyserver.interf.IConfirmKeyEventCallback;

/** Khai báo giả, chỉ để biên dịch. Lớp thật nằm sẵn trong AutoKeyServer, patch.py mở sẵn hai hàm này. */
public final class VoiceKeyHandler implements IConfirmKeyEventCallback {
    public void onDisposeDefault(Context context, int state) {
    }

    public void handleLongPress(Context context, boolean provisioned) {
    }
}
