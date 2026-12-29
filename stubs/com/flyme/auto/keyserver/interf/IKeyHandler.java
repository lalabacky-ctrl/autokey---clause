package com.flyme.auto.keyserver.interf;

import android.content.Context;

/** Khai báo giả, chỉ để biên dịch. Lớp thật nằm sẵn trong AutoKeyServer: một nút trên vô lăng. */
public interface IKeyHandler {
    void onDispose(Context context, int state);
}
