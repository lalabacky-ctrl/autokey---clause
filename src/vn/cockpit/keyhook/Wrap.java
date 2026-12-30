package vn.cockpit.keyhook;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Xếp con từ trái sang phải, hết chỗ thì xuống hàng. */
final class Wrap extends ViewGroup {
    private final int gap;

    Wrap(Context c, int gap) {
        super(c);
        this.gap = gap;
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int most = MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(most, free);
        setMeasuredDimension(width, place(width, false));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        place(r - l, true);
    }

    private int place(int width, boolean now) {
        int x = 0, y = 0, tall = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
            if (x > 0 && x + w > width) {
                x = 0;
                y += tall + gap;
                tall = 0;
            }
            if (now) v.layout(x, y, x + w, y + h);
            x += w + gap;
            tall = Math.max(tall, h);
        }
        return y + tall;
    }
}
