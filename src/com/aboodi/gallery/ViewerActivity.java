package com.aboodi.gallery;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.app.Activity;
import android.app.PendingIntent;
import android.app.WallpaperManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;

public class ViewerActivity extends Activity {
    private int index;
    private ImageView neighborView;
    private int neighborIndex = -1;
    private boolean isPagingDrag = false;
    private boolean isSettling = false;
    private float pageDragStartX = 0f;
    private float pageDragStartY = 0f;
    private float currentDragX = 0f;

    private FrameLayout stage;
    private LinearLayout topBar, bottomBar, videoControls;
    private TextView titleView, metaView, playBtn, timeView;
    private IconView favBtn;
    private IconView sparkleBtn;
    private View sparkleWrap;
    private SeekBar seekBar;
    private ImageView imageView;
    private VideoView videoView;
    private Bitmap currentBitmap;
    private boolean chromeVisible = true;

    private final Matrix baseMatrix = new Matrix();
    private final Matrix matrix = new Matrix();
    private float scale = 1f;
    private float lastPanX = 0f;
    private float lastPanY = 0f;

    private GestureDetector gestures;
    private ScaleGestureDetector scaler;
    private boolean slideshow = false;

    private final Runnable slideTick = new Runnable() {
        @Override
        public void run() {
            if (!slideshow) return;
            if (index + 1 < MediaItem.current.size()) {
                move(1);
                handler.postDelayed(this, 3000);
            } else {
                slideshow = false;
            }
        }
    };

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable filmFadeRunnable = () -> {
        if (chromeVisible && ViewerActivity.this.filmScroll != null) {
            ViewerActivity.this.filmScroll.animate().alpha(0.35f).translationY(dp(8)).setDuration(350).start();
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (videoView != null && seekBar != null) {
                int dur = Math.max(videoView.getDuration(), 1);
                int pos = videoView.getCurrentPosition();
                seekBar.setMax(dur);
                seekBar.setProgress(pos);
                timeView.setText(formatTime(pos) + " / " + formatTime(dur));
                playBtn.setText(videoView.isPlaying() ? "❚❚" : "▶");
                if (cinematic && cineSeek != null) {
                    cineSeek.setMax(dur);
                    cineSeek.setProgress(pos);
                    cineTime.setText(formatTime(pos) + "   /   " + formatTime(dur));
                    cinePlay.setText(videoView.isPlaying() ? "❚❚" : "▶");
                }
            }
            handler.postDelayed(this, 400);
        }
    };

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private String formatTime(int ms) {
        int s = Math.max(0, ms) / 1000;
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        index = getIntent().getIntExtra("index", 0);
        slideshow = getIntent().getBooleanExtra("slideshow", false);
        buildUi();
        show();
        if (slideshow) handler.postDelayed(slideTick, 3000);
    }

