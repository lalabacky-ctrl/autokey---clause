package vn.cockpit.keyhook;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.UserHandle;
import android.service.notification.StatusBarNotification;

/**
 * Ô thông báo của phần xử lý phím. Android bắt app chạy ngầm phải có một ô, mà AutoKeyServer đặt ô trống trơn:
 * trên thanh trạng thái là hình vuông trắng, kéo xuống là câu tiếng Anh. Đặt lại cho có hình, có chữ, chạm là mở AutoKey.
 */
final class Badge {
    /** Số của ô đó, và kênh của nó. Theo AutoKeyService. */
    private static final int ID = 1023;
    private static final String CHANNEL = "com.flyme.auto.keyserver";
    private static final int SIZE = 72;

    private Badge() {
    }

    /** @return false là phần xử lý phím chưa đặt ô nào */
    static boolean show(Context app) throws ReflectiveOperationException {
        NotificationManager notes = app.getSystemService(NotificationManager.class);
        boolean there = false;
        for (StatusBarNotification one : notes.getActiveNotifications()) there |= one.getId() == ID;
        if (!there) return false;
        notes.createNotificationChannel(new NotificationChannel(CHANNEL, "AutoKey đang chạy", NotificationManager.IMPORTANCE_LOW)); // đổi tên kênh, mức giữ nguyên
        Intent open = new Intent(app, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        UserHandle anyone = (UserHandle) UserHandle.class.getField("CURRENT").get(null); // ai đang ngồi trước màn hình thì mở cho người đó
        PendingIntent tap = (PendingIntent) PendingIntent.class.getMethod("getActivityAsUser", Context.class, int.class, Intent.class, int.class, Bundle.class, UserHandle.class)
                .invoke(null, app, 0, open, PendingIntent.FLAG_UPDATE_CURRENT, null, anyone);
        notes.notify(ID, new Notification.Builder(app, CHANNEL).setSmallIcon(Icon.createWithBitmap(wheel())).setContentTitle("AutoKey đang chạy")
                .setContentText("Chạm để chọn việc cho nút vô lăng").setContentIntent(tap).setOngoing(true).setShowWhen(false).build());
        return true;
    }

    /** Vô lăng một màu: thanh trạng thái chỉ lấy hình dáng, màu thì nó tự tô. */
    private static Bitmap wheel() {
        Bitmap all = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(all);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(7);
        paint.setStrokeCap(Paint.Cap.ROUND);
        canvas.drawCircle(36, 36, 28, paint);
        canvas.drawLine(9, 32, 26, 34, paint);
        canvas.drawLine(63, 32, 46, 34, paint);
        canvas.drawLine(36, 46, 36, 62, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(36, 37, 11, paint);
        return all;
    }
}
