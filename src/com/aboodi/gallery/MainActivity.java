package com.aboodi.gallery;

import android.Manifest;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.ContentUris;
import android.content.Intent;
import android.content.IntentSender;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ScaleGestureDetector;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {
    public static int BG, CARD, TEXT, MUTED;
    public static final int ACCENT = 0xFF5B8DEF;

    private TextView titleView, subtitleView;
    private FrameLayout content, sheetOverlay, settingsOverlay;
    private ListView mediaList;
    private GridView albumGrid;
    private ScrollView collectionsScroll;
    private LinearLayout searchBox, selectionBar;
    private EditText searchInput;
    private TextView selectionCount;
    private LinearLayout[] tabViews = new LinearLayout[4];

    private int tab = 0; // 0 pictures, 1 albums, 2 collections, 4 search, 5 trash, 6 filtered
    private String openAlbum = null;
    private String filterTitle = null;
    private List<MediaItem> shown = new ArrayList<>();
    private List<MediaItem> trashed = new ArrayList<>();
    private List<Map.Entry<String, List<MediaItem>>> albums = new ArrayList<>();
    private final Set<Long> selected = new HashSet<>();
    private boolean selecting = false;
    private final Set<String> selectedAlbums = new HashSet<>();
    private boolean albumSelecting = false;
    private AlbumAdapter albumAdapter;
    private long lastBackAt = 0;
    private long lastTabAt = 0;
    private int dragAlbumPos = -1;
    private long dragHoverAt = 0;
    private int dragHoverPos = -1;
    private ImageView dragView;
    private String searchCategory = "الكل";
    private LinearLayout albumBar;
    private TextView albumBarCount;

    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
    private SharedPreferences prefs() { return getSharedPreferences("gallery", MODE_PRIVATE); }
    private int[] accentPair() {
        switch (prefs().getInt("accent", 0)) {
            case 1: return new int[]{0xFFEC4899, 0xFFF97316};
            case 2: return new int[]{0xFF10B981, 0xFF06B6D4};
            case 3: return new int[]{0xFFF59E0B, 0xFFEF4444};
            default: return new int[]{0xFF5B8DEF, 0xFF8B5CF6};
        }
    }
    private int photoCols() { return prefs().getInt("photoCols", 4); }
    private int albumCols() { return prefs().getInt("albumCols", 3); }
    private Set<String> hiddenBuckets() {
        return new HashSet<>(prefs().getStringSet("hiddenBuckets", new HashSet<>()));
    }
    private void setBucketHidden(String bucket, boolean hide) {
        Set<String> h = hiddenBuckets();
        if (hide) h.add(bucket); else h.remove(bucket);
        prefs().edit().putStringSet("hiddenBuckets", h).apply();
    }

    public static void applyTheme(Activity a) {
        boolean light = a.getSharedPreferences("gallery", MODE_PRIVATE).getBoolean("light", true);
        BG = light ? 0xFFFAFAFC : 0xFF0B0B0F;
        CARD = light ? 0xFFF0F0F4 : 0xFF1A1A22;
        TEXT = light ? 0xFF111116 : Color.WHITE;
        MUTED = light ? 0xFF7A7A86 : 0xFF9A9AA8;
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        applyTheme(this);
        buildUi();
        if (getSharedPreferences("gallery", MODE_PRIVATE).getBoolean("appLock", false)
                && Build.VERSION.SDK_INT >= 30) {
            subtitleView.setText("Gallary مقفل · تحقق للفتح");
            try {
                android.hardware.biometrics.BiometricPrompt prompt =
                        new android.hardware.biometrics.BiometricPrompt.Builder(this)
                                .setTitle("Gallary مقفل")
                                .setSubtitle("تحقق بالبصمة أو رمز الجهاز")
                                .setAllowedAuthenticators(
                                        android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
                                                | android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                                .build();
                prompt.authenticate(new android.os.CancellationSignal(), getMainExecutor(),
                        new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                            @Override public void onAuthenticationSucceeded(
                                    android.hardware.biometrics.BiometricPrompt.AuthenticationResult r) {
                                if (hasPermission()) loadMedia();
                            }
                            @Override public void onAuthenticationError(int code, CharSequence msg) {
                                finish();
                            }
                        });
            } catch (Exception e) {
                if (hasPermission()) loadMedia();
            }
        } else if (hasPermission()) loadMedia();
        else requestPermissions(neededPermissions(), 1);
    }

    @Override protected void onResume() {
        super.onResume();
        if (hasPermission() && !MediaItem.all.isEmpty()) loadMedia();
    }

    private String[] neededPermissions() {
        if (Build.VERSION.SDK_INT >= 33)
            return new String[]{Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO};
        return new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
    }

    private boolean hasPermission() {
        for (String p : neededPermissions())
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
        return true;
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (hasPermission()) loadMedia();
        else subtitleView.setText("نحتاج صلاحية الصور عشان نعرض صورك");
    }

    private GradientDrawable rounded(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private void roundClip(ImageView iv, float radius) {
        iv.setClipToOutline(true);
        iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(radius));
            }
        });
    }

    private void buildUi() {
        FrameLayout shell = new FrameLayout(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        boolean uiLight = prefs().getBoolean("light", true);
        GradientDrawable rootBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                uiLight ? new int[]{0xFFFAFAFC, 0xFFF0F1FA}
                        : new int[]{0xFF0B0B10, 0xFF151522, 0xFF0B0B10});
        shell.setBackground(rootBg);
        // ambient accent glows behind the header (v45 modern pass)
        int[] glowPair = accentPair();
        for (int gi = 0; gi < 2; gi++) {
            View glow = new View(this);
            int base = glowPair[gi];
            int tinted = (uiLight ? 0x30000000 : 0x42000000) | (base & 0x00FFFFFF);
            GradientDrawable gd = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{tinted, 0x00000000});
            gd.setShape(GradientDrawable.OVAL);
            gd.setGradientType(GradientDrawable.RADIAL_GRADIENT);
            gd.setGradientRadius(dp(190));
            glow.setBackground(gd);
            FrameLayout.LayoutParams gp = new FrameLayout.LayoutParams(dp(340), dp(340));
            gp.gravity = Gravity.TOP | (gi == 0 ? Gravity.START : Gravity.END);
            gp.setMargins(gi == 0 ? -dp(120) : 0, -dp(170), gi == 0 ? 0 : -dp(120), 0);
            shell.addView(glow, gp);
        }
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20), dp(16), dp(20), dp(8));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titleView = new TextView(this);
        titleView.setText("الصور");
        titleView.setTextColor(TEXT);
        titleView.setTextSize(30);
        titleView.setLetterSpacing(-0.015f);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        subtitleView = new TextView(this);
        subtitleView.setText("جاري تحميل صورك…");
        subtitleView.setTextColor(MUTED);
        subtitleView.setTextSize(12);
        subtitleView.setAlpha(0.88f);
        titles.addView(titleView);
        titles.addView(subtitleView);
        header.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        for (int[] cfg : new int[][]{{IconView.SEARCH, 4}, {IconView.MORE, 99}}) {
            FrameLayout circle = new FrameLayout(this);
            GradientDrawable cbg = new GradientDrawable();
            cbg.setShape(GradientDrawable.OVAL);
            cbg.setColor(uiLight ? 0xB8FFFFFF : 0x8C23232E);
            cbg.setStroke(dp(1), uiLight ? 0xFFE2E2EA : 0x2EFFFFFF);
            circle.setBackground(cbg);
            circle.setElevation(dp(4));
            IconView ic = new IconView(this, cfg[0], TEXT);
            FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(19), dp(19));
            ip.gravity = Gravity.CENTER;
            circle.addView(ic, ip);
            Anim.press(circle);
            final int dest = cfg[1];
            circle.setOnClickListener(v -> {
                if (dest == 99) openOptionsSheet(); else selectTab(dest);
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(42), dp(42));
            clp.setMargins(dp(4), 0, dp(4), 0);
            header.addView(circle, clp);
        }
        root.addView(header);

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        mediaList = new ListView(this);
        mediaList.setDivider(null);
        mediaList.setDividerHeight(0);
        mediaList.setPadding(0, 0, 0, dp(110));
        mediaList.setClipToPadding(false);
        mediaList.setFastScrollEnabled(false);
        mediaList.setVerticalScrollBarEnabled(true);
        albumGrid = new GridView(this);
        albumGrid.setNumColumns(albumCols());
        albumGrid.setHorizontalSpacing(dp(6));
        albumGrid.setVerticalSpacing(dp(12));
        albumGrid.setPadding(dp(16), dp(10), dp(16), dp(110));
        albumGrid.setClipToPadding(false);
        albumGrid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        albumGrid.setVisibility(View.GONE);
        ScaleGestureDetector pinchPhotos = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override public void onScaleEnd(ScaleGestureDetector d) {
                        int cols = photoCols();
                        if (d.getScaleFactor() > 1.15f && cols > 3) cols--;
                        else if (d.getScaleFactor() < 0.87f && cols < 5) cols++;
                        else return;
                        prefs().edit().putInt("photoCols", cols).apply();
                        Toast.makeText(MainActivity.this, cols + " أعمدة", Toast.LENGTH_SHORT).show();
                        refresh();
                    }
                });
        mediaList.setOnTouchListener((v, e) -> { pinchPhotos.onTouchEvent(e); return false; });
        ScaleGestureDetector pinchAlbums = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override public void onScaleEnd(ScaleGestureDetector d) {
                        int cols = albumCols();
                        if (d.getScaleFactor() > 1.15f && cols > 2) cols--;
                        else if (d.getScaleFactor() < 0.87f && cols < 4) cols++;
                        else return;
                        prefs().edit().putInt("albumCols", cols).apply();
                        Toast.makeText(MainActivity.this, cols + " أعمدة", Toast.LENGTH_SHORT).show();
                        refresh();
                    }
                });
        albumGrid.setOnTouchListener((v, e) -> { pinchAlbums.onTouchEvent(e); return false; });
        collectionsScroll = new ScrollView(this);
        collectionsScroll.setVisibility(View.GONE);

        searchBox = new LinearLayout(this);
        searchBox.setOrientation(LinearLayout.VERTICAL);
        searchBox.setVisibility(View.GONE);
        searchInput = new EditText(this);
        searchInput.setHint("ابحث باسم الصورة أو الألبوم…");
        searchInput.setHintTextColor(MUTED);
        searchInput.setTextColor(TEXT);
        GradientDrawable searchBg = rounded(prefs().getBoolean("light", true) ? 0xB8FFFFFF : 0x8C23232E, 26);
        searchBg.setStroke(dp(1), prefs().getBoolean("light", true) ? 0xFFE2E2EA : 0x2EFFFFFF);
        searchInput.setBackground(searchBg);
        searchInput.setPadding(dp(18), dp(13), dp(18), dp(13));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.setMargins(dp(16), dp(6), dp(16), dp(8));
        searchBox.addView(searchInput, sp);
        LinearLayout catRow = new LinearLayout(this);
        catRow.setOrientation(LinearLayout.HORIZONTAL);
        catRow.setPadding(dp(16), 0, dp(16), dp(8));
        for (String cat : new String[]{"الكل", "لقطات", "فيديوهات", "كاميرا", "مفضلة"}) {
            TextView chip = new TextView(this);
            chip.setText(cat);
            chip.setTextSize(13);
            chip.setTextColor(Color.WHITE);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(16), dp(8), dp(16), dp(8));
            GradientDrawable cbg = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    accentPair());
            cbg.setCornerRadius(dp(20));
            chip.setBackground(cbg);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.setMargins(dp(4), 0, dp(4), 0);
            Anim.press(chip);
            chip.setOnClickListener(v -> {
                searchCategory = cat;
                applySearch(searchInput.getText().toString());
            });
            catRow.addView(chip, clp);
        }
        HorizontalScrollView catHsv = new HorizontalScrollView(this);
        catHsv.setHorizontalScrollBarEnabled(false);
        catHsv.addView(catRow);
        searchBox.addView(catHsv);
        searchInput.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { applySearch(s.toString()); }
            public void afterTextChanged(Editable s) {}
        });

        content.addView(mediaList);
        content.addView(albumGrid);
        content.addView(collectionsScroll);
        content.addView(searchBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        selectionBar = buildSelectionBar();
        selectionBar.setVisibility(View.GONE);
        root.addView(selectionBar);
        albumBar = buildAlbumBar();
        albumBar.setVisibility(View.GONE);
        root.addView(albumBar);
        shell.addView(root);

        // floating pill navigation
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER);
        nav.setPadding(dp(10), dp(7), dp(10), dp(7));
        GradientDrawable navBg = new GradientDrawable();
        navBg.setColor(BG);
        navBg.setCornerRadius(0);
        navBg.setStroke(dp(1), prefs().getBoolean("light", true) ? 0xFFE7E7ED : 0xFF292934);
        nav.setBackground(navBg);
        nav.setElevation(dp(10));
        nav.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int[] icons = {IconView.IMAGE, IconView.ALBUMS, IconView.TAG, IconView.MENU};
        String[] labels = {"الصور", "الألبومات", "المجموعات", "القائمة"};
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout t = new LinearLayout(this);
            t.setOrientation(LinearLayout.VERTICAL);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(8), dp(5), dp(8), dp(5));
            IconView icon = new IconView(this, icons[i], TEXT);
            TextView label = new TextView(this);
            label.setText(labels[i]);
            label.setTextSize(11);
            label.setGravity(Gravity.CENTER);
            label.setTextColor(TEXT);
            t.addView(icon, new LinearLayout.LayoutParams(dp(26), dp(26)));
            t.addView(label);
            t.setOnClickListener(v -> {
                long now = System.currentTimeMillis();
                if (now - lastTabAt < 350) return;
                lastTabAt = now;
                if (idx == 3) openMenuSheet();
                else selectTab(idx);
            });
            Anim.press(t);
            tabViews[i] = t;
            nav.addView(t, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.gravity = Gravity.BOTTOM;
        shell.addView(nav, np);

        sheetOverlay = new FrameLayout(this);
        sheetOverlay.setVisibility(View.GONE);
        sheetOverlay.setElevation(dp(30));
        shell.addView(sheetOverlay);
        settingsOverlay = new FrameLayout(this);
        settingsOverlay.setVisibility(View.GONE);
        settingsOverlay.setElevation(dp(30));
        shell.addView(settingsOverlay);
        setContentView(shell);
        updateTabs();
    }

    private TextView headerIcon(String symbol) {
        TextView t = new TextView(this);
        t.setText(symbol);
        t.setTextColor(TEXT);
        t.setTextSize(24);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), dp(6), dp(10), dp(6));
        return t;
    }

    private LinearLayout buildAlbumBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE61C1C24);
        bg.setCornerRadius(dp(28));
        bg.setStroke(dp(1), 0x33FFFFFF);
        bar.setBackground(bg);
        bar.setPadding(dp(14), dp(8), dp(14), dp(8));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.setMargins(dp(16), dp(6), dp(16), dp(96));
        bar.setLayoutParams(blp);
        albumBarCount = new TextView(this);
        albumBarCount.setTextColor(Color.WHITE);
        albumBarCount.setTypeface(Typeface.DEFAULT_BOLD);
        albumBarCount.setTextSize(13);
        albumBarCount.setSingleLine(true);
        bar.addView(albumBarCount, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        String[] labels = {"الكل", "تثبيت", "مجلد", "إخفاء", "حذف", "إلغاء"};
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView b = new TextView(this);
            b.setText(labels[i]);
            b.setTextColor(Color.WHITE);
            b.setTextSize(13);
            b.setSingleLine(true);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(10), dp(8), dp(10), dp(8));
            GradientDrawable pill = new GradientDrawable();
            pill.setColor(0x33FFFFFF);
            pill.setCornerRadius(dp(20));
            pill.setStroke(dp(1), 0x59FFFFFF);
            b.setBackground(pill);
            Anim.press(b);
            b.setOnClickListener(v -> {
                if (idx == 0) {
                    if (selectedAlbums.size() == albums.size()) selectedAlbums.clear();
                    else for (Map.Entry<String, List<MediaItem>> e : albums) selectedAlbums.add(e.getKey());
                    if (selectedAlbums.isEmpty()) albumSelecting = false;
                    updateAlbumSelectionUi();
                } else if (idx == 4) {
                    trashSelectedAlbums();
                } else if (idx == 1) {
                    Set<String> pinned = new HashSet<>(prefs().getStringSet("pinnedAlbums", new HashSet<>()));
                    pinned.addAll(selectedAlbums);
                    prefs().edit().putStringSet("pinnedAlbums", pinned).apply();
                    Toast.makeText(this, "تم تثبيت " + selectedAlbums.size() + " ألبوم بالأعلى", Toast.LENGTH_SHORT).show();
                    selectedAlbums.clear(); albumSelecting = false; refresh();
                } else if (idx == 2) {
                    if (selectedAlbums.size() < 2) {
                        Toast.makeText(this, "حدد ألبومين على الأقل لعمل مجلد", Toast.LENGTH_SHORT).show();
                    } else {
                        java.util.List<String> sel = new ArrayList<>(selectedAlbums);
                        String name = "مجلد " + sel.get(0);
                        Set<String> folders = new HashSet<>(prefs().getStringSet("customFolders", new HashSet<>()));
                        folders.add(name + "|" + String.join("|", sel));
                        prefs().edit().putStringSet("customFolders", folders).apply();
                        Toast.makeText(this, "تم إنشاء " + name, Toast.LENGTH_LONG).show();
                        selectedAlbums.clear(); albumSelecting = false; refresh();
                    }
                } else if (idx == 3) {
                    int n = selectedAlbums.size();
                    for (String bucket : new HashSet<>(selectedAlbums)) setBucketHidden(bucket, true);
                    selectedAlbums.clear();
                    albumSelecting = false;
                    Toast.makeText(this, "تم إخفاء " + n + " ألبوم", Toast.LENGTH_SHORT).show();
                    refresh();
                } else {
                    selectedAlbums.clear();
                    albumSelecting = false;
                    refresh();
                }
            });
            LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            btnLp.setMargins(dp(3), 0, dp(3), 0);
            bar.addView(b, btnLp);
        }
        return bar;
    }

    private LinearLayout buildSelectionBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable sbg = new GradientDrawable();
        sbg.setColor(0xE61C1C24);
        sbg.setCornerRadius(dp(28));
        sbg.setStroke(dp(1), 0x33FFFFFF);
        bar.setBackground(sbg);
        bar.setPadding(dp(14), dp(8), dp(14), dp(8));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.setMargins(dp(16), dp(6), dp(16), dp(96));
        bar.setLayoutParams(slp);
        selectionCount = new TextView(this);
        selectionCount.setTextColor(Color.WHITE);
        selectionCount.setTypeface(Typeface.DEFAULT_BOLD);
        selectionCount.setTextSize(13);
        selectionCount.setSingleLine(true);
        String[] labels = {"حذف", "مشاركة", "الكل", "\u22ee"};
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView b = new TextView(this);
            b.setText(labels[i]);
            b.setTextColor(Color.WHITE);
            b.setTextSize(13);
            b.setSingleLine(true);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(10), dp(8), dp(10), dp(8));
            GradientDrawable pill = new GradientDrawable();
            pill.setColor(0x33FFFFFF);
            pill.setCornerRadius(dp(20));
            pill.setStroke(dp(1), 0x59FFFFFF);
            b.setBackground(pill);
            Anim.press(b);
            b.setOnClickListener(v -> {
                if (idx == 0 && tab == 5) {
                    List<MediaItem> items = selectedItems();
                    LinearLayout panel = showSheet("حذف نهائي؟");
                    addSheetRow(panel, "حذف " + items.size() + " عنصر نهائيًا · ما يرجع",
                            () -> bulkTrash(items, false));
                    addSheetRow(panel, "إلغاء", () -> {});
                }
                else if (idx == 0) trashSelected();
                else if (idx == 1 && tab == 5) bulkTrash(selectedItems(), true);
                else if (idx == 1) shareSelected();
                else if (idx == 2) {
                    if (selected.size() == shown.size()) selected.clear();
                    else for (MediaItem m : shown) selected.add(m.id);
                    if (selected.isEmpty()) selecting = false;
                    refresh();
                }
                else {
                    LinearLayout panel = showSheet("خيارات التحديد");
                    addSheetRow(panel, "عكس التحديد", () -> {
                        Set<Long> inv = new HashSet<>();
                        for (MediaItem m : shown) if (!selected.contains(m.id)) inv.add(m.id);
                        selected.clear(); selected.addAll(inv);
                        selecting = !selected.isEmpty();
                        refresh();
                    });
                    addSheetRow(panel, "إضافة المحدد للمفضلة", () -> {
                        Set<String> raw = new HashSet<>(prefs().getStringSet("favorites", new HashSet<>()));
                        for (Long id : selected) raw.add(String.valueOf(id));
                        prefs().edit().putStringSet("favorites", raw).apply();
                        Toast.makeText(this, "أُضيف " + selected.size() + " للمفضلة", Toast.LENGTH_SHORT).show();
                        clearSelection(); refresh();
                    });
                    addSheetRow(panel, "كولاج", this::makeCollage);
                    addSheetRow(panel, "عرض شرائح", () -> {
                        MediaItem.current = selectedItems();
                        Intent slideIntent = new Intent(this, ViewerActivity.class);
                        slideIntent.putExtra("index", 0);
                        slideIntent.putExtra("slideshow", true);
                        startActivity(slideIntent);
                    });
                    addSheetRow(panel, "إلغاء التحديد", () -> { clearSelection(); refresh(); });
                }
            });
            LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            btnLp.setMargins(dp(3), 0, dp(3), 0);
            bar.addView(b, btnLp);
        }
        selectionCount.setGravity(Gravity.CENTER);
        selectionCount.setPadding(dp(8), 0, dp(8), 0);
        bar.addView(selectionCount, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return bar;
    }

    // ---------- bottom sheet (replaces popups) ----------
    private LinearLayout showSheet(String title) {
        sheetOverlay.removeAllViews();
        sheetOverlay.setBackgroundColor(0x66000000);
        sheetOverlay.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sheetOverlay.setOnClickListener(v -> closeSheet());
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        boolean sheetLight = prefs().getBoolean("light", true);
        bg.setColor(sheetLight ? 0xD9FAFAFC : 0xD9161620);
        bg.setStroke(dp(1), sheetLight ? 0x80FFFFFF : 0x2EFFFFFF);
        bg.setCornerRadii(new float[]{dp(28), dp(28), dp(28), dp(28), 0, 0, 0, 0});
        panel.setBackground(bg);
        panel.setPadding(dp(22), dp(14), dp(22), dp(36));
        panel.setOnClickListener(v -> {});
        View handle = new View(this);
        handle.setBackground(rounded(MUTED, 3));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(dp(44), dp(5));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        hp.setMargins(0, 0, 0, dp(16));
        panel.addView(handle, hp);
        if (title != null) {
            TextView t = new TextView(this);
            t.setText(title);
            t.setTextColor(TEXT);
            t.setTextSize(19);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setPadding(0, 0, 0, dp(14));
            panel.addView(t);
        }
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.gravity = Gravity.BOTTOM;
        sheetOverlay.addView(panel, pp);
        sheetOverlay.setAlpha(0f);
        sheetOverlay.setVisibility(View.VISIBLE);
        sheetOverlay.animate().alpha(1f).setDuration(180).start();
        panel.setTranslationY(dp(400));
        panel.animate().translationY(0).setDuration(340).setInterpolator(new android.view.animation.OvershootInterpolator(0.7f)).start();
        return panel;
    }

    private void closeSheet() {
        if (sheetOverlay == null || sheetOverlay.getVisibility() != View.VISIBLE) return;
        View panel = sheetOverlay.getChildCount() > 0 ? sheetOverlay.getChildAt(0) : null;
        if (panel == null) { sheetOverlay.setVisibility(View.GONE); return; }
        panel.animate().cancel();
        panel.animate().translationY(dp(360)).alpha(0f).setDuration(190)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(() -> {
                    sheetOverlay.setVisibility(View.GONE);
                    sheetOverlay.setAlpha(1f);
                    panel.setAlpha(1f);
                    panel.setTranslationY(0f);
                }).start();
    }

    private void sheetItem(LinearLayout panel, int icon, String label, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(13), dp(16), dp(13));
        row.setBackground(rounded(CARD, 16));
        row.addView(new IconView(this, icon, TEXT),
                new LinearLayout.LayoutParams(dp(26), dp(26)));
        TextView t = new TextView(this);
        t.setText("   " + label);
        t.setTextColor(TEXT);
        t.setTextSize(17);
        row.addView(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(10));
        row.setOnClickListener(v -> { closeSheet(); action.run(); });
        panel.addView(row, lp);
    }

    private void addSheetRow(LinearLayout panel, String label, Runnable action) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(TEXT);
        t.setTextSize(16);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(58));
        t.setPadding(dp(18), dp(14), dp(18), dp(14));
        if (label.contains("نهائي")) {
            GradientDrawable danger = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xFF7F1D1D, 0xFFDC2626});
            danger.setCornerRadius(dp(18));
            t.setBackground(danger);
            t.setTextColor(Color.WHITE);
            t.setTypeface(Typeface.DEFAULT_BOLD);
        } else if (label.contains("سلة المهملات")) {
            GradientDrawable grad = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT, accentPair());
            grad.setCornerRadius(dp(18));
            t.setBackground(grad);
            t.setTextColor(Color.WHITE);
            t.setTypeface(Typeface.DEFAULT_BOLD);
        } else {
            t.setBackground(rounded(CARD, 18));
        }
        Anim.press(t);
        t.setOnClickListener(v -> { closeSheet(); action.run(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(8));
        panel.addView(t, lp);
    }

    private void updateAlbumSelectionUi() {
        titleView.setText(albumSelecting ? "تحديد الألبومات" : "كل الألبومات");
        subtitleView.setText(albumSelecting
                ? selectedAlbums.size() + " محدد · اضغط ألبومًا لتحديده"
                : albums.size() + " ألبوم · ضغطة مطولة للتحديد");
        albumBar.setVisibility(albumSelecting && tab == 1 ? View.VISIBLE : View.GONE);
        albumBarCount.setText(selectedAlbums.size() + " ألبوم محدد");
        if (albumAdapter != null) albumAdapter.notifyDataSetChanged();
    }

    private void trashSelectedAlbums() {
        List<MediaItem> items = new ArrayList<>();
        for (Map.Entry<String, List<MediaItem>> e : albums)
            if (selectedAlbums.contains(e.getKey())) items.addAll(e.getValue());
        if (items.isEmpty()) return;
        LinearLayout panel = showSheet("نقل " + items.size() + " عنصر إلى السلة؟");
        addSheetRow(panel, "حذف نهائي · ما يرجع", () -> {
            int ok = 0;
            for (MediaItem m : items) if (MediaOps.deleteForever(this, m)) ok++;
            Toast.makeText(this, "تم حذف " + ok + " عنصر نهائيًا", Toast.LENGTH_LONG).show();
            selectedAlbums.clear();
            albumSelecting = false;
            loadMedia();
        });
        addSheetRow(panel, "نقل إلى سلة المهملات", () -> {
            boolean ok = MediaOps.setTrashed(this, items, true);
            Toast.makeText(this, ok ? "تم نقل " + items.size() + " عنصر إلى السلة"
                    : "تعذر النقل، جرّب من داخل الألبوم", Toast.LENGTH_LONG).show();
            selectedAlbums.clear();
            albumSelecting = false;
            loadMedia();
        });
        addSheetRow(panel, "إلغاء", () -> {});
    }

    private void createAlbumFolder(String a, String b) {
        String name = "مجلد " + a;
        Set<String> folders = new HashSet<>(
                prefs().getStringSet("customFolders", new HashSet<>()));
        folders.add(name + "|" + a + "|" + b);
        prefs().edit().putStringSet("customFolders", folders).apply();
        Toast.makeText(this, "تم إنشاء " + name + " ويظهر بالمجلدات الذكية",
                Toast.LENGTH_LONG).show();
        saveAlbumOrder();
    }

    private void openSmartFolders() {
        Map<String, List<MediaItem>> folders = new LinkedHashMap<>();
        for (Map.Entry<String, List<MediaItem>> e : albums) {
            String b = e.getKey();
            String folder;
            if (b.toLowerCase(Locale.ROOT).startsWith("whatsapp")) folder = "واتساب";
            else if (b.toLowerCase(Locale.ROOT).startsWith("insta")) folder = "انستقرام";
            else if (b.toLowerCase(Locale.ROOT).startsWith("snaptube")) folder = "SnapTube";
            else if (b.equalsIgnoreCase("Camera")) folder = "الكاميرا";
            else if (b.toLowerCase(Locale.ROOT).contains("screenshot")) folder = "لقطات الشاشة";
            else if (b.equalsIgnoreCase("TikTok") || b.equalsIgnoreCase("X")) folder = "سوشال ميديا";
            else folder = "أخرى";
            folders.computeIfAbsent(folder, k -> new ArrayList<>()).addAll(e.getValue());
        }
        for (String f : prefs().getStringSet("customFolders", new HashSet<>())) {
            String[] parts = f.split("\\|");
            if (parts.length == 3) {
                List<MediaItem> items = new ArrayList<>();
                for (Map.Entry<String, List<MediaItem>> e : albums)
                    if (e.getKey().equals(parts[1]) || e.getKey().equals(parts[2]))
                        items.addAll(e.getValue());
                folders.put(parts[0], items);
            }
        }
        LinearLayout panel = showSheet("مجلدات ذكية");
        for (Map.Entry<String, List<MediaItem>> e : folders.entrySet()) {
            final List<MediaItem> items = e.getValue();
            addSheetRow(panel, e.getKey() + " · " + items.size() + " عنصر",
                    () -> openFilter(e.getKey(), items));
        }
    }

    private void bulkTrash(List<MediaItem> items, boolean restore) {
        if (items.isEmpty()) {
            Toast.makeText(this, "ما فيه عناصر محددة", Toast.LENGTH_SHORT).show();
            return;
        }
        if (restore) {
            if (MediaOps.setTrashed(this, items, false)) {
                Toast.makeText(this, "تمت استعادة " + items.size() + " عنصر",
                        Toast.LENGTH_SHORT).show();
                loadMedia(); openTrash(); return;
            }
        } else {
            int done = 0;
            for (MediaItem m : items) if (MediaOps.deleteForever(this, m)) done++;
            if (done == items.size()) {
                Toast.makeText(this, "تم حذف " + done + " عنصر نهائيًا",
                        Toast.LENGTH_SHORT).show();
                loadMedia(); openTrash(); return;
            }
        }
        if (Build.VERSION.SDK_INT >= 30) {
            List<android.net.Uri> uris = new ArrayList<>();
            for (MediaItem m : items) uris.add(m.uri);
            PendingIntent pi = restore
                    ? MediaStore.createTrashRequest(getContentResolver(), uris, false)
                    : MediaStore.createDeleteRequest(getContentResolver(), uris);
            try {
                startIntentSenderForResult(pi.getIntentSender(), 44, null, 0, 0, 0);
            } catch (Exception e) {
                Toast.makeText(this, "تعذر تنفيذ الإجراء", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void confirmDeleteAllTrash() {
        LinearLayout panel = showSheet("حذف نهائي؟");
        TextView msg = new TextView(this);
        msg.setText("بينحذف " + trashed.size() + " عنصر نهائيًا وما يرجع.");
        msg.setTextColor(MUTED);
        msg.setTextSize(15);
        msg.setPadding(0, 0, 0, dp(16));
        panel.addView(msg);
        addSheetRow(panel, "حذف الكل نهائيًا", () -> bulkTrash(new ArrayList<>(trashed), false));
        addSheetRow(panel, "إلغاء", () -> {});
    }

    private void openOptionsSheet() {
        if (tab == 5) {
            LinearLayout panel = showSheet("سلة المهملات · " + trashed.size() + " عنصر");
            addSheetRow(panel, "تحديد الكل", () -> {
                selecting = true;
                for (MediaItem m : shown) selected.add(m.id);
                refresh();
            });
            addSheetRow(panel, "إلغاء التحديد", () -> { clearSelection(); refresh(); });
            addSheetRow(panel, "استعادة المحدد", () -> bulkTrash(selectedItems(), true));
            addSheetRow(panel, "استعادة الكل", () -> bulkTrash(new ArrayList<>(trashed), true));
            addSheetRow(panel, "حذف المحدد نهائيًا", () -> {
                List<MediaItem> items = selectedItems();
                LinearLayout p2 = showSheet("حذف نهائي؟");
                addSheetRow(p2, "حذف " + items.size() + " عنصر نهائيًا",
                        () -> bulkTrash(items, false));
                addSheetRow(p2, "إلغاء", () -> {});
            });
            addSheetRow(panel, "حذف الكل نهائيًا", this::confirmDeleteAllTrash);
            return;
        }
        LinearLayout panel = showSheet("خيارات العرض");
        addSheetRow(panel, "الأحدث أولًا", () -> {
            prefs().edit().putBoolean("oldestFirst", false).putString("sortMode", "date").apply();
            loadMedia();
        });
        addSheetRow(panel, "الأقدم أولًا", () -> {
            prefs().edit().putBoolean("oldestFirst", true).putString("sortMode", "date").apply();
            loadMedia();
        });
        addSheetRow(panel, "الفرز بالاسم", () -> {
            prefs().edit().putString("sortMode", "name").apply();
            loadMedia();
        });
        addSheetRow(panel, "الفرز بالحجم · الأكبر أولًا", () -> {
            prefs().edit().putString("sortMode", "size").apply();
            loadMedia();
        });
        addSheetRow(panel, "تحديث المكتبة", this::loadMedia);
        addSheetRow(panel, "الإعدادات", this::openSettings);
        addSheetRow(panel, "حول Gallary", () ->
                Toast.makeText(this, "Gallary · استوديو عبودي المحلي · النسخة 73.0",
                        Toast.LENGTH_LONG).show());
    }

    private void openMenuSheet() {
        LinearLayout panel = showSheet("القائمة");
        LinearLayout grid1 = menuRow(panel);
        addMenuCell(grid1, IconView.VIDEO, "الفيديوهات", () -> openFilter("الفيديوهات", filterVideos()));
        addMenuCell(grid1, IconView.HEART, "المفضلة", () -> openFilter("المفضلة", filterFavorites()));
        addMenuCell(grid1, IconView.CLOCK, "حديثًا", () -> openFilter("حديثًا", firstN(visibleAll(), 200)));
        addMenuCell(grid1, IconView.CAMERA, "لقطات الشاشة", () -> openFilter("لقطات الشاشة", filterBucketLike("screenshot")));
        LinearLayout grid2 = menuRow(panel);
        addMenuCell(grid2, IconView.LOCK, "المجلدات المخفية", this::unlockHidden);
        addMenuCell(grid2, IconView.TRASH, "سلة المهملات", this::openTrash);
        addMenuCell(grid2, IconView.GEAR, "الإعدادات", this::openSettings);
        addMenuCell(grid2, IconView.PENCIL, "الاستوديو", () -> openFilter("الاستوديو · اختر صورة لتحريرها", visibleAll()));
        addSheetRow(panel, "مجلدات ذكية · واتساب وسوشال وغيرها", this::openSmartFolders);
        for (int i = 0; i < grid1.getChildCount(); i++) Anim.rise(grid1.getChildAt(i), i);
        for (int i = 0; i < grid2.getChildCount(); i++) Anim.rise(grid2.getChildAt(i), i + 4);
    }

    private LinearLayout menuRow(LinearLayout panel) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(16));
        panel.addView(row, lp);
        return row;
    }

    private void addMenuCell(LinearLayout row, int icon, String label, Runnable action) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        FrameLayout circle = new FrameLayout(this);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(CARD);
        circle.setBackground(d);
        IconView iv = new IconView(this, icon, TEXT);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(30), dp(30));
        ip.gravity = Gravity.CENTER;
        circle.addView(iv, ip);
        cell.addView(circle, new LinearLayout.LayoutParams(dp(64), dp(64)));
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(TEXT);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(7), 0, 0);
        cell.addView(t);
        Anim.press(cell);
        cell.setOnClickListener(v -> { closeSheet(); action.run(); });
        row.addView(cell, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }

    // ---------- data ----------
    private void loadMedia() {
        new Thread(() -> {
            try {
                List<MediaItem> items = queryMedia(false);
                runOnUiThread(() -> { MediaItem.all = items; refresh(); });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "تعذر تحديث المكتبة، حاول مرة ثانية", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private List<MediaItem> queryMedia(boolean trashedOnly) {
        List<MediaItem> items = new ArrayList<>();
        Uri collection = MediaStore.Files.getContentUri("external");
        String[] proj = {
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.MEDIA_TYPE,
                MediaStore.Files.FileColumns.BUCKET_DISPLAY_NAME,
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.DATE_MODIFIED,
                MediaStore.Files.FileColumns.DURATION,
                MediaStore.Files.FileColumns.SIZE,
                MediaStore.Files.FileColumns.WIDTH,
                MediaStore.Files.FileColumns.HEIGHT
        };
        String sel = MediaStore.Files.FileColumns.MEDIA_TYPE + " IN (?,?)";
        java.util.List<String> argList = new java.util.ArrayList<>();
        argList.add(String.valueOf(MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE));
        argList.add(String.valueOf(MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO));
        if (Build.VERSION.SDK_INT >= 30) {
            sel += " AND " + MediaStore.MediaColumns.IS_TRASHED + "=?";
            argList.add(trashedOnly ? "1" : "0");
        }
        String[] args = argList.toArray(new String[0]);
        Cursor c = null;
        try {
            if (trashedOnly && Build.VERSION.SDK_INT >= 30) {
                Bundle b = new Bundle();
                b.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY);
                b.putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, sel);
                b.putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args);
                b.putString(android.content.ContentResolver.QUERY_ARG_SQL_SORT_ORDER,
                        ("name".equals(prefs().getString("sortMode", "date")) ? MediaStore.Files.FileColumns.DISPLAY_NAME + " ASC"
                        : "size".equals(prefs().getString("sortMode", "date")) ? MediaStore.Files.FileColumns.SIZE + " DESC"
                        : MediaStore.Files.FileColumns.DATE_MODIFIED + (prefs().getBoolean("oldestFirst", false) ? " ASC" : " DESC")));
                c = getContentResolver().query(collection, proj, b, null);
            } else {
                c = getContentResolver().query(collection, proj, sel, args,
                        ("name".equals(prefs().getString("sortMode", "date")) ? MediaStore.Files.FileColumns.DISPLAY_NAME + " ASC"
                        : "size".equals(prefs().getString("sortMode", "date")) ? MediaStore.Files.FileColumns.SIZE + " DESC"
                        : MediaStore.Files.FileColumns.DATE_MODIFIED + (prefs().getBoolean("oldestFirst", false) ? " ASC" : " DESC")));
            }
            if (c == null) return items;
            while (c.moveToNext()) {
                MediaItem m = new MediaItem();
                m.id = c.getLong(0);
                m.isVideo = c.getInt(1) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO;
                m.bucket = c.isNull(2) ? "أخرى" : c.getString(2);
                m.name = c.isNull(3) ? "" : c.getString(3);
                m.dateModified = c.getLong(4);
                m.duration = c.isNull(5) ? 0 : c.getLong(5);
                m.size = c.isNull(6) ? 0 : c.getLong(6);
                m.width = c.isNull(7) ? 0 : c.getInt(7);
                m.height = c.isNull(8) ? 0 : c.getInt(8);
                Uri base = m.isVideo ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                        : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
                m.uri = ContentUris.withAppendedId(base, m.id);
                items.add(m);
            }
        } catch (Exception ignored) {
        } finally { if (c != null) c.close(); }
        return items;
    }

    public static Set<Long> favorites(Activity a) {
        Set<String> raw = a.getSharedPreferences("gallery", MODE_PRIVATE)
                .getStringSet("favorites", new HashSet<>());
        Set<Long> out = new HashSet<>();
        for (String s : raw) try { out.add(Long.parseLong(s)); } catch (Exception ignored) {}
        return out;
    }

    public static void toggleFavorite(Activity a, long id) {
        SharedPreferences prefs = a.getSharedPreferences("gallery", MODE_PRIVATE);
        Set<String> raw = new HashSet<>(prefs.getStringSet("favorites", new HashSet<>()));
        String key = String.valueOf(id);
        if (raw.contains(key)) raw.remove(key); else raw.add(key);
        prefs.edit().putStringSet("favorites", raw).apply();
    }

    private List<MediaItem> visibleAll() {
        Set<String> hidden = hiddenBuckets();
        List<MediaItem> out = new ArrayList<>();
        for (MediaItem m : MediaItem.all) if (!hidden.contains(m.bucket)) out.add(m);
        return out;
    }

    private List<MediaItem> filterVideos() {
        List<MediaItem> out = new ArrayList<>();
        for (MediaItem m : visibleAll()) if (m.isVideo) out.add(m);
        return out;
    }

    private List<MediaItem> filterFavorites() {
        Set<Long> favs = favorites(this);
        List<MediaItem> out = new ArrayList<>();
        for (MediaItem m : visibleAll()) if (favs.contains(m.id)) out.add(m);
        return out;
    }

    private List<MediaItem> filterBucketLike(String needle) {
        List<MediaItem> out = new ArrayList<>();
        for (MediaItem m : visibleAll())
            if (m.bucket.toLowerCase(Locale.ROOT).contains(needle)) out.add(m);
        return out;
    }

    private List<MediaItem> firstN(List<MediaItem> in, int n) {
        return new ArrayList<>(in.subList(0, Math.min(n, in.size())));
    }

    private void openFilter(String title, List<MediaItem> items) {
        tab = 6;
        filterTitle = title;
        openAlbum = null;
        shown = items;
        clearSelection();
        updateTabs();
        refresh();
    }

    private void buildAlbums() {
        Map<String, List<MediaItem>> map = new LinkedHashMap<>();
        for (MediaItem m : visibleAll())
            map.computeIfAbsent(m.bucket, k -> new ArrayList<>()).add(m);
        albums = new ArrayList<>(map.entrySet());
        for (String f : prefs().getStringSet("customFolders", new HashSet<>())) {
            String[] parts = f.split("\\|");
            if (parts.length == 3) {
                List<MediaItem> items = new ArrayList<>();
                for (Map.Entry<String, List<MediaItem>> e : albums)
                    if (e.getKey().equals(parts[1]) || e.getKey().equals(parts[2]))
                        items.addAll(e.getValue());
                if (!items.isEmpty())
                    albums.add(0, new java.util.AbstractMap.SimpleEntry<>(parts[0], items));
            }
        }
        Set<String> pinned = prefs().getStringSet("pinnedAlbums", new HashSet<>());
        albums.sort((a, b) -> Boolean.compare(pinned.contains(b.getKey()), pinned.contains(a.getKey())));
        String order = prefs().getString("albumOrder", "");
        if (!order.isEmpty()) {
            List<String> names = java.util.Arrays.asList(order.split("\n"));
            albums.sort((a, b) -> {
                int ia = names.indexOf(a.getKey());
                int ib = names.indexOf(b.getKey());
                if (ia < 0) ia = 9999;
                if (ib < 0) ib = 9999;
                return Integer.compare(ia, ib);
            });
        }
    }

    private void saveAlbumOrder() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, List<MediaItem>> e : albums) sb.append(e.getKey()).append("\n");
        prefs().edit().putString("albumOrder", sb.toString()).apply();
    }

    private void updateTabs() {
        for (int i = 0; i < 4; i++) {
            boolean active = i == tab || (i == 0 && tab == 4);
            if (active) {
                GradientDrawable activeBg = new GradientDrawable(
                        GradientDrawable.Orientation.LEFT_RIGHT,
                        accentPair());
                activeBg.setCornerRadius(dp(18));
                tabViews[i].setBackground(activeBg);
                tabViews[i].setElevation(dp(2));
            } else { tabViews[i].setBackground(null); tabViews[i].setElevation(0); }
            ((IconView) tabViews[i].getChildAt(0)).setColor(active ? Color.WHITE : MUTED);
            tabViews[i].getChildAt(0).animate()
                    .scaleX(active ? 1.12f : 1f).scaleY(active ? 1.12f : 1f)
                    .setDuration(220).start();
            TextView tabLabel = (TextView) tabViews[i].getChildAt(1);
            tabLabel.setTextColor(active ? Color.WHITE : MUTED);
            tabLabel.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    private void selectTab(int idx) {
        int dir = idx > tab ? -1 : 1;
        if (content != null && idx != tab) {
            content.animate().cancel();
            content.setAlpha(0.55f);
            content.setTranslationX(dir * dp(18));
            content.animate().alpha(1f).translationX(0).setDuration(250)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
        tab = idx;
        openAlbum = null;
        filterTitle = null;
        clearSelection();
        updateTabs();
        refresh();
    }

    private void refresh() {
        buildAlbums();
        albumGrid.setNumColumns(albumCols());
        selectionBar.setVisibility(selecting ? View.VISIBLE : View.GONE);
        if (albumBar != null) {
            albumBar.setVisibility(albumSelecting && tab == 1 ? View.VISIBLE : View.GONE);
            albumBarCount.setText(selectedAlbums.size() + " ألبوم محدد");
        }
        selectionCount.setText(selected.size() + " محدد");
        if (selectionBar.getChildCount() > 2) {
            ((TextView) selectionBar.getChildAt(0)).setText(tab == 5 ? "حذف نهائي" : "حذف");
            ((TextView) selectionBar.getChildAt(1)).setText(tab == 5 ? "استعادة" : "مشاركة");
        }
        if (tab == 5) {
            shown = trashed;
            showMedia("سلة المهملات", shown.isEmpty() ? "السلة فاضية" :
                    shown.size() + " عنصر · اضغط للاستعادة أو الحذف النهائي", false);
        } else if (tab == 1 && openAlbum == null) {
            titleView.setText("كل الألبومات");
            titleView.setText(albumSelecting ? "تحديد الألبومات" : "كل الألبومات");
            subtitleView.setText(albumSelecting
                    ? selectedAlbums.size() + " محدد · اضغط ألبومًا لتحديده"
                    : albums.size() + " ألبوم · ضغطة مطولة للتحديد");
            mediaList.setVisibility(View.GONE);
            searchBox.setVisibility(View.GONE);
            collectionsScroll.setVisibility(View.GONE);
            albumGrid.setVisibility(View.VISIBLE);
            if (albumAdapter == null) albumAdapter = new AlbumAdapter();
            if (albumGrid.getAdapter() != albumAdapter) albumGrid.setAdapter(albumAdapter);
            else albumAdapter.notifyDataSetChanged();
            albumGrid.setOnItemClickListener((p, v, pos, id) -> {
                if (albumSelecting) {
                    String bucket = albums.get(pos).getKey();
                    if (selectedAlbums.contains(bucket)) selectedAlbums.remove(bucket);
                    else selectedAlbums.add(bucket);
                    if (selectedAlbums.isEmpty()) albumSelecting = false;
                    updateAlbumSelectionUi();
                } else {
                    openAlbum = albums.get(pos).getKey();
                    shown = albums.get(pos).getValue();
                    showMedia(openAlbum, shown.size() + " عنصر", true);
                }
            });
            albumGrid.setOnItemLongClickListener((p, v, pos, id) -> {
                albumSelecting = true;
                selectedAlbums.add(albums.get(pos).getKey());
                dragAlbumPos = pos;
                updateAlbumSelectionUi();
                if (dragView != null && dragView.getParent() != null)
                    ((ViewGroup) dragView.getParent()).removeView(dragView);
                dragView = new ImageView(this);
                dragView.setScaleType(ImageView.ScaleType.CENTER_CROP);
                dragView.setAlpha(1f);
                dragView.setElevation(dp(16));
                roundClip(dragView, 20);
                if (!albums.get(pos).getValue().isEmpty())
                    ThumbLoader.load(this, albums.get(pos).getValue().get(0), dragView, 300);
                FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(dp(110), dp(110));
                ((FrameLayout) getWindow().getDecorView()).addView(dragView, dlp);
                dragView.setScaleX(1.06f);
                dragView.setScaleY(1.06f);
                Toast.makeText(this, "اسحب للترتيب، وطوّل فوق ألبوم لعمل مجلد",
                        Toast.LENGTH_SHORT).show();
                return true;
            });
            albumGrid.setOnTouchListener((v, ev) -> {
                if (dragAlbumPos < 0) return false;
                int pos = albumGrid.pointToPosition((int) ev.getX(), (int) ev.getY());
                if (dragView != null) {
                    dragView.setX(ev.getRawX() - dp(55));
                    dragView.setY(ev.getRawY() - dp(55));
                }
                if (ev.getAction() == android.view.MotionEvent.ACTION_MOVE && pos >= 0
                        && pos != dragAlbumPos) {
                    if (pos != dragHoverPos) {
                        dragHoverPos = pos;
                        dragHoverAt = System.currentTimeMillis();
                    } else if (System.currentTimeMillis() - dragHoverAt > 900) {
                        String a = albums.get(dragAlbumPos).getKey();
                        String b = albums.get(pos).getKey();
                        dragAlbumPos = -1;
                        dragHoverPos = -1;
                        createAlbumFolder(a, b);
                        return true;
                    }
                    Map.Entry<String, List<MediaItem>> moved = albums.remove(dragAlbumPos);
                    albums.add(pos, moved);
                    dragAlbumPos = pos;
                    if (albumAdapter != null) albumAdapter.notifyDataSetChanged();
                    return true;
                }
                if (ev.getAction() == android.view.MotionEvent.ACTION_UP
                        || ev.getAction() == android.view.MotionEvent.ACTION_CANCEL) {
                    if (dragAlbumPos >= 0) saveAlbumOrder();
                    dragAlbumPos = -1;
                    dragHoverPos = -1;
                    if (dragView != null && dragView.getParent() != null)
                        ((ViewGroup) dragView.getParent()).removeView(dragView);
                    dragView = null;
                }
                return false;
            });
        } else if (tab == 2) {
            titleView.setText("المجموعات");
            subtitleView.setText("قصص وذكريات من صورك");
            mediaList.setVisibility(View.GONE);
            albumGrid.setVisibility(View.GONE);
            searchBox.setVisibility(View.GONE);
            collectionsScroll.setVisibility(View.VISIBLE);
            buildCollections();
        } else if (tab == 4) {
            titleView.setText("البحث");
            subtitleView.setText("ابحث في " + visibleAll().size() + " عنصر");
            albumGrid.setVisibility(View.GONE);
            collectionsScroll.setVisibility(View.GONE);
            searchBox.setVisibility(View.VISIBLE);
            mediaList.setVisibility(View.VISIBLE);
            mediaList.setPadding(0, dp(64), 0, dp(110));
            applySearch(searchInput.getText().toString());
        } else if (tab == 6) {
            showMedia(filterTitle, shown.size() + " عنصر", true);
        } else if (openAlbum != null) {
            shown = new ArrayList<>();
            for (Map.Entry<String, List<MediaItem>> e : albums)
                if (e.getKey().equals(openAlbum)) shown = e.getValue();
            showMedia(openAlbum, shown.size() + " عنصر", true);
        } else {
            shown = visibleAll();
            showMedia("Gallary", shown.size() + " صورة وفيديو", true);
        }
    }

    private void showMedia(String title, String subtitle, boolean grouped) {
        titleView.setText(selecting ? "تم تحديد " + selected.size() : title);
        subtitleView.setText(selecting ? "اختر صورًا أو حدد الكل" : subtitle);
        albumGrid.setVisibility(View.GONE);
        collectionsScroll.setVisibility(View.GONE);
        searchBox.setVisibility(tab == 4 ? View.VISIBLE : View.GONE);
        mediaList.setVisibility(View.VISIBLE);
        if (tab != 4) mediaList.setPadding(0, 0, 0, dp(110));
        mediaList.setAdapter(new TimelineAdapter(grouped));
    }

    private void onMediaClick(int pos) {
        if (tab == 5 && !selecting) { trashItemActions(shown.get(pos)); return; }
        if (selecting) {
            long mid = shown.get(pos).id;
            if (selected.contains(mid)) selected.remove(mid); else selected.add(mid);
            if (selected.isEmpty()) selecting = false;
            refresh();
        } else {
            MediaItem.current = new ArrayList<>(shown);
            Intent i = new Intent(this, ViewerActivity.class);
            i.putExtra("index", pos);
            startActivity(i);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        }
    }

    private boolean onMediaLongClick(int pos) {
        if (!selecting) {
            getWindow().getDecorView().performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            selecting = true;
            selected.add(shown.get(pos).id);
        } else clearSelection();
        refresh();
        return true;
    }

    // ---------- collections ----------
    private void buildCollections() {
        collectionsScroll.removeAllViews();
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18), dp(8), dp(18), dp(120));
        collectionsScroll.addView(page);

        // stories: group by month, pick up to 6 groups with many photos
        Map<String, List<MediaItem>> byMonth = new LinkedHashMap<>();
        SimpleDateFormat keyFmt = new SimpleDateFormat("yyyy-MM", Locale.US);
        for (MediaItem m : visibleAll())
            byMonth.computeIfAbsent(keyFmt.format(m.dateModified * 1000),
                    k -> new ArrayList<>()).add(m);
        List<Map.Entry<String, List<MediaItem>>> stories = new ArrayList<>();
        for (Map.Entry<String, List<MediaItem>> e : byMonth.entrySet())
            if (e.getValue().size() >= 5) stories.add(e);
        if (stories.size() > 6) stories = stories.subList(0, 6);

        TextView greeting = new TextView(this);
        int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        greeting.setText(hour < 12 ? "صباح الخير عبودي" : hour < 18 ? "نهارك سعيد عبودي" : "مساء الخير عبودي");
        greeting.setTextColor(TEXT);
        greeting.setTextSize(20);
        greeting.setTypeface(Typeface.DEFAULT_BOLD);
        greeting.setPadding(0, dp(4), 0, dp(2));
        page.addView(greeting);
        Anim.rise(greeting, 0);

        // memories: same day in previous years
        java.util.Calendar now = java.util.Calendar.getInstance();
        List<MediaItem> memories = new ArrayList<>();
        for (MediaItem m : visibleAll()) {
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.setTimeInMillis(m.dateModified * 1000);
            if (c.get(java.util.Calendar.MONTH) == now.get(java.util.Calendar.MONTH)
                    && c.get(java.util.Calendar.DAY_OF_MONTH) == now.get(java.util.Calendar.DAY_OF_MONTH)
                    && c.get(java.util.Calendar.YEAR) < now.get(java.util.Calendar.YEAR))
                memories.add(m);
        }
        sectionTitle(page, "في مثل هذا اليوم");
        if (memories.isEmpty()) {
            TextView none = new TextView(this);
            none.setText("ما عندك صور من نفس اليوم بسنوات سابقة، ذكرياتك تبدأ من اليوم");
            none.setTextColor(MUTED);
            none.setTextSize(14);
            page.addView(none);
        } else {
            LinearLayout memStrip = new LinearLayout(this);
            memStrip.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < Math.min(memories.size(), 12); i++) {
                final int pos = i;
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setBackground(rounded(CARD, 18));
                roundClip(iv, 18);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(130), dp(160));
                lp.setMargins(0, 0, dp(10), 0);
                iv.setOnClickListener(v -> { shown = memories; onMediaClick(pos); });
                Anim.press(iv);
                ThumbLoader.load(this, memories.get(i), iv, 360);
                memStrip.addView(iv, lp);
            }
            HorizontalScrollView memHsv = new HorizontalScrollView(this);
            memHsv.setHorizontalScrollBarEnabled(false);
            memHsv.addView(memStrip);
            page.addView(memHsv);
            TextView memCount = new TextView(this);
            memCount.setText(memories.size() + " ذكرى من سنوات سابقة");
            memCount.setTextColor(MUTED);
            memCount.setTextSize(13);
            memCount.setPadding(0, dp(8), 0, 0);
            page.addView(memCount);
        }

        sectionTitle(page, "القصص");
        if (!stories.isEmpty()) {
            Map.Entry<String, List<MediaItem>> first = stories.get(0);
            page.addView(storyCard(first, true), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(300)));
            if (stories.size() > 1) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(220));
                rp.setMargins(0, dp(12), 0, 0);
                for (int i = 1; i < Math.min(3, stories.size()); i++) {
                    LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                    cp.setMargins(i == 1 ? 0 : dp(6), 0, i == 1 ? dp(6) : 0, 0);
                    row.addView(storyCard(stories.get(i), false), cp);
                }
                page.addView(row, rp);
            }
        }

        sectionTitle(page, "لقطات الشاشة");
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.addView(collectionChip("الكل", () ->
                openFilter("لقطات الشاشة", filterBucketLike("screenshot"))));
        chips.addView(collectionChip("الفيديوهات", () ->
                openFilter("الفيديوهات", filterVideos())));
        chips.addView(collectionChip("المفضلة", () ->
                openFilter("المفضلة", filterFavorites())));
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.addView(chips);
        page.addView(hsv);

        sectionTitle(page, "أسبوعك بالصور");
        long weekAgo = System.currentTimeMillis() / 1000 - 7L * 24 * 3600;
        int weekCount = 0;
        for (MediaItem m : visibleAll()) if (m.dateModified >= weekAgo) weekCount++;
        TextView week = new TextView(this);
        week.setText("أضفت " + weekCount + " عنصر آخر 7 أيام");
        week.setTextColor(MUTED);
        week.setTextSize(14);
        page.addView(week);

        sectionTitle(page, "أدوات ذكية");
        long totalSize = 0;
        int videoCount = 0;
        for (MediaItem m : visibleAll()) { totalSize += m.size; if (m.isVideo) videoCount++; }
        TextView stats = new TextView(this);
        stats.setText(visibleAll().size() + " عنصر · " + videoCount + " فيديو · "
                + String.format(Locale.US, "%.1f GB", totalSize / 1073741824.0));
        stats.setTextColor(MUTED);
        stats.setTextSize(14);
        stats.setPadding(0, 0, 0, dp(10));
        page.addView(stats);
        LinearLayout smartChips = new LinearLayout(this);
        smartChips.setOrientation(LinearLayout.HORIZONTAL);
        smartChips.addView(collectionChip("مكررات محتملة", () ->
                openFilter("مكررات محتملة", findDuplicates())));
        smartChips.addView(collectionChip("عشوائي", () -> {
            List<MediaItem> shuffled = new ArrayList<>(visibleAll());
            java.util.Collections.shuffle(shuffled);
            openFilter("عشوائي", firstN(shuffled, 100));
        }));
        smartChips.addView(collectionChip("أكبر الملفات", () -> {
            List<MediaItem> bySize = new ArrayList<>(visibleAll());
            bySize.sort((a, b) -> Long.compare(b.size, a.size));
            openFilter("أكبر الملفات", firstN(bySize, 100));
        }));
        smartChips.addView(collectionChip("أقدم الصور", () -> {
            List<MediaItem> byAge = new ArrayList<>(visibleAll());
            byAge.sort((a, b) -> Long.compare(a.dateModified, b.dateModified));
            openFilter("أقدم الصور", firstN(byAge, 100));
        }));
        smartChips.addView(collectionChip("عرض شرائح", () -> {
            MediaItem.current = firstN(visibleAll(), 100);
            Intent i = new Intent(this, ViewerActivity.class);
            i.putExtra("index", 0);
            i.putExtra("slideshow", true);
            startActivity(i);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        }));
        HorizontalScrollView smartHsv = new HorizontalScrollView(this);
        smartHsv.setHorizontalScrollBarEnabled(false);
        smartHsv.addView(smartChips);
        page.addView(smartHsv);

        sectionTitle(page, "حديثًا");
        List<MediaItem> recent = firstN(visibleAll(), 12);
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < recent.size(); i++) {
            final int pos = i;
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackground(rounded(CARD, 16));
            roundClip(iv, 16);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(110), dp(110));
            lp.setMargins(0, 0, dp(10), 0);
            iv.setOnClickListener(v -> {
                shown = recent;
                onMediaClick(pos);
            });
            ThumbLoader.load(this, recent.get(i), iv, 300);
            strip.addView(iv, lp);
        }
        HorizontalScrollView hsv2 = new HorizontalScrollView(this);
        hsv2.setHorizontalScrollBarEnabled(false);
        hsv2.addView(strip);
        page.addView(hsv2);
    }

    private void sectionTitle(LinearLayout page, String title) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(21);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(18), 0, dp(12));
        t.post(() -> {
            int[] pair = accentPair();
            android.graphics.LinearGradient grad = new android.graphics.LinearGradient(
                    0, 0, Math.max(t.getWidth(), 200), 0,
                    pair[0], pair[1], android.graphics.Shader.TileMode.CLAMP);
            t.getPaint().setShader(grad);
            t.invalidate();
        });
        page.addView(t);
    }

    private FrameLayout storyCard(Map.Entry<String, List<MediaItem>> e, boolean big) {
        FrameLayout card = new FrameLayout(this);
        card.setElevation(dp(6));
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackground(rounded(CARD, 26));
        roundClip(iv, 26);
        card.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (!e.getValue().isEmpty()) ThumbLoader.load(this, e.getValue().get(0), iv, 800);
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(18), dp(14), dp(18), dp(16));
        labels.setBackground(rounded(0x55000000, 26));
        TextView name = new TextView(this);
        name.setText(monthLabel(e.getKey()));
        name.setTextColor(Color.WHITE);
        name.setTextSize(big ? 22 : 17);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        TextView count = new TextView(this);
        count.setText(e.getValue().size() + " صورة وفيديو");
        count.setTextColor(0xFFDDDDDD);
        count.setTextSize(13);
        labels.addView(name);
        labels.addView(count);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM;
        card.addView(labels, lp);
        GradientDrawable ring = new GradientDrawable();
        ring.setColor(0x00000000);
        ring.setCornerRadius(dp(26));
        ring.setStroke(dp(2), 0xFF8B5CF6);
        card.setForeground(ring);
        Anim.press(card);
        card.setOnClickListener(v -> openFilter(monthLabel(e.getKey()), e.getValue()));
        return card;
    }

    private String monthLabel(String key) {
        try {
            java.util.Date d = new SimpleDateFormat("yyyy-MM", Locale.US).parse(key);
            return new SimpleDateFormat("MMMM yyyy", new Locale("ar")).format(d);
        } catch (Exception ex) { return key; }
    }

    private TextView collectionChip(String label, Runnable action) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(TEXT);
        t.setTextSize(15);
        t.setPadding(dp(18), dp(12), dp(18), dp(12));
        t.setBackground(rounded(CARD, 24));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, dp(10), 0);
        t.setLayoutParams(lp);
        t.setOnClickListener(v -> action.run());
        return t;
    }

    // ---------- trash / selection ----------
    private void openTrash() {
        tab = 5;
        openAlbum = null;
        clearSelection();
        updateTabs();
        titleView.setText("سلة المهملات");
        subtitleView.setText("جاري التحميل…");
        new Thread(() -> {
            trashed = queryMedia(true);
            runOnUiThread(this::refresh);
        }).start();
    }

    private void trashItemActions(MediaItem m) {
        LinearLayout panel = showSheet(m.name);
        sheetItem(panel, IconView.ROTATE, "استعادة", () -> trashAction(m, true));
        sheetItem(panel, IconView.TRASH, "حذف نهائي", () -> trashAction(m, false));
    }

    private void askManageMedia(Runnable retry) {
        LinearLayout panel = showSheet("حذف بدون نافذة تأكيد");
        TextView msg = new TextView(this);
        msg.setText("فعّل صلاحية «إدارة الوسائط» لـ Gallary مرة وحدة، وبعدها الحذف والاستعادة يصيرون مباشرة بدون نافذة النظام كل مرة.");
        msg.setTextColor(MUTED);
        msg.setTextSize(15);
        msg.setPadding(0, 0, 0, dp(16));
        panel.addView(msg);
        sheetItem(panel, IconView.CHECK, "تفعيل إدارة الوسائط", () -> {
            try { startActivity(MediaOps.manageMediaIntent(this)); }
            catch (Exception e) { Toast.makeText(this, "تعذر فتح الإعدادات", Toast.LENGTH_SHORT).show(); }
        });
        sheetItem(panel, IconView.TRASH, "تنفيذ مع نافذة النظام هالمرة", retry);
    }

    private void trashAction(MediaItem m, boolean restore) {
        if (restore && MediaOps.setTrashed(this, java.util.Collections.singletonList(m), false)) {
            Toast.makeText(this, "تمت الاستعادة", Toast.LENGTH_SHORT).show();
            loadMedia(); openTrash(); return;
        }
        if (!restore && MediaOps.deleteForever(this, m)) {
            Toast.makeText(this, "تم الحذف نهائيًا", Toast.LENGTH_SHORT).show();
            loadMedia(); openTrash(); return;
        }
        if (!MediaOps.canManage(this) && Build.VERSION.SDK_INT >= 31) {
            askManageMedia(() -> trashActionSystem(m, restore));
            return;
        }
        trashActionSystem(m, restore);
    }

    private void trashActionSystem(MediaItem m, boolean restore) {
        if (Build.VERSION.SDK_INT < 30) return;
        PendingIntent pi = restore
                ? MediaStore.createTrashRequest(getContentResolver(),
                        java.util.Collections.singletonList(m.uri), false)
                : MediaStore.createDeleteRequest(getContentResolver(),
                        java.util.Collections.singletonList(m.uri));
        try {
            startIntentSenderForResult(pi.getIntentSender(), 44, null, 0, 0, 0);
        } catch (IntentSender.SendIntentException e) {
            Toast.makeText(this, "تعذر تنفيذ الإجراء", Toast.LENGTH_SHORT).show();
        }
    }

    private void clearSelection() { selecting = false; selected.clear(); }

    private List<MediaItem> selectedItems() {
        List<MediaItem> out = new ArrayList<>();
        for (MediaItem m : shown) if (selected.contains(m.id)) out.add(m);
        return out;
    }

    private void shareSelected() {
        List<MediaItem> items = selectedItems();
        if (items.isEmpty()) return;
        Intent i;
        if (items.size() == 1) {
            i = new Intent(Intent.ACTION_SEND);
            i.setType(items.get(0).isVideo ? "video/*" : "image/*");
            i.putExtra(Intent.EXTRA_STREAM, items.get(0).uri);
        } else {
            i = new Intent(Intent.ACTION_SEND_MULTIPLE);
            i.setType("*/*");
            ArrayList<Uri> uris = new ArrayList<>();
            for (MediaItem m : items) uris.add(m.uri);
            i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        }
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "مشاركة"));
        clearSelection();
        refresh();
    }

    private void trashSelected() {
        List<MediaItem> items = selectedItems();
        if (items.isEmpty()) return;
        LinearLayout panel = showSheet("حذف " + items.size() + " عنصر؟");
        addSheetRow(panel, "نقل إلى سلة المهملات · تقدر تسترجعها", this::doTrashSelected);
        addSheetRow(panel, "حذف نهائي · ما يرجع", () -> {
            int ok = 0;
            for (MediaItem m : items) if (MediaOps.deleteForever(this, m)) ok++;
            if (ok < items.size() && Build.VERSION.SDK_INT >= 30) {
                try {
                    List<android.net.Uri> uris = new ArrayList<>();
                    for (MediaItem m : items) uris.add(m.uri);
                    android.app.PendingIntent pi =
                            MediaStore.createDeleteRequest(getContentResolver(), uris);
                    startIntentSenderForResult(pi.getIntentSender(), 77, null, 0, 0, 0);
                    clearSelection();
                    return;
                } catch (Exception ignored) {}
            }
            Toast.makeText(this, "تم حذف " + ok + " عنصر نهائيًا", Toast.LENGTH_LONG).show();
            MediaItem.all.removeAll(items);
            shown.removeAll(items);
            clearSelection(); refresh(); loadMedia();
        });
        addSheetRow(panel, "إلغاء", () -> {});
    }

    private void doTrashSelected() {
        List<MediaItem> items = selectedItems();
        if (items.isEmpty()) return;
        if (MediaOps.setTrashed(this, items, true)) {
            Toast.makeText(this, "انتقلت لسلة المهملات", Toast.LENGTH_SHORT).show();
            MediaItem.all.removeAll(items);
            shown.removeAll(items);
            clearSelection(); refresh(); loadMedia(); return;
        }
        if (!MediaOps.canManage(this) && Build.VERSION.SDK_INT >= 31) {
            askManageMedia(() -> trashSelectedSystem(items));
            return;
        }
        trashSelectedSystem(items);
    }

    private void trashSelectedSystem(List<MediaItem> items) {
        if (Build.VERSION.SDK_INT >= 30) {
            List<Uri> uris = new ArrayList<>();
            for (MediaItem m : items) uris.add(m.uri);
            PendingIntent pi = MediaStore.createTrashRequest(getContentResolver(), uris, true);
            try {
                startIntentSenderForResult(pi.getIntentSender(), 42, null, 0, 0, 0);
            } catch (IntentSender.SendIntentException e) {
                Toast.makeText(this, "تعذر النقل للسلة", Toast.LENGTH_SHORT).show();
            }
        } else {
            for (MediaItem m : items) getContentResolver().delete(m.uri, null, null);
            clearSelection();
            loadMedia();
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 42) { clearSelection(); loadMedia(); }
        if (req == 44) { loadMedia(); openTrash(); }
    }

    private void applySearch(String q) {
        String query = q.trim().toLowerCase(Locale.ROOT);
        shown = new ArrayList<>();
        if (true) {
            for (MediaItem m : visibleAll()) {
                boolean catOk = true;
                if (searchCategory.equals("لقطات"))
                    catOk = m.bucket.toLowerCase(Locale.ROOT).contains("screenshot");
                else if (searchCategory.equals("فيديوهات")) catOk = m.isVideo;
                else if (searchCategory.equals("كاميرا"))
                    catOk = m.bucket.equalsIgnoreCase("Camera");
                else if (searchCategory.equals("مفضلة")) catOk = favorites(this).contains(m.id);
                if (catOk && (query.isEmpty()
                        || m.name.toLowerCase(Locale.ROOT).contains(query)
                        || m.bucket.toLowerCase(Locale.ROOT).contains(query)
                        || new java.text.SimpleDateFormat("yyyy/MM/dd yyyy-MM-dd", Locale.ROOT)
                                .format(new java.util.Date(m.dateModified * 1000L)).contains(query)))
                    shown.add(m);
            }
        }
        mediaList.setAdapter(new TimelineAdapter(false));
        if (tab == 4 && !query.isEmpty()) subtitleView.setText(shown.size() + " نتيجة");
    }

    @Override public void onBackPressed() {
        if (settingsOverlay.getVisibility() == View.VISIBLE) {
            settingsOverlay.setVisibility(View.GONE);
            refresh();
        } else if (sheetOverlay.getVisibility() == View.VISIBLE) closeSheet();
        else if (albumSelecting) { albumSelecting = false; selectedAlbums.clear(); refresh(); }
        else if (selecting) { clearSelection(); refresh(); }
        else if (tab == 5 || tab == 6 || tab == 4) selectTab(0);
        else if (openAlbum != null) { openAlbum = null; tab = 1; updateTabs(); refresh(); }
        else {
            long now = System.currentTimeMillis();
            if (now - lastBackAt < 2000) super.onBackPressed();
            else {
                lastBackAt = now;
                Toast.makeText(this, "اضغط رجوع مرة ثانية للخروج",
                        Toast.LENGTH_SHORT).show();
            }
        }
    }

    private String formatDuration(long ms) {
        long s = ms / 1000;
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    // ---------- settings page ----------
    private TextView chip(String label, boolean active, Runnable action) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(15);
        t.setPadding(dp(14), dp(10), dp(14), dp(10));
        t.setTextColor(active ? Color.WHITE : TEXT);
        t.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        t.setBackground(rounded(active ? ACCENT : BG, 14));
        t.setOnClickListener(v -> action.run());
        return t;
    }

    private LinearLayout settingsCard(LinearLayout parent, String title) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(CARD, 22));
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(14));
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(TEXT);
        t.setTextSize(17);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, 0, 0, dp(12));
        card.addView(t);
        parent.addView(card, lp);
        return card;
    }

    private void chipRow(LinearLayout card, String[] labels, int activeIdx,
                         java.util.function.IntConsumer onPick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView c = chip(labels[i], i == activeIdx, () -> onPick.accept(idx));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(4), 0, dp(4), 0);
            row.addView(c, lp);
        }
        card.addView(row);
    }

    private void unlockHidden() {
        if (Build.VERSION.SDK_INT < 30) { openSettings(); return; }
        try {
            android.hardware.biometrics.BiometricPrompt prompt =
                    new android.hardware.biometrics.BiometricPrompt.Builder(this)
                            .setTitle("المجلدات المخفية")
                            .setSubtitle("تحقق بالبصمة أو رمز الجهاز")
                            .setAllowedAuthenticators(
                                    android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
                                            | android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                            .build();
            prompt.authenticate(new android.os.CancellationSignal(),
                    getMainExecutor(),
                    new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                        @Override public void onAuthenticationSucceeded(
                                android.hardware.biometrics.BiometricPrompt.AuthenticationResult result) {
                            openSettings();
                        }
                        @Override public void onAuthenticationError(int code, CharSequence msg) {
                            if (code != android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                                    && code != 13)
                                Toast.makeText(MainActivity.this, "تعذر التحقق: " + msg,
                                        Toast.LENGTH_SHORT).show();
                        }
                    });
        } catch (Exception e) {
            openSettings();
        }
    }

    private void backupFavorites() {
        List<MediaItem> favs = filterFavorites();
        if (favs.isEmpty()) {
            Toast.makeText(this, "ما عندك مفضلة بعد", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, "جاري نسخ " + favs.size() + " عنصر…", Toast.LENGTH_LONG).show();
        new Thread(() -> {
            int ok = 0;
            for (MediaItem m : favs) {
                try {
                    android.content.ContentValues v = new android.content.ContentValues();
                    v.put(MediaStore.Downloads.DISPLAY_NAME, m.name);
                    v.put(MediaStore.Downloads.MIME_TYPE, m.isVideo ? "video/*" : "image/*");
                    if (Build.VERSION.SDK_INT >= 29)
                        v.put(MediaStore.Downloads.RELATIVE_PATH, "Download/GallaryBackup");
                    android.net.Uri dest = getContentResolver().insert(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                    try (java.io.InputStream in = getContentResolver().openInputStream(m.uri);
                         java.io.OutputStream out = getContentResolver().openOutputStream(dest)) {
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    }
                    ok++;
                } catch (Exception ignored) {}
            }
            final int done = ok;
            runOnUiThread(() -> Toast.makeText(this,
                    "تم نسخ " + done + " عنصر إلى Download/GallaryBackup",
                    Toast.LENGTH_LONG).show());
        }).start();
    }

    private List<MediaItem> findDuplicates() {
        Map<String, List<MediaItem>> groups = new java.util.HashMap<>();
        for (MediaItem m : visibleAll()) {
            if (m.size <= 0) continue;
            String key = m.size + "x" + m.width + "x" + m.height;
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(m);
        }
        List<MediaItem> out = new ArrayList<>();
        for (List<MediaItem> g : groups.values())
            if (g.size() > 1) out.addAll(g);
        return out;
    }

    private void makeCollage() {
        List<MediaItem> items = selectedItems();
        if (items.size() < 2) {
            Toast.makeText(this, "حدد صورتين على الأقل للكولاج", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, "جاري صنع الكولاج…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                int cols = items.size() <= 4 ? 2 : 3;
                int rows = (items.size() + cols - 1) / cols;
                int cell = 600;
                android.graphics.Bitmap out = android.graphics.Bitmap.createBitmap(
                        cols * cell, rows * cell, android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.Canvas canvas = new android.graphics.Canvas(out);
                canvas.drawColor(Color.BLACK);
                for (int i = 0; i < items.size(); i++) {
                    android.graphics.Bitmap b = getContentResolver().loadThumbnail(
                            items.get(i).uri, new android.util.Size(cell, cell), null);
                    if (b == null) continue;
                    int x = (i % cols) * cell, y = (i / cols) * cell;
                    android.graphics.Rect dst = new android.graphics.Rect(x, y, x + cell, y + cell);
                    int side = Math.min(b.getWidth(), b.getHeight());
                    android.graphics.Rect src = new android.graphics.Rect(
                            (b.getWidth() - side) / 2, (b.getHeight() - side) / 2,
                            (b.getWidth() + side) / 2, (b.getHeight() + side) / 2);
                    canvas.drawBitmap(b, src, dst, null);
                }
                android.content.ContentValues v = new android.content.ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME,
                        "GallaryCollage_" + System.currentTimeMillis() + ".jpg");
                v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                if (Build.VERSION.SDK_INT >= 29)
                    v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Gallary");
                android.net.Uri dest = getContentResolver().insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                try (java.io.OutputStream os = getContentResolver().openOutputStream(dest)) {
                    out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, os);
                }
                runOnUiThread(() -> {
                    Toast.makeText(this, "تم حفظ الكولاج في ألبوم Gallary", Toast.LENGTH_LONG).show();
                    clearSelection(); loadMedia();
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "تعذر صنع الكولاج", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void openSettings() {
        settingsOverlay.removeAllViews();
        settingsOverlay.setBackgroundColor(BG);
        settingsOverlay.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ScrollView scroll = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18), dp(20), dp(18), dp(28));
        scroll.addView(page);
        settingsOverlay.addView(scroll);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = new TextView(this);
        back.setText("›");
        back.setTextColor(TEXT);
        back.setTextSize(30);
        back.setGravity(Gravity.CENTER);
        back.setBackground(rounded(CARD, 14));
        back.setOnClickListener(v -> { settingsOverlay.setVisibility(View.GONE); refresh(); });
        header.addView(back, new LinearLayout.LayoutParams(dp(46), dp(46)));
        TextView title = new TextView(this);
        title.setText("  الإعدادات");
        title.setTextColor(TEXT);
        title.setTextSize(26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.setMargins(0, 0, 0, dp(20));
        page.addView(header, hp);

        boolean light = prefs().getBoolean("light", true);
        LinearLayout themeCard = settingsCard(page, "المظهر");
        chipRow(themeCard, new String[]{"فاتح", "داكن"}, light ? 0 : 1, idx -> {
            prefs().edit().putBoolean("light", idx == 0).apply();
            recreate();
        });
        LinearLayout accentCard = settingsCard(page, "لون التطبيق");
        chipRow(accentCard, new String[]{"أزرق بنفسجي", "وردي برتقالي", "أخضر سماوي", "ذهبي أحمر"},
                prefs().getInt("accent", 0), idx -> {
                    prefs().edit().putInt("accent", idx).apply();
                    updateTabs(); openSettings();
                });
        LinearLayout lockCard = settingsCard(page, "قفل التطبيق");
        chipRow(lockCard, new String[]{"مقفل", "بالبصمة"},
                prefs().getBoolean("appLock", false) ? 1 : 0, idx -> {
                    prefs().edit().putBoolean("appLock", idx == 1).apply();
                    openSettings();
                });
        LinearLayout backupCard = settingsCard(page, "نسخة احتياطية");
        TextView backupBtn = chip("نسخ المفضلة إلى Download/GallaryBackup", false, this::backupFavorites);
        backupCard.addView(backupBtn);
        TextView settingsBtn = chip("تصدير الإعدادات والمفضلة والمجلدات", false, () -> {
            try {
                java.io.File dir = new java.io.File(android.os.Environment.getExternalStoragePublicDirectory(
                        android.os.Environment.DIRECTORY_DOWNLOADS), "GallaryBackup");
                dir.mkdirs();
                java.io.File f = new java.io.File(dir, "gallary-settings.txt");
                java.io.FileWriter w = new java.io.FileWriter(f);
                w.write("favorites=" + prefs().getStringSet("favorites", new HashSet<>()) + "\n");
                w.write("customFolders=" + prefs().getStringSet("customFolders", new HashSet<>()) + "\n");
                w.write("hidden=" + prefs().getStringSet("hiddenBuckets", new HashSet<>()) + "\n");
                w.write("sortMode=" + prefs().getString("sortMode", "date") + "\n");
                w.close();
                Toast.makeText(this, "تم التصدير إلى Download/GallaryBackup", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "تعذر التصدير", Toast.LENGTH_SHORT).show();
            }
        });
        backupCard.addView(settingsBtn);
        LinearLayout photoCard = settingsCard(page, "أعمدة الصور");
        chipRow(photoCard, new String[]{"3", "4", "5"}, photoCols() - 3, idx -> {
            prefs().edit().putInt("photoCols", idx + 3).apply();
            openSettings();
        });
        LinearLayout albumCard = settingsCard(page, "أعمدة الألبومات");
        chipRow(albumCard, new String[]{"2", "3", "4"}, albumCols() - 2, idx -> {
            prefs().edit().putInt("albumCols", idx + 2).apply();
            openSettings();
        });
        LinearLayout hiddenCard = settingsCard(page, "المجلدات المخفية");
        Set<String> hidden = hiddenBuckets();
        if (hidden.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("ما فيه مجلدات مخفية.\nلإخفاء مجلد: ضغطة مطولة عليه في الألبومات.");
            empty.setTextColor(MUTED);
            empty.setTextSize(14);
            hiddenCard.addView(empty);
        } else {
            for (String bucket : hidden) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(6), 0, dp(6));
                TextView name = new TextView(this);
                name.setText(bucket);
                name.setTextColor(TEXT);
                name.setTextSize(16);
                row.addView(name, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                row.addView(chip("إظهار", false, () -> {
                    setBucketHidden(bucket, false);
                    openSettings();
                }));
                hiddenCard.addView(row);
            }
        }
        LinearLayout aboutCard = settingsCard(page, "عن التطبيق");
        TextView about = new TextView(this);
        about.setText("Gallary · النسخة 50.0\nاستوديو خاص بُني لعبودي.\nصورك تبقى على جوالك، بدون حسابات وبدون إنترنت.");
        about.setTextColor(MUTED);
        about.setTextSize(14);
        aboutCard.addView(about);
        settingsOverlay.setVisibility(View.VISIBLE);
    }

    // ---------- adapters ----------
    private class Row {
        String header;
        List<Integer> positions;
    }

    private String dateLabel(long seconds) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(seconds * 1000);
        Calendar today = Calendar.getInstance();
        Calendar yesterday = Calendar.getInstance();
        yesterday.add(Calendar.DAY_OF_YEAR, -1);
        if (sameDay(cal, today)) return "اليوم";
        if (sameDay(cal, yesterday)) return "أمس";
        if (cal.get(Calendar.YEAR) == today.get(Calendar.YEAR))
            return new SimpleDateFormat("d MMMM", new Locale("ar")).format(cal.getTime());
        return new SimpleDateFormat("d MMMM yyyy", new Locale("ar")).format(cal.getTime());
    }

    private boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    private class TimelineAdapter extends BaseAdapter implements android.widget.SectionIndexer {
        private final List<Row> rows = new ArrayList<>();
        private final int cols = photoCols();

        TimelineAdapter(boolean grouped) {
            if (!grouped) {
                for (int i = 0; i < shown.size(); i += cols) {
                    Row r = new Row();
                    r.positions = new ArrayList<>();
                    for (int j = i; j < Math.min(i + cols, shown.size()); j++) r.positions.add(j);
                    rows.add(r);
                }
                return;
            }
            String currentLabel = null;
            Row current = null;
            for (int i = 0; i < shown.size(); i++) {
                String label = dateLabel(shown.get(i).dateModified);
                if (!label.equals(currentLabel)) {
                    currentLabel = label;
                    Row h = new Row();
                    h.header = label;
                    rows.add(h);
                    current = null;
                }
                if (current == null || current.positions.size() >= cols) {
                    current = new Row();
                    current.positions = new ArrayList<>();
                    rows.add(current);
                }
                current.positions.add(i);
            }
        }

        public int getCount() { return rows.size(); }
        public Object getItem(int p) { return rows.get(p); }
        public Object[] getSections() {
            List<String> secs = new ArrayList<>();
            for (Row r : rows) if (r.header != null) secs.add(r.header);
            return secs.toArray(new String[0]);
        }
        public int getPositionForSection(int section) {
            int seen = -1;
            for (int i = 0; i < rows.size(); i++)
                if (rows.get(i).header != null && ++seen == section) return i;
            return 0;
        }
        public int getSectionForPosition(int position) {
            int seen = 0;
            for (int i = 0; i <= Math.min(position, rows.size() - 1); i++)
                if (rows.get(i).header != null) seen++;
            return Math.max(0, seen - 1);
        }
        public long getItemId(int p) { return p; }
        public int getViewTypeCount() { return 2; }
        public int getItemViewType(int p) { return rows.get(p).header != null ? 0 : 1; }

        public View getView(int pos, View convert, ViewGroup parent) {
            Row row = rows.get(pos);
            if (row.header != null) {
                TextView t;
                if (convert instanceof TextView) t = (TextView) convert;
                else {
                    t = new TextView(MainActivity.this);
                    t.setTextColor(TEXT);
                    t.setTextSize(17);
                    t.setTypeface(Typeface.DEFAULT_BOLD);
                    t.setPadding(dp(16), dp(18), dp(16), dp(8));
                }
                t.setText(row.header);
                final String label = row.header;
                t.setOnClickListener(v -> {
                    selecting = true;
                    int added = 0;
                    for (MediaItem m : shown)
                        if (dateLabel(m.dateModified).equals(label) && selected.add(m.id)) added++;
                    Toast.makeText(MainActivity.this,
                            "تم تحديد " + added + " عنصر من " + label,
                            Toast.LENGTH_SHORT).show();
                    refresh();
                });
                return t;
            }
            LinearLayout line;
            if (convert instanceof LinearLayout) line = (LinearLayout) convert;
            else {
                line = new LinearLayout(MainActivity.this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                line.setPadding(0, dp(1), 0, dp(1));
                for (int i = 0; i < cols; i++) line.addView(makeCell());
            }
            int cellW = (parent.getWidth() - dp(2)) / cols;
            for (int i = 0; i < cols; i++) {
                FrameLayout cell = (FrameLayout) line.getChildAt(i);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cellW, cellW);
                lp.setMargins(dp(1), 0, dp(1), 0);
                cell.setLayoutParams(lp);
                if (i < row.positions.size()) {
                    cell.setVisibility(View.VISIBLE);
                    bindCell(cell, row.positions.get(i), cellW);
                } else cell.setVisibility(View.INVISIBLE);
            }
            return line;
        }

        private FrameLayout makeCell() {
            FrameLayout cell = new FrameLayout(MainActivity.this);
            cell.setBackground(rounded(CARD, 4));
            ImageView iv = new ImageView(MainActivity.this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            roundClip(iv, 4);
            cell.addView(iv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            TextView badge = new TextView(MainActivity.this);
            badge.setTextColor(Color.WHITE);
            badge.setTextSize(11);
            badge.setBackground(rounded(0xAA000000, 10));
            badge.setPadding(dp(7), dp(3), dp(7), dp(3));
            FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bp.gravity = Gravity.BOTTOM | Gravity.START;
            bp.setMargins(dp(6), dp(6), dp(6), dp(6));
            cell.addView(badge, bp);
            TextView check = new TextView(MainActivity.this);
            check.setText("✓");
            check.setTextColor(Color.WHITE);
            check.setTextSize(15);
            check.setGravity(Gravity.CENTER);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(ACCENT);
            check.setBackground(d);
            FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(dp(26), dp(26));
            cp.gravity = Gravity.TOP | Gravity.END;
            cp.setMargins(dp(6), dp(6), dp(6), dp(6));
            cell.addView(check, cp);
            return cell;
        }

        private void bindCell(FrameLayout cell, int position, int cellW) {
            MediaItem m = shown.get(position);
            ImageView iv = (ImageView) cell.getChildAt(0);
            TextView badge = (TextView) cell.getChildAt(1);
            TextView check = (TextView) cell.getChildAt(2);
            ThumbLoader.load(MainActivity.this, m, iv, Math.max(cellW, 200));
            if (m.isVideo) {
                badge.setVisibility(View.VISIBLE);
                badge.setText("▶ " + formatDuration(m.duration));
            } else badge.setVisibility(View.GONE);
            check.setVisibility(selecting && selected.contains(m.id) ? View.VISIBLE : View.GONE);
            cell.setAlpha(selecting && !selected.contains(m.id) ? 0.55f : 1f);
            Anim.press(cell);
            cell.setOnClickListener(v -> onMediaClick(position));
            cell.setOnLongClickListener(v -> onMediaLongClick(position));
        }
    }

    private class AlbumAdapter extends BaseAdapter {
        public int getCount() { return albums.size(); }
        public Object getItem(int p) { return albums.get(p); }
        public long getItemId(int p) { return p; }
        public View getView(int pos, View convert, ViewGroup parent) {
            LinearLayout cell;
            FrameLayout cover;
            ImageView iv;
            TextView name, count, check;
            if (convert instanceof LinearLayout) {
                cell = (LinearLayout) convert;
                cover = (FrameLayout) cell.getChildAt(0);
                iv = (ImageView) cover.getChildAt(0);
                check = (TextView) cover.getChildAt(1);
                name = (TextView) cell.getChildAt(1);
                count = (TextView) cell.getChildAt(2);
            } else {
                cell = new LinearLayout(MainActivity.this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setElevation(dp(3));
                cover = new FrameLayout(MainActivity.this);
                iv = new ImageView(MainActivity.this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setBackground(rounded(CARD, 12));
                roundClip(iv, 12);
                cover.addView(iv, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                check = new TextView(MainActivity.this);
                check.setText("\u2713");
                check.setTextColor(Color.WHITE);
                check.setTextSize(16);
                check.setGravity(Gravity.CENTER);
                GradientDrawable cd = new GradientDrawable(
                        GradientDrawable.Orientation.LEFT_RIGHT, accentPair());
                cd.setShape(GradientDrawable.OVAL);
                cd.setStroke(dp(2), Color.WHITE);
                check.setBackground(cd);
                FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(dp(30), dp(30));
                cp.gravity = Gravity.TOP | Gravity.END;
                cp.setMargins(dp(8), dp(8), dp(8), dp(8));
                cover.addView(check, cp);
                GradientDrawable coverBorder = new GradientDrawable();
                coverBorder.setColor(0x00000000);
                coverBorder.setCornerRadius(dp(12));
                coverBorder.setStroke(dp(1), 0x26FFFFFF);
                cover.setForeground(coverBorder);
                cell.addView(cover);
                name = new TextView(MainActivity.this);
                name.setTextColor(TEXT);
                name.setTextSize(15);
                name.setTypeface(Typeface.DEFAULT_BOLD);
                name.setMaxLines(1);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                name.setPadding(dp(2), dp(7), dp(2), 0);
                cell.addView(name);
                count = new TextView(MainActivity.this);
                count.setTextColor(MUTED);
                count.setTextSize(12);
                count.setPadding(dp(2), 0, dp(2), dp(4));
                cell.addView(count);
            }
            int cols = albumCols();
            int w = (parent.getWidth() - dp(24) - dp(8) * (cols - 1)) / cols;
            if (w > 0) {
                cell.setLayoutParams(new GridView.LayoutParams(w, (int) (w * 1.05f) + dp(50)));
                cover.setLayoutParams(new LinearLayout.LayoutParams(w, (int) (w * 1.05f)));
            }
            Map.Entry<String, List<MediaItem>> e = albums.get(pos);
            name.setText(e.getKey());
            count.setText(e.getValue().size() + " عنصر");
            if (!e.getValue().isEmpty())
                ThumbLoader.load(MainActivity.this, e.getValue().get(0), iv, Math.max(w, 300));
            boolean picked = selectedAlbums.contains(e.getKey());
            check.setVisibility(picked ? View.VISIBLE : View.GONE);
            cell.setAlpha(pos == dragAlbumPos ? 0.45f : albumSelecting && !picked ? 0.85f : 1f);
            Anim.press(cell);
            return cell;
        }
    }

}
