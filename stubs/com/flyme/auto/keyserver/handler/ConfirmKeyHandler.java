package com.flyme.auto.keyserver.handler;

import android.content.Context;

import com.flyme.auto.keyserver.interf.IConfirmKeyEventCallback;
import com.flyme.auto.keyserver.interf.IKeyHandler;

/** Khai báo giả, chỉ để biên dịch. Lớp thật nằm sẵn trong AutoKeyServer: nút dừng / phát. */
public final class ConfirmKeyHandler implements IKeyHandler {
    public ConfirmKeyHandler(IConfirmKeyEventCallback callback) {
    }

    @Override public void onDispose(Context context, int state) {
    }
}
