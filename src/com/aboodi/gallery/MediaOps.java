package com.aboodi.gallery;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.provider.Settings;

import java.util.List;

/** Trash/restore/delete without the system popup when MANAGE_MEDIA is granted. */
public class MediaOps {
    public static boolean canManage(Context ctx) {
        return Build.VERSION.SDK_INT >= 31 && MediaStore.canManageMedia(ctx);
    }

    public static Intent manageMediaIntent(Context ctx) {
        Intent i = new Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA);
        i.setData(Uri.parse("package:" + ctx.getPackageName()));
        return i;
    }

    /** Returns true if done silently. */
    public static boolean setTrashed(Context ctx, List<MediaItem> items, boolean trashed) {
        if (Build.VERSION.SDK_INT < 30) return false;
        if (!canManage(ctx)) return false;
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.IS_TRASHED, trashed ? 1 : 0);
            int changed = 0;
            for (MediaItem m : items)
                changed += ctx.getContentResolver().update(m.uri, v, null, null);
            // Only claim success if MediaStore actually changed every row.
            // Otherwise callers fall back to createTrashRequest, which is
            // silent (no dialog) when MANAGE_MEDIA is granted.
            return changed >= items.size();
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean deleteForever(Context ctx, MediaItem m) {
        if (!canManage(ctx)) return false;
        try {
            return ctx.getContentResolver().delete(m.uri, null, null) > 0;
        } catch (Exception e) {
            return false;
        }
    }
}
