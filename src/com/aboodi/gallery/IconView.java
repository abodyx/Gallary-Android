package com.aboodi.gallery;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Hand-drawn line icons, One UI style. No emoji. */
public class IconView extends View {
    public static final int IMAGE = 1, ALBUMS = 2, TAG = 3, MENU = 4, SEARCH = 5,
            MORE = 6, HEART = 7, HEART_FILL = 8, SHARE = 9, TRASH = 10, PENCIL = 11,
            SPARKLE = 12, EYE = 13, ROTATE = 14, PLAY = 15, LOCK = 16, GEAR = 17,
            CAMERA = 18, CLOCK = 19, HIDE = 20, BACK = 21, FULLSCREEN = 22,
            VIDEO = 23, INFO = 24, CHECK = 25;

    private int type;
    private int color = Color.BLACK;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public IconView(Context ctx, int type, int color) {
        super(ctx);
        this.type = type;
        this.color = color;
    }

    public void setType(int type) { this.type = type; invalidate(); }
    public void setColor(int color) { this.color = color; invalidate(); }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        float s = Math.min(w, h) / 24f;
        c.save();
        c.translate((w - 24 * s) / 2f, (h - 24 * s) / 2f);
        c.scale(s, s);
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.7f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        Path p = new Path();
        switch (type) {
            case IMAGE:
                c.drawRoundRect(new RectF(3, 5, 21, 19), 2.5f, 2.5f, paint);
                c.drawCircle(8.5f, 10f, 1.8f, paint);
                p.moveTo(4, 18); p.lineTo(10, 12.5f); p.lineTo(14, 16); p.lineTo(17, 13.5f); p.lineTo(20, 18);
                c.drawPath(p, paint);
                break;
            case ALBUMS:
                c.drawRoundRect(new RectF(5, 3.5f, 19, 20.5f), 2.5f, 2.5f, paint);
                c.drawLine(8.5f, 3.5f, 8.5f, 20.5f, paint);
                break;
            case TAG:
                p.moveTo(6, 3.5f); p.lineTo(18, 3.5f); p.lineTo(18, 20.5f);
                p.lineTo(12, 16.5f); p.lineTo(6, 20.5f); p.close();
                c.drawPath(p, paint);
                break;
            case MENU:
                c.drawLine(4, 7, 20, 7, paint);
                c.drawLine(4, 12, 20, 12, paint);
                c.drawLine(4, 17, 20, 17, paint);
                break;
            case SEARCH:
                c.drawCircle(10.5f, 10.5f, 6.5f, paint);
                c.drawLine(15.5f, 15.5f, 20.5f, 20.5f, paint);
                break;
            case MORE:
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 5.5f, 1.7f, paint);
                c.drawCircle(12, 12, 1.7f, paint);
                c.drawCircle(12, 18.5f, 1.7f, paint);
                break;
            case HEART:
            case HEART_FILL:
                p.moveTo(12, 20);
                p.cubicTo(4, 14.5f, 3, 9.5f, 6.2f, 6.8f);
                p.cubicTo(8.6f, 4.8f, 11.4f, 6, 12, 8);
                p.cubicTo(12.6f, 6, 15.4f, 4.8f, 17.8f, 6.8f);
                p.cubicTo(21, 9.5f, 20, 14.5f, 12, 20);
                if (type == HEART_FILL) paint.setStyle(Paint.Style.FILL);
                c.drawPath(p, paint);
                break;
            case SHARE:
                c.drawLine(12, 15, 12, 4, paint);
                p.moveTo(7.5f, 8); p.lineTo(12, 3.5f); p.lineTo(16.5f, 8);
                c.drawPath(p, paint);
                p.reset();
                p.moveTo(5, 13); p.lineTo(5, 20); p.lineTo(19, 20); p.lineTo(19, 13);
                c.drawPath(p, paint);
                break;
            case TRASH:
                c.drawLine(4, 6.5f, 20, 6.5f, paint);
                p.moveTo(6.5f, 6.5f); p.lineTo(7.5f, 20); p.lineTo(16.5f, 20); p.lineTo(17.5f, 6.5f);
                c.drawPath(p, paint);
                p.reset();
                p.moveTo(9.5f, 6.5f); p.lineTo(10, 3.8f); p.lineTo(14, 3.8f); p.lineTo(14.5f, 6.5f);
                c.drawPath(p, paint);
                c.drawLine(10, 10.5f, 10.4f, 16.5f, paint);
                c.drawLine(14, 10.5f, 13.6f, 16.5f, paint);
                break;
            case PENCIL:
                p.moveTo(16.5f, 4.5f); p.lineTo(19.5f, 7.5f); p.lineTo(9, 18);
                p.lineTo(4.8f, 19.2f); p.lineTo(6, 15); p.close();
                c.drawPath(p, paint);
                c.drawLine(14.5f, 6.5f, 17.5f, 9.5f, paint);
                break;
            case SPARKLE:
                p.moveTo(12, 3); p.quadTo(13.2f, 9, 19, 10.5f);
                p.quadTo(13.2f, 12, 12, 18);
                p.quadTo(10.8f, 12, 5, 10.5f);
                p.quadTo(10.8f, 9, 12, 3);
                c.drawPath(p, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(18.5f, 17.5f, 1.4f, paint);
                c.drawCircle(6, 18.5f, 1.1f, paint);
                break;
            case EYE:
                p.moveTo(2.5f, 12);
                p.quadTo(12, 4.5f, 21.5f, 12);
                p.quadTo(12, 19.5f, 2.5f, 12);
                c.drawPath(p, paint);
                c.drawCircle(12, 12, 3.2f, paint);
                break;
            case HIDE:
                p.moveTo(2.5f, 12);
                p.quadTo(12, 4.5f, 21.5f, 12);
                p.quadTo(12, 19.5f, 2.5f, 12);
                c.drawPath(p, paint);
                c.drawCircle(12, 12, 3.2f, paint);
                c.drawLine(4, 20, 20, 4, paint);
                break;
            case ROTATE:
                c.drawArc(new RectF(5, 5, 19, 19), -55, 295, false, paint);
                paint.setStyle(Paint.Style.FILL);
                p.moveTo(19.6f, 2.8f); p.lineTo(20.2f, 8.6f); p.lineTo(14.6f, 7.2f); p.close();
                c.drawPath(p, paint);
                break;
            case PLAY:
                paint.setStyle(Paint.Style.FILL);
                p.moveTo(8, 5); p.lineTo(19, 12); p.lineTo(8, 19); p.close();
                c.drawPath(p, paint);
                break;
            case LOCK:
                c.drawRoundRect(new RectF(5.5f, 10.5f, 18.5f, 20.5f), 2f, 2f, paint);
                c.drawArc(new RectF(8, 4, 16, 13), 180, 180, false, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 15.5f, 1.7f, paint);
                break;
            case GEAR:
                c.drawCircle(12, 12, 3.4f, paint);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    c.drawLine(12 + (float) Math.cos(a) * 6.2f, 12 + (float) Math.sin(a) * 6.2f,
                            12 + (float) Math.cos(a) * 8.6f, 12 + (float) Math.sin(a) * 8.6f, paint);
                }
                break;
            case CAMERA:
                c.drawRoundRect(new RectF(3, 7, 21, 19), 2.5f, 2.5f, paint);
                p.moveTo(8.5f, 7); p.lineTo(10, 4.5f); p.lineTo(14, 4.5f); p.lineTo(15.5f, 7);
                c.drawPath(p, paint);
                c.drawCircle(12, 13, 3.6f, paint);
                break;
            case CLOCK:
                c.drawCircle(12, 12, 8.5f, paint);
                c.drawLine(12, 7.5f, 12, 12, paint);
                c.drawLine(12, 12, 15.5f, 14, paint);
                break;
            case BACK:
                p.moveTo(15, 4.5f); p.lineTo(7.5f, 12); p.lineTo(15, 19.5f);
                c.drawPath(p, paint);
                break;
            case FULLSCREEN:
                p.moveTo(4, 9); p.lineTo(4, 4); p.lineTo(9, 4);
                p.moveTo(15, 4); p.lineTo(20, 4); p.lineTo(20, 9);
                p.moveTo(20, 15); p.lineTo(20, 20); p.lineTo(15, 20);
                p.moveTo(9, 20); p.lineTo(4, 20); p.lineTo(4, 15);
                c.drawPath(p, paint);
                break;
            case VIDEO:
                c.drawRoundRect(new RectF(3, 6, 21, 18), 2.5f, 2.5f, paint);
                paint.setStyle(Paint.Style.FILL);
                p.moveTo(10, 9.5f); p.lineTo(15.5f, 12); p.lineTo(10, 14.5f); p.close();
                c.drawPath(p, paint);
                break;
            case INFO:
                c.drawCircle(12, 12, 8.5f, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 8, 1.5f, paint);
                paint.setStyle(Paint.Style.STROKE);
                c.drawLine(12, 11.5f, 12, 16.5f, paint);
                break;
            case CHECK:
                p.moveTo(4.5f, 12.5f); p.lineTo(9.5f, 17.5f); p.lineTo(19.5f, 6.5f);
                c.drawPath(p, paint);
                break;
        }
        c.restore();
    }
}
