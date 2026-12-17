package com.aboodi.gallery;
import android.net.Uri;
import java.util.ArrayList;
import java.util.List;

public class MediaItem {
    public long id;
    public Uri uri;
    public boolean isVideo;
    public String bucket;
    public String name;
    public long dateModified; // seconds
    public long duration; // ms
    public long size;
    public int width;
    public int height;

    public static List<MediaItem> all = new ArrayList<>();
    public static List<MediaItem> current = new ArrayList<>();
}