    private GradientDrawable circle(int fill, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fill);
        d.setStroke(dp(1), stroke);
        return d;
    }

    private TextView circleButton(String symbol) {
        TextView t = new TextView(this);
        t.setText(symbol);
        t.setTextColor(Color.WHITE);
        t.setTextSize(20);
        t.setGravity(Gravity.CENTER);
        t.setBackground(circle(0x33000000, 0x88FFFFFF));
        return t;
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        stage = new FrameLayout(this);
        root.addView(stage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(16), dp(16), dp(16), dp(8));
        FrameLayout backBtn = new FrameLayout(this);
        GradientDrawable backBg = new GradientDrawable();
        backBg.setShape(GradientDrawable.OVAL);
        backBg.setColor(0x8C1C1C24);
        backBg.setStroke(dp(1), 0x40FFFFFF);
        backBtn.setBackground(backBg);
        IconView backIcon = new IconView(this, IconView.BACK, Color.WHITE);
        FrameLayout.LayoutParams bip = new FrameLayout.LayoutParams(dp(22), dp(22));
        bip.gravity = Gravity.CENTER;
        backBtn.addView(backIcon, bip);
        backBtn.setOnClickListener(v -> finish());
        topBar.addView(backBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setGravity(Gravity.CENTER);
        titleView = new TextView(this);
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(13);
        titleView.setSingleLine(true);
        titleView.setGravity(Gravity.CENTER);
        titleView.setShadowLayer(6, 0, 2, Color.BLACK);
        metaView = new TextView(this);
        metaView.setTextColor(0xFFDDDDDD);
        metaView.setTextSize(12);
        metaView.setGravity(Gravity.CENTER);
        metaView.setShadowLayer(6, 0, 2, Color.BLACK);
        titles.addView(titleView);
        titles.addView(metaView);
        titles.setVisibility(View.INVISIBLE);
        topBar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout topPill = new LinearLayout(this);
        topPill.setOrientation(LinearLayout.HORIZONTAL);
        topPill.setGravity(Gravity.CENTER);
        GradientDrawable pillBg2 = new GradientDrawable();
        pillBg2.setColor(0x8C1C1C24);
        pillBg2.setStroke(dp(1), 0x40FFFFFF);
        pillBg2.setCornerRadius(dp(30));
        topPill.setBackground(pillBg2);
        topPill.setPadding(dp(6), dp(4), dp(6), dp(4));
        IconView moreTop = new IconView(this, IconView.MORE, Color.WHITE);
        moreTop.setPadding(dp(10), dp(8), dp(10), dp(8));
        moreTop.setOnClickListener(v -> moreMenu());
        topPill.addView(moreTop, new LinearLayout.LayoutParams(dp(40), dp(36)));
        topBar.addView(topPill);

        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.gravity = Gravity.TOP;
        root.addView(topBar, tp);

        LinearLayout bottomWrap = new LinearLayout(this);
        bottomWrap.setOrientation(LinearLayout.VERTICAL);
        bottomWrap.setPadding(dp(18), dp(8), dp(18), dp(20));
        bottomWrap.setBackgroundColor(0x00000000);

        videoControls = new LinearLayout(this);
        videoControls.setOrientation(LinearLayout.HORIZONTAL);
        videoControls.setGravity(Gravity.CENTER_VERTICAL);
        videoControls.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        videoControls.setVisibility(View.GONE);
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(0x8C1C1C24);
        pillBg.setCornerRadius(dp(32));
        pillBg.setStroke(dp(1), 0x40FFFFFF);
        videoControls.setBackground(pillBg);
        videoControls.setPadding(dp(8), dp(6), dp(12), dp(6));

        playBtn = new TextView(this);
        playBtn.setText("▶");
        playBtn.setTextColor(Color.WHITE);
        playBtn.setTextSize(15);
        playBtn.setGravity(Gravity.CENTER);
        GradientDrawable playBg = new GradientDrawable();
        playBg.setShape(GradientDrawable.OVAL);
        playBg.setColor(0xFF5B8DEF);
        playBtn.setBackground(playBg);
        Anim.press(playBtn);
        playBtn.setOnClickListener(v -> {
            if (videoView == null) return;
            if (videoView.isPlaying()) videoView.pause();
            else videoView.start();
        });
        videoControls.addView(playBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));

        seekBar = new SeekBar(this);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (fromUser && videoView != null) videoView.seekTo(p);
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {}
        });
        LinearLayout.LayoutParams sklp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sklp.setMargins(dp(6), 0, dp(4), 0);
        videoControls.addView(seekBar, sklp);

        timeView = new TextView(this);
        timeView.setTextColor(Color.WHITE);
        timeView.setTextSize(12);
        timeView.setTextDirection(View.TEXT_DIRECTION_LTR);
        videoControls.addView(timeView);

        cinematicBtn = new IconView(this, IconView.FULLSCREEN, Color.WHITE);
        cinematicBtn.setPadding(dp(9), dp(9), dp(9), dp(9));
        Anim.press(cinematicBtn);
        cinematicBtn.setOnClickListener(v -> enterCinematic());
        LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(dp(38), dp(38));
        cblp.setMargins(dp(6), 0, 0, 0);
        videoControls.addView(cinematicBtn, cblp);

        LinearLayout.LayoutParams vclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vclp.setMargins(0, 0, 0, dp(8));
        bottomWrap.addView(videoControls, vclp);

        filmScroll = new HorizontalScrollView(this);
        filmScroll.setHorizontalScrollBarEnabled(false);
        filmstrip = new LinearLayout(this);
        filmstrip.setOrientation(LinearLayout.HORIZONTAL);
        filmstrip.setGravity(Gravity.CENTER_VERTICAL);
        filmstrip.setPadding(dp(6), dp(6), dp(6), dp(10));
        filmScroll.addView(filmstrip);
        bottomWrap.addView(filmScroll);

        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER);
        GradientDrawable whitePill = new GradientDrawable();
        whitePill.setColor(0x8C1C1C24);
        whitePill.setStroke(dp(1), 0x40FFFFFF);
        whitePill.setCornerRadius(dp(40));
        bottomBar.setBackground(whitePill);
        bottomBar.setPadding(dp(10), dp(6), dp(10), dp(6));

        favBtn = new IconView(this, IconView.HEART, Color.WHITE);
        IconView editBtn = new IconView(this, IconView.PENCIL, Color.WHITE);
        sparkleBtn = new IconView(this, IconView.SPARKLE, Color.WHITE);
        IconView shareBtn = new IconView(this, IconView.SHARE, Color.WHITE);
        IconView trashBtn = new IconView(this, IconView.TRASH, Color.WHITE);

        favBtn.setOnClickListener(v -> {
            MainActivity.toggleFavorite(this, current().id);
            updateFav();
        });
        editBtn.setOnClickListener(v -> editExternal());
        sparkleBtn.setOnClickListener(v -> {
            MediaItem cur = current();
            if (cur != null && cur.isVideo) playExternal();
            else autoEnhance();
        });
        shareBtn.setOnClickListener(v -> shareCurrent());
        trashBtn.setOnClickListener(v -> trashCurrent());

        IconView[] btns = {trashBtn, editBtn, shareBtn, favBtn, sparkleBtn};
        String[] btnLabels = {"حذف", "تعديل", "مشاركة", "مفضلة", "تشغيل"};
        for (int bi = 0; bi < btns.length; bi++) {
            IconView t = btns[bi];
            Anim.press(t);
            t.setPadding(dp(9), dp(7), dp(9), dp(7));
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(0x24FFFFFF);
            circle.setStroke(dp(1), 0x4DFFFFFF);
            t.setBackground(circle);
            LinearLayout wrap = new LinearLayout(this);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setGravity(Gravity.CENTER);
            wrap.addView(t, new LinearLayout.LayoutParams(dp(34), dp(34)));
            TextView lab = new TextView(this);
            lab.setText(btnLabels[bi]);
            lab.setTextColor(0xFFDDDDDD);
            lab.setTextSize(10);
            lab.setGravity(Gravity.CENTER);
            wrap.addView(lab);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            blp.setMargins(dp(4), dp(4), dp(4), dp(4));
            bottomBar.addView(wrap, blp);
            if (t == sparkleBtn) sparkleWrap = wrap;
        }

        LinearLayout.LayoutParams bblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bblp.gravity = Gravity.CENTER_HORIZONTAL;
        bottomWrap.addView(bottomBar, bblp);

        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.gravity = Gravity.BOTTOM;
        root.addView(bottomWrap, bp);
        this.bottomWrap = bottomWrap;

        cinematicOverlay = buildCinematic();
        cinematicOverlay.setVisibility(View.GONE);
        root.addView(cinematicOverlay);

        sheetOverlay = new FrameLayout(this);
        sheetOverlay.setVisibility(View.GONE);
        sheetOverlay.setElevation(dp(30));
        root.addView(sheetOverlay);
        setContentView(root);

        gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                toggleChrome();
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (isSettling || e1 == null || e2 == null) return false;
                if (scale > 1.05f && imageView != null && imageView.getDrawable() != null) {
                    lastPanX -= dx;
                    lastPanY -= dy;
                    matrix.postTranslate(-dx, -dy);
                    imageView.setImageMatrix(matrix);
                    return true;
                }
                return false;
            }

            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (isSettling || scale > 1.05f || e1 == null || e2 == null) return false;
                if (!isPagingDrag) return false;
                float totalDx = e2.getX() - e1.getX();
                float totalDy = e2.getY() - e1.getY();
                if (Math.abs(totalDx) > Math.abs(totalDy) && (Math.abs(totalDx) > dp(75) || Math.abs(vx) > dp(700))) {
                    int delta = totalDx > 0 ? 1 : -1;
                    completeSwipeTo(delta);
                    return true;
                }
                return false;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (imageView != null && currentBitmap != null) {
                    if (scale > 1.05f) {
                        scale = 1f;
                        lastPanX = 0f;
                        lastPanY = 0f;
                        fitCenter(imageView, currentBitmap);
                    } else {
                        float targetFactor = 2.2f;
                        scale = targetFactor;
                        matrix.postScale(targetFactor, targetFactor, e.getX(), e.getY());
                        imageView.setImageMatrix(matrix);
                    }
                }
                return true;
            }
        });

        scaler = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                if (imageView == null || currentBitmap == null) return false;
                float factor = d.getScaleFactor();
                float nextScale = Math.max(1f, Math.min(6f, scale * factor));
                float appliedFactor = nextScale / scale;
                scale = nextScale;
                matrix.postScale(appliedFactor, appliedFactor, d.getFocusX(), d.getFocusY());
                if (scale <= 1.02f) {
                    scale = 1f;
                    lastPanX = 0f;
                    lastPanY = 0f;
                    fitCenter(imageView, currentBitmap);
                } else {
                    imageView.setImageMatrix(matrix);
                }
                return true;
            }
        });
    }

    private View activeMediaView() {
        return videoView != null ? videoView : imageView;
    }

    private void ensureNeighborView(int targetIdx) {
        if (targetIdx < 0 || targetIdx >= MediaItem.current.size()) {
            hideNeighborView();
            return;
        }
        if (neighborView == null) {
            neighborView = new ImageView(this);
            neighborView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            neighborView.setBackgroundColor(Color.BLACK);
            stage.addView(neighborView, 0, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        neighborView.setVisibility(View.VISIBLE);
        neighborView.setAlpha(1f);
        if (neighborIndex != targetIdx) {
            neighborIndex = targetIdx;
            neighborView.setImageDrawable(null);
            ThumbLoader.load(this, MediaItem.current.get(targetIdx), neighborView, 1400);
        }
    }

    private void hideNeighborView() {
        neighborIndex = -1;
        if (neighborView != null) {
            neighborView.animate().cancel();
            neighborView.setVisibility(View.GONE);
            neighborView.setTranslationX(0f);
            neighborView.setImageDrawable(null);
        }
    }

    private void updatePagingPositions(float dx) {
        View mv = activeMediaView();
        if (mv == null) return;
        float w = stage.getWidth() > 0 ? stage.getWidth() : getResources().getDisplayMetrics().widthPixels;
        int nIdx = index + (dx > 0 ? 1 : -1);
        boolean hasNeighbor = nIdx >= 0 && nIdx < MediaItem.current.size();

        // مقاومة خفيفة عند الوصول لأول أو آخر عنصر
        float effectiveDx = hasNeighbor ? dx : dx * 0.25f;
        currentDragX = effectiveDx;
        mv.animate().cancel();
        mv.setTranslationX(effectiveDx);
        mv.setAlpha(1f);

        if (hasNeighbor) {
            ensureNeighborView(nIdx);
            neighborView.animate().cancel();
            float startOffset = dx > 0 ? -w : w;
            neighborView.setTranslationX(startOffset + effectiveDx);
        } else {
            hideNeighborView();
        }
    }

    private void finishPagingGesture(float vx) {
        if (!isPagingDrag) return;
        isPagingDrag = false;
        View mv = activeMediaView();
        float w = stage.getWidth() > 0 ? stage.getWidth() : getResources().getDisplayMetrics().widthPixels;
        int nIdx = index + (currentDragX > 0 ? 1 : -1);
        boolean hasNeighbor = nIdx >= 0 && nIdx < MediaItem.current.size();
        boolean commitSwipe = hasNeighbor && (Math.abs(currentDragX) > w * 0.28f || Math.abs(vx) > dp(650));

        if (commitSwipe && mv != null) {
            isSettling = true;
            float outX = currentDragX > 0 ? w : -w;
            if (neighborView != null) {
                neighborView.animate().cancel();
                neighborView.animate().translationX(0f).setDuration(190)
                        .setInterpolator(new DecelerateInterpolator()).start();
            }
            mv.animate().cancel();
            mv.animate().translationX(outX).setDuration(190)
                    .setInterpolator(new DecelerateInterpolator())
                    .setListener(new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationEnd(Animator animation) {
                            mv.animate().setListener(null);
                            index = nIdx;
                            currentDragX = 0f;
                            isSettling = false;
                            show(true);
                        }
                    }).start();
        } else {
            snapBackPaging();
        }
    }

    private void completeSwipeTo(int delta) {
        int next = index + delta;
        if (next < 0 || next >= MediaItem.current.size()) {
            snapBackPaging();
            return;
        }
        isPagingDrag = false;
        isSettling = true;
        View mv = activeMediaView();
        float w = stage.getWidth() > 0 ? stage.getWidth() : getResources().getDisplayMetrics().widthPixels;
        float outX = delta > 0 ? w : -w;
        ensureNeighborView(next);
        if (neighborView != null) {
            neighborView.animate().cancel();
            if (Math.abs(neighborView.getTranslationX()) < 1f) {
                neighborView.setTranslationX(delta > 0 ? -w : w);
            }
            neighborView.animate().translationX(0f).setDuration(190)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
        if (mv != null) {
            mv.animate().cancel();
            mv.animate().translationX(outX).setDuration(190)
                    .setInterpolator(new DecelerateInterpolator())
                    .setListener(new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationEnd(Animator animation) {
                            mv.animate().setListener(null);
                            index = next;
                            currentDragX = 0f;
                            isSettling = false;
                            show(true);
                        }
                    }).start();
        } else {
            index = next;
            currentDragX = 0f;
            isSettling = false;
            show(true);
        }
    }

    private void snapBackPaging() {
        isPagingDrag = false;
        currentDragX = 0f;
        View mv = activeMediaView();
        float w = stage.getWidth() > 0 ? stage.getWidth() : getResources().getDisplayMetrics().widthPixels;
        if (mv != null) {
            mv.animate().cancel();
            mv.animate().translationX(0f).alpha(1f).setDuration(180)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
        if (neighborView != null && neighborView.getVisibility() == View.VISIBLE) {
            float targetN = neighborIndex > index ? -w : w;
            neighborView.animate().cancel();
            neighborView.animate().translationX(targetN).setDuration(180)
                    .setInterpolator(new DecelerateInterpolator())
                    .setListener(new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationEnd(Animator animation) {
                            if (neighborView != null) neighborView.animate().setListener(null);
                            hideNeighborView();
                        }
                    }).start();
        }
    }

    private LinearLayout bottomWrap;
    private LinearLayout filmstrip;
    private HorizontalScrollView filmScroll;
    private FrameLayout sheetOverlay;
    private ColorMatrixColorFilter activeFilter;
    private float brightness = 0f;
    private IconView cinematicBtn;
    private FrameLayout cinematicOverlay;
    private TextView cinePlay, cineTime, cineSpeed, cineMute, cineTitle;
    private SeekBar cineSeek;
    private MediaPlayer player;
    private boolean cinematic = false, locked = false, muted = false;
    private float speed = 1f;

    private TextView whiteCircle(String symbol) {
        TextView t = new TextView(this);
        t.setText(symbol);
        t.setTextColor(Color.BLACK);
        t.setTextSize(20);
        t.setGravity(Gravity.CENTER);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(0xF2FFFFFF);
        t.setBackground(d);
        return t;
    }

    private TextView pillIcon(String symbol) {
        TextView t = new TextView(this);
        t.setText(symbol);
        t.setTextColor(Color.BLACK);
        t.setTextSize(20);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12), dp(8), dp(12), dp(8));
        return t;
    }

    private LinearLayout showSheet(String title) {
        sheetOverlay.removeAllViews();
        sheetOverlay.setBackgroundColor(0x66000000);
        sheetOverlay.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sheetOverlay.setOnClickListener(v -> sheetOverlay.setVisibility(View.GONE));
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xD9161620);
        bg.setStroke(dp(1), 0x2EFFFFFF);
        bg.setCornerRadii(new float[]{dp(28), dp(28), dp(28), dp(28), 0, 0, 0, 0});
        panel.setBackground(bg);
        panel.setPadding(dp(22), dp(14), dp(22), dp(30));
        panel.setOnClickListener(v -> {});
        View handle = new View(this);
        GradientDrawable hd = new GradientDrawable();
        hd.setColor(0xFF555560);
        hd.setCornerRadius(dp(3));
        handle.setBackground(hd);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(dp(44), dp(5));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        hp.setMargins(0, 0, 0, dp(16));
        panel.addView(handle, hp);
        if (title != null) {
            TextView t = new TextView(this);
            t.setText(title);
            t.setTextColor(Color.WHITE);
            t.setTextSize(18);
            t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            t.setPadding(0, 0, 0, dp(14));
            panel.addView(t);
        }
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.gravity = Gravity.BOTTOM;
        sheetOverlay.addView(panel, pp);
        sheetOverlay.setVisibility(View.VISIBLE);
        panel.setTranslationY(dp(400));
        panel.animate().translationY(0).setDuration(240).start();
        return panel;
    }

    private void sheetItem(LinearLayout panel, String label, Runnable action) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(16);
        t.setPadding(dp(16), dp(15), dp(16), dp(15));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF23232E);
        bg.setCornerRadius(dp(16));
        t.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(10));
        t.setOnClickListener(v -> {
            sheetOverlay.setVisibility(View.GONE);
            action.run();
        });
        panel.addView(t, lp);
    }

    private void buildFilmstrip() {
        handler.removeCallbacks(filmFadeRunnable);
        filmstrip.removeAllViews();
        int from = Math.max(0, index - 12);
        int to = Math.min(MediaItem.current.size(), index + 13);
        for (int i = from; i < to; i++) {
            final int pos = i;
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            boolean current = i == index;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    current ? dp(44) : dp(36), current ? dp(56) : dp(46));
            lp.setMargins(dp(3), 0, dp(3), 0);
            iv.setLayoutParams(lp);
            iv.setAlpha(current ? 1f : 0.65f);
            iv.setOnClickListener(v -> {
                index = pos;
                show(false);
            });
            ThumbLoader.load(this, MediaItem.current.get(i), iv, 160);
            filmstrip.addView(iv);
        }
        filmScroll.post(() -> filmScroll.scrollTo(dp(12 * 42), 0));
        filmScroll.animate().cancel();
        filmScroll.setAlpha(1f);
        filmScroll.setTranslationY(0f);
        handler.postDelayed(filmFadeRunnable, 3000);
    }

    private ColorMatrixColorFilter filterFor(String name, float bright) {
        ColorMatrix m = new ColorMatrix();
        switch (name) {
            case "warm":
                m.set(new float[]{1.12f, 0, 0, 0, 10, 0, 1.02f, 0, 0, 4, 0, 0, 0.88f, 0, -6, 0, 0, 0, 1, 0});
                break;
            case "cool":
                m.set(new float[]{0.9f, 0, 0, 0, -6, 0, 1.0f, 0, 0, 2, 0, 0, 1.15f, 0, 12, 0, 0, 0, 1, 0});
                break;
            case "mono":
                m.setSaturation(0f);
                break;
            case "vivid":
                m.setSaturation(1.45f);
                break;
            case "enhance": {
                ColorMatrix sat = new ColorMatrix();
                sat.setSaturation(1.25f);
                m.postConcat(sat);
                ColorMatrix con = new ColorMatrix(new float[]{
                        1.12f, 0, 0, 0, -12, 0, 1.12f, 0, 0, -12, 0, 0, 1.12f, 0, -12, 0, 0, 0, 1, 0});
                m.postConcat(con);
                break;
            }
            default:
                break;
        }
        if (bright != 0f) {
            ColorMatrix b = new ColorMatrix(new float[]{
                    1, 0, 0, 0, bright, 0, 1, 0, 0, bright, 0, 0, 1, 0, bright, 0, 0, 0, 1, 0});
            m.postConcat(b);
        }
        return new ColorMatrixColorFilter(m);
    }

    private String currentFilter = "none";

    private void applyFilter() {
        activeFilter = filterFor(currentFilter, brightness);
        if (imageView != null) imageView.setColorFilter(activeFilter);
    }

    private void autoEnhance() {
        if (currentBitmap == null) {
            Toast.makeText(this, "التحسين للصور فقط", Toast.LENGTH_SHORT).show();
            return;
        }
        currentFilter = "enhance";
        applyFilter();
        Toast.makeText(this, "تم التحسين التلقائي", Toast.LENGTH_SHORT).show();
    }

    private void playExternal() {
        MediaItem m = current();
        if (m == null) return;
        if (videoView != null && videoView.isPlaying()) videoView.pause();
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(m.uri, "video/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(i, "تشغيل باستخدام"));
        } catch (Exception e) {
            Toast.makeText(this, "ما فيه مشغل خارجي مثبت", Toast.LENGTH_SHORT).show();
        }
    }

    private void editExternal() {
        MediaItem m = current();
        if (m == null) return;
        Toast.makeText(this, "جاري تجهيز المحرر…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                File dir = new File(getCacheDir(), "edit");
                dir.mkdirs();
                String name = m.name != null && m.name.contains(".") ? m.name
                        : "Gallary" + (m.isVideo ? ".mp4" : ".jpg");
                File out = new File(dir, name);
                try (InputStream in = getContentResolver().openInputStream(m.uri);
                     OutputStream os = new FileOutputStream(out)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                }
                Uri uri = Uri.parse("content://com.aboodi.gallery.provider/edit/" + name);
                runOnUiThread(() -> {
                    Intent i = new Intent(Intent.ACTION_EDIT);
                    i.setDataAndType(uri, m.isVideo ? "video/*" : "image/*");
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    try {
                        startActivity(i);
                    } catch (Exception e) {
                        if (m.isVideo) {
                            Toast.makeText(this, "ما فيه محرر فيديو مثبت",
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(this, "فتحت لك محرر Gallary",
                                    Toast.LENGTH_SHORT).show();
                            openEditor();
                        }
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        "تعذر تجهيز الملف للمحرر", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void openEditor() {
        if (currentBitmap == null) {
            Toast.makeText(this, "المحرر للصور فقط", Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout panel = showSheet("تحرير الصورة");
        String[][] filters = {{"بدون", "none"}, {"دافئ", "warm"}, {"بارد", "cool"},
                {"حيوي", "vivid"}, {"أبيض وأسود", "mono"}, {"تحسين", "enhance"}};
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (String[] f : filters) {
            TextView chip = new TextView(this);
            chip.setText(f[0]);
            chip.setTextColor(Color.WHITE);
            chip.setTextSize(13);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(10), dp(10), dp(10), dp(10));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(f[1].equals(currentFilter) ? 0xFF5B8DEF : 0xFF23232E);
            bg.setCornerRadius(dp(14));
            chip.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            chip.setOnClickListener(v -> {
                currentFilter = f[1];
                applyFilter();
                openEditor();
            });
            row.addView(chip, lp);
        }
        panel.addView(row);
        TextView brightLabel = new TextView(this);
        brightLabel.setText("السطوع");
        brightLabel.setTextColor(Color.WHITE);
        brightLabel.setTextSize(15);
        brightLabel.setPadding(0, dp(18), 0, dp(6));
        panel.addView(brightLabel);
        SeekBar bright = new SeekBar(this);
        bright.setMax(120);
        bright.setProgress((int) brightness + 60);
        bright.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                brightness = p - 60;
                applyFilter();
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {}
        });
        panel.addView(bright);
        TextView save = new TextView(this);
        save.setText("حفظ نسخة معدلة");
        save.setTextColor(Color.WHITE);
        save.setTextSize(16);
        save.setGravity(Gravity.CENTER);
        save.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        save.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable sbg = new GradientDrawable();
        sbg.setColor(0xFF5B8DEF);
        sbg.setCornerRadius(dp(16));
        save.setBackground(sbg);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.setMargins(0, dp(18), 0, 0);
        save.setOnClickListener(v -> {
            sheetOverlay.setVisibility(View.GONE);
            saveEditedCopy();
        });
        panel.addView(save, slp);
    }

    private void saveEditedCopy() {
        if (currentBitmap == null) return;
        new Thread(() -> {
            try {
                Bitmap out = Bitmap.createBitmap(currentBitmap.getWidth(),
                        currentBitmap.getHeight(), Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(out);
                Paint paint = new Paint();
                paint.setColorFilter(activeFilter);
                canvas.drawBitmap(currentBitmap, 0, 0, paint);
                ContentValues values = new ContentValues();
                values.put(MediaStore.Images.Media.DISPLAY_NAME,
                        "Gallary_" + System.currentTimeMillis() + ".jpg");
                values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                if (Build.VERSION.SDK_INT >= 29)
                    values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Gallary");
                Uri uri = getContentResolver().insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                    out.compress(Bitmap.CompressFormat.JPEG, 95, os);
                }
                runOnUiThread(() -> Toast.makeText(this,
                        "تم حفظ النسخة المعدلة في ألبوم Gallary", Toast.LENGTH_LONG).show());
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        "تعذر الحفظ", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void toggleChrome() {
        if (cinematic) return;
        chromeVisible = !chromeVisible;
        int vis = chromeVisible ? View.VISIBLE : View.GONE;
        topBar.setVisibility(vis);
        bottomWrap.setVisibility(vis);
        MediaItem cur = current();
        cinematicBtn.setVisibility(chromeVisible && cur != null && cur.isVideo
                ? View.VISIBLE : View.GONE);
        getWindow().getDecorView().setSystemUiVisibility(chromeVisible
                ? View.SYSTEM_UI_FLAG_VISIBLE
                : View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    private MediaItem current() {
        if (MediaItem.current.isEmpty()) return null;
        index = Math.max(0, Math.min(index, MediaItem.current.size() - 1));
        return MediaItem.current.get(index);
    }

    private void move(int delta) {
        if (isSettling) return;
        int next = index + delta;
        if (next < 0 || next >= MediaItem.current.size()) return;
        completeSwipeTo(delta);
    }

    private void updateFav() {
        MediaItem m = current();
        boolean fav = m != null && MainActivity.favorites(this).contains(m.id);
        favBtn.setType(fav ? IconView.HEART_FILL : IconView.HEART);
        favBtn.setColor(fav ? 0xFFFF5A7A : Color.WHITE);
    }

    private void show() {
        show(false);
    }

    private void show(boolean instantAfterSwipe) {
        MediaItem m = current();
        if (m == null) {
            finish();
            return;
        }
        handler.removeCallbacks(tick);
        handler.removeCallbacks(slideTick);

        // الاحتفاظ بالصورة المحملة في neighborView لمنع الوميض الأسود أثناء تحميل الدقة الكاملة
        Drawable handoffDrawable = null;
        if (instantAfterSwipe && neighborView != null && neighborIndex == index) {
            handoffDrawable = neighborView.getDrawable();
        }

        stage.removeAllViews();
        neighborView = null;
        neighborIndex = -1;
        isPagingDrag = false;
        isSettling = false;
        currentDragX = 0f;
        imageView = null;
        videoView = null;
        currentBitmap = null;
        scale = 1f;
        lastPanX = 0f;
        lastPanY = 0f;
        matrix.reset();
        baseMatrix.reset();

        titleView.setText((index + 1) + "/" + MediaItem.current.size() + "  •  " + m.name);
        String date = new SimpleDateFormat("MMM d, yyyy  •  h:mm a", Locale.US)
                .format(new Date(m.dateModified * 1000));
        String dims = (m.width > 0 && m.height > 0) ? "    " + m.width + " × " + m.height : "";
        metaView.setText(date + dims);
        updateFav();
        currentFilter = "none";
        brightness = 0f;
        activeFilter = null;
        buildFilmstrip();

        if (sparkleBtn != null) {
            sparkleBtn.setType(IconView.PLAY);
            if (sparkleWrap != null)
                sparkleWrap.setVisibility(m.isVideo ? View.VISIBLE : View.GONE);
        }
        videoControls.setVisibility(m.isVideo ? View.VISIBLE : View.GONE);
        cinematicBtn.setVisibility(m.isVideo && chromeVisible ? View.VISIBLE : View.GONE);

        if (m.isVideo) {
            videoView = new VideoView(this);
            videoView.setVideoURI(m.uri);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            lp.gravity = Gravity.CENTER;
            stage.addView(videoView, lp);
            videoView.setOnPreparedListener(mp -> {
                player = mp;
                applySpeedMute();
                videoView.start();
                handler.post(tick);
            });
            videoView.setOnTouchListener((v, e) -> {
                gestures.onTouchEvent(e);
                return true;
            });
        } else {
            imageView = new ImageView(this);
            if (handoffDrawable != null) {
                // عرض الصورة المصغرة فوراً بدون ومضة سوداء إلى أن يكتمل loadFull
                imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
                imageView.setImageDrawable(handoffDrawable);
            } else {
                imageView.setScaleType(ImageView.ScaleType.MATRIX);
            }
            stage.addView(imageView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            imageView.setOnTouchListener((v, e) -> {
                scaler.onTouchEvent(e);
                gestures.onTouchEvent(e);
                return true;
            });
            loadFull(m, imageView);
        }

        View mv = activeMediaView();
        if (mv != null) {
            mv.animate().cancel();
            mv.setTranslationX(0f);
            mv.setTranslationY(0f);
            mv.setScaleX(1f);
            mv.setScaleY(1f);
            if (instantAfterSwipe) {
                mv.setAlpha(1f);
            } else {
                mv.setAlpha(0.85f);
                mv.animate().alpha(1f).setDuration(140).start();
            }
        }
    }

    private void loadFull(MediaItem m, ImageView iv) {
        new Thread(() -> {
            Bitmap bmp = null;
            try {
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                try (InputStream in = getContentResolver().openInputStream(m.uri)) {
                    BitmapFactory.decodeStream(in, null, bounds);
                }
                int sample = 1;
                while (bounds.outWidth / sample > 2400 || bounds.outHeight / sample > 2400) sample *= 2;
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = sample;
                try (InputStream in2 = getContentResolver().openInputStream(m.uri)) {
                    bmp = BitmapFactory.decodeStream(in2, null, opts);
                }
            } catch (Exception ignored) {}
            final Bitmap result = bmp;
            runOnUiThread(() -> {
                if (result == null || iv != imageView) return;
                currentBitmap = result;
                iv.setScaleType(ImageView.ScaleType.MATRIX);
                iv.setImageBitmap(result);
                if (activeFilter != null) iv.setColorFilter(activeFilter);
                fitCenter(iv, result);
                iv.post(() -> fitCenter(iv, result));
            });
        }).start();
    }

    private void fitCenter(ImageView iv, Bitmap bmp) {
        float vw = iv.getWidth(), vh = iv.getHeight();
        if (vw == 0 || vh == 0 || bmp == null) return;
        float s = Math.min(vw / bmp.getWidth(), vh / bmp.getHeight());
        baseMatrix.reset();
        baseMatrix.postScale(s, s);
        baseMatrix.postTranslate((vw - bmp.getWidth() * s) / 2f, (vh - bmp.getHeight() * s) / 2f);
        matrix.set(baseMatrix);
        scale = 1f;
        lastPanX = 0f;
        lastPanY = 0f;
        iv.setImageMatrix(matrix);
    }

    private void rotateImage() {
        if (imageView == null || currentBitmap == null) {
            Toast.makeText(this, "التدوير للصور فقط", Toast.LENGTH_SHORT).show();
            return;
        }
        Matrix r = new Matrix();
        r.postRotate(90);
        currentBitmap = Bitmap.createBitmap(currentBitmap, 0, 0,
                currentBitmap.getWidth(), currentBitmap.getHeight(), r, true);
        scale = 1f;
        imageView.setImageBitmap(currentBitmap);
        fitCenter(imageView, currentBitmap);
    }

    private void shareCurrent() {
        MediaItem m = current();
        if (m == null) return;
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType(m.isVideo ? "video/*" : "image/*");
        i.putExtra(Intent.EXTRA_STREAM, m.uri);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "مشاركة"));
    }

    private void moreMenu() {
        MediaItem m = current();
        if (m == null) return;
        LinearLayout panel = showSheet(m.name);
        sheetItem(panel, "التفاصيل", this::showInfo);
        if (!m.isVideo) sheetItem(panel, "تعيين كخلفية", this::setWallpaper);
        sheetItem(panel, "فتح باستخدام", this::openWith);
    }

    private void setWallpaper() {
        if (currentBitmap == null) return;
        new Thread(() -> {
            try {
                WallpaperManager.getInstance(this).setBitmap(currentBitmap);
                runOnUiThread(() -> Toast.makeText(this, "تم تعيين الخلفية", Toast.LENGTH_SHORT).show());
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "تعذر تعيين الخلفية", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void openWith() {
        MediaItem m = current();
        if (m == null) return;
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(m.uri, m.isVideo ? "video/*" : "image/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(i, "فتح باستخدام"));
        } catch (Exception e) {
            Toast.makeText(this, "ما فيه تطبيق ثاني يفتحه", Toast.LENGTH_SHORT).show();
        }
    }

    private void showInfo() {
        MediaItem m = current();
        if (m == null) return;
        String date = new SimpleDateFormat("d MMMM yyyy، h:mm a", new Locale("ar"))
                .format(new Date(m.dateModified * 1000));
        String size = m.size > 1024 * 1024
                ? String.format(Locale.US, "%.1f MB", m.size / 1048576.0)
                : (m.size / 1024) + " KB";
        LinearLayout panel = showSheet("التفاصيل");
        String[][] rows = {
                {"الاسم", m.name},
                {"الألبوم", m.bucket},
                {"التاريخ", date},
                {"الحجم", size},
                {"الأبعاد", m.width > 0 ? m.width + " × " + m.height : "—"},
        };
        for (String[] r : rows) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(dp(6), dp(10), dp(6), dp(10));
            TextView k = new TextView(this);
            k.setText(r[0]);
            k.setTextColor(0xFF9A9AA8);
            k.setTextSize(15);
            TextView val = new TextView(this);
            val.setText(r[1]);
            val.setTextColor(Color.WHITE);
            val.setTextSize(15);
            val.setGravity(Gravity.END);
            row.addView(k, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(val, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
            panel.addView(row);
        }
        if (m.isVideo) {
            TextView dur = new TextView(this);
            dur.setText("المدة: " + formatTime((int) m.duration));
            dur.setTextColor(Color.WHITE);
            dur.setTextSize(15);
            dur.setPadding(dp(6), dp(10), dp(6), dp(10));
            panel.addView(dur);
        }
    }

    private void trashCurrent() {
        MediaItem m = current();
        if (m == null) return;
        if (MediaOps.setTrashed(this, Collections.singletonList(m), true)) {
            afterTrash();
            return;
        }
        if (!MediaOps.canManage(this) && Build.VERSION.SDK_INT >= 31) {
            LinearLayout panel = showSheet("حذف بدون نافذة تأكيد");
            TextView msg = new TextView(this);
            msg.setText("فعّل صلاحية «إدارة الوسائط» لـ Gallary مرة وحدة، وبعدها الحذف يصير مباشرة بدون نافذة النظام كل مرة. ارجع بعد التفعيل واضغط حذف.");
            msg.setTextColor(0xFFB8B8C4);
            msg.setTextSize(15);
            msg.setPadding(0, 0, 0, dp(16));
            panel.addView(msg);
            sheetItem(panel, "تفعيل إدارة الوسائط", () -> {
                try {
                    startActivity(MediaOps.manageMediaIntent(this));
                } catch (Exception e) {
                    Toast.makeText(this, "تعذر فتح الإعدادات", Toast.LENGTH_SHORT).show();
                }
            });
            sheetItem(panel, "حذف مع نافذة النظام هالمرة", () -> trashCurrentSystem(m));
            return;
        }
        trashCurrentSystem(m);
    }

    private void trashCurrentSystem(MediaItem m) {
        if (Build.VERSION.SDK_INT >= 30) {
            PendingIntent pi = MediaStore.createTrashRequest(
                    getContentResolver(), Collections.singletonList(m.uri), true);
            try {
                startIntentSenderForResult(pi.getIntentSender(), 43, null, 0, 0, 0);
            } catch (Exception e) {
                Toast.makeText(this, "تعذر النقل للسلة", Toast.LENGTH_SHORT).show();
            }
        } else {
            getContentResolver().delete(m.uri, null, null);
            afterTrash();
        }
    }

    private void afterTrash() {
        Toast.makeText(this, "انتقلت لسلة المهملات", Toast.LENGTH_SHORT).show();
        if (index < MediaItem.current.size()) {
            MediaItem removed = MediaItem.current.remove(index);
            MediaItem.all.remove(removed);
        }
        if (MediaItem.current.isEmpty()) finish();
        else {
            if (index >= MediaItem.current.size()) index = MediaItem.current.size() - 1;
            show(false);
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 43 && res == RESULT_OK) afterTrash();
    }

    private float dragStartY = -1;
    private boolean draggingDown = false;

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (!cinematic && !isSettling && scale <= 1.05f && sheetOverlay.getVisibility() != View.VISIBLE) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pageDragStartX = e.getRawX();
                    pageDragStartY = e.getRawY();
                    dragStartY = e.getRawY();
                    draggingDown = false;
                    isPagingDrag = false;
                    currentDragX = 0f;
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    if (isPagingDrag) snapBackPaging();
                    draggingDown = false;
                    break;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - pageDragStartX;
                    float dy = e.getRawY() - pageDragStartY;

                    if (!isPagingDrag && !draggingDown) {
                        if (Math.abs(dx) > dp(14) && Math.abs(dx) > Math.abs(dy) * 1.25f) {
                            isPagingDrag = true;
                        } else if (dy > dp(85) && Math.abs(dy) > Math.abs(dx) * 1.4f) {
                            draggingDown = true;
                        }
                    }

                    if (isPagingDrag) {
                        updatePagingPositions(dx);
                        gestures.onTouchEvent(e);
                        return true;
                    }

                    if (draggingDown && stage != null) {
                        float downOffset = Math.max(0f, dy - dp(85));
                        stage.setTranslationY(downOffset);
                        float fade = Math.max(0.25f, 1f - downOffset / dp(420));
                        stage.setAlpha(fade);
                        return true;
                    }
                    break;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    if (isPagingDrag) {
                        gestures.onTouchEvent(e);
                        finishPagingGesture(0f);
                        dragStartY = -1f;
                        return true;
                    }
                    if (draggingDown && stage != null) {
                        float dy = e.getRawY() - dragStartY;
                        draggingDown = false;
                        dragStartY = -1f;
                        if (dy > dp(200)) {
                            isSettling = true;
                            stage.animate().translationY(dp(500)).alpha(0f)
                                    .setDuration(200).withEndAction(this::finish).start();
                        } else {
                            stage.animate().translationY(0f).alpha(1f).setDuration(200)
                                    .setInterpolator(new DecelerateInterpolator()).start();
                        }
                        return true;
                    }
                    dragStartY = -1f;
                    isPagingDrag = false;
                    break;
                }
            }
        }
        return super.dispatchTouchEvent(e);
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    @Override
    public void onBackPressed() {
        if (sheetOverlay != null && sheetOverlay.getVisibility() == View.VISIBLE)
            sheetOverlay.setVisibility(View.GONE);
        else if (cinematic) exitCinematic();
        else super.onBackPressed();
    }

    private TextView cineButton(String symbol) {
        TextView t = new TextView(this);
        t.setText(symbol);
        t.setTextColor(Color.WHITE);
        t.setTextSize(15);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12), dp(8), dp(12), dp(8));
        return t;
    }

    private FrameLayout buildCinematic() {
        FrameLayout overlay = new FrameLayout(this);
        overlay.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(14), dp(10), dp(14), dp(6));
        TextView back = cineButton("←");
        back.setTextSize(20);
        back.setOnClickListener(v -> {
            if (!locked) exitCinematic();
        });
        cineTitle = new TextView(this);
        cineTitle.setTextColor(0xFFDDDDDD);
        cineTitle.setTextSize(13);
        cineTitle.setSingleLine(true);
        cineTitle.setGravity(Gravity.CENTER);
        cineMute = cineButton("كتم");
        cineMute.setOnClickListener(v -> {
            if (locked) return;
            muted = !muted;
            applySpeedMute();
            cineMute.setText(muted ? "الصوت" : "كتم");
        });
        cineSpeed = cineButton("1×");
        cineSpeed.setOnClickListener(v -> {
            if (locked) return;
            speed = speed >= 2f ? 0.5f : speed + 0.5f;
            cineSpeed.setText(speed + "×");
            applySpeedMute();
        });
        top.addView(back);
        top.addView(cineTitle, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(cineSpeed);
        top.addView(cineMute);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.gravity = Gravity.TOP;
        overlay.addView(top, tp);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(dp(18), dp(6), dp(18), dp(14));
        cineSeek = new SeekBar(this);
        cineSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (fromUser && videoView != null && !locked) videoView.seekTo(p);
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {}
        });
        bottom.addView(cineSeek);
        cineTime = new TextView(this);
        cineTime.setTextColor(Color.WHITE);
        cineTime.setTextSize(13);
        cineTime.setTextDirection(View.TEXT_DIRECTION_LTR);
        bottom.addView(cineTime);

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        GradientDrawable barBg = new GradientDrawable();
        barBg.setColor(0x55000000);
        barBg.setCornerRadius(dp(18));
        controls.setBackground(barBg);
        controls.setPadding(dp(10), dp(4), dp(10), dp(4));
        TextView lock = cineButton("قفل");
        lock.setOnClickListener(v -> {
            locked = !locked;
            lock.setText(locked ? "مقفل" : "قفل");
            Toast.makeText(this, locked ? "تم قفل الشاشة" : "تم فتح القفل",
                    Toast.LENGTH_SHORT).show();
        });
        TextView back10 = cineButton("↺10");
        back10.setOnClickListener(v -> {
            if (!locked && videoView != null)
                videoView.seekTo(Math.max(0, videoView.getCurrentPosition() - 10000));
        });
        TextView prev = cineButton("‹‹");
        prev.setOnClickListener(v -> {
            if (!locked) {
                exitCinematic();
                move(-1);
            }
        });
        cinePlay = cineButton("❚❚");
        cinePlay.setTextSize(20);
        cinePlay.setOnClickListener(v -> {
            if (locked || videoView == null) return;
            if (videoView.isPlaying()) videoView.pause();
            else videoView.start();
        });
        TextView next = cineButton("››");
        next.setOnClickListener(v -> {
            if (!locked) {
                exitCinematic();
                move(1);
            }
        });
        TextView fwd10 = cineButton("10↻");
        fwd10.setOnClickListener(v -> {
            if (!locked && videoView != null)
                videoView.seekTo(videoView.getCurrentPosition() + 10000);
        });
        TextView exit = cineButton("خروج");
        exit.setOnClickListener(v -> {
            if (!locked) exitCinematic();
        });
        for (TextView t : new TextView[]{lock, back10, prev, cinePlay, next, fwd10, exit})
            controls.addView(t, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.setMargins(dp(60), dp(8), dp(60), 0);
        bottom.addView(controls, cp);

        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.gravity = Gravity.BOTTOM;
        overlay.addView(bottom, bp);
        return overlay;
    }

    private void applySpeedMute() {
        if (player == null) return;
        try {
            player.setPlaybackParams(player.getPlaybackParams().setSpeed(speed));
            player.setVolume(muted ? 0f : 1f, muted ? 0f : 1f);
        } catch (Exception ignored) {}
    }

    private void enterCinematic() {
        cinematic = true;
        locked = false;
        MediaItem m = current();
        if (m != null) cineTitle.setText(m.name);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        topBar.setVisibility(View.GONE);
        bottomWrap.setVisibility(View.GONE);
        cinematicBtn.setVisibility(View.GONE);
        cinematicOverlay.setVisibility(View.VISIBLE);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    private void exitCinematic() {
        cinematic = false;
        locked = false;
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        cinematicOverlay.setVisibility(View.GONE);
        chromeVisible = true;
        topBar.setVisibility(View.VISIBLE);
        bottomWrap.setVisibility(View.VISIBLE);
        cinematicBtn.setVisibility(View.VISIBLE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
        handler.removeCallbacks(slideTick);
        handler.removeCallbacks(filmFadeRunnable);
        if (isPagingDrag) snapBackPaging();
        if (videoView != null && videoView.isPlaying()) videoView.pause();
    }
}
