from pathlib import Path

p = next(Path("source").rglob("MainActivity.java"))
s = p.read_text(encoding="utf-8")

def replace_once(old, new, label):
    global s
    n = s.count(old)
    if n != 1:
        raise SystemExit(f"{label}: expected one match, found {n}")
    s = s.replace(old, new, 1)

replace_once(
'''        String[] labels = {"حذف", "مشاركة", "الكل", "\\u22ee"};''',
'''        String[] labels = tab == 5
                ? new String[]{"استعادة", "حذف نهائي", "الكل", "\\u22ee"}
                : new String[]{"حذف", "مشاركة", "الكل", "\\u22ee"};''',
"trash selection labels")

replace_once(
'''                if (idx == 0) trashSelected();
                else if (idx == 1) shareSelected();
                else if (idx == 2) {''',
'''                if (idx == 0) {
                    if (tab == 5) restoreSelectedTrash(); else trashSelected();
                }
                else if (idx == 1) {
                    if (tab == 5) deleteSelectedTrashForever(); else shareSelected();
                }
                else if (idx == 2) {''',
"selection actions")

replace_once(
'''    private void onMediaClick(int pos) {
        if (tab == 5) { trashItemActions(shown.get(pos)); return; }
        if (selecting) {''',
'''    private void onMediaClick(int pos) {
        if (tab == 5 && !selecting) { trashItemActions(shown.get(pos)); return; }
        if (selecting) {''',
"trash click selection")

replace_once(
'''    private boolean onMediaLongClick(int pos) {
        if (tab == 5) return true;
        if (!selecting) {''',
'''    private boolean onMediaLongClick(int pos) {
        if (!selecting) {''',
"trash long press selection")

insert_before = '''    private void trashItemActions(MediaItem m) {'''
methods = '''    private void restoreSelectedTrash() {
        List<MediaItem> items = selectedItems();
        if (items.isEmpty()) return;
        LinearLayout panel = showSheet("استعادة " + items.size() + " عنصر؟");
        addSheetRow(panel, "استعادة العناصر المحددة", () -> {
            if (MediaOps.setTrashed(this, items, false)) {
                Toast.makeText(this, "تمت استعادة " + items.size() + " عنصر", Toast.LENGTH_LONG).show();
                clearSelection();
                loadMedia();
                openTrash();
                return;
            }
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    List<Uri> uris = new ArrayList<>();
                    for (MediaItem m : items) uris.add(m.uri);
                    PendingIntent pi = MediaStore.createTrashRequest(getContentResolver(), uris, false);
                    clearSelection();
                    startIntentSenderForResult(pi.getIntentSender(), 45, null, 0, 0, 0);
                    return;
                } catch (Exception ignored) {}
            }
            Toast.makeText(this, "تعذرت استعادة بعض العناصر", Toast.LENGTH_LONG).show();
            openTrash();
        });
        addSheetRow(panel, "إلغاء", () -> {});
    }

    private void deleteSelectedTrashForever() {
        List<MediaItem> items = selectedItems();
        if (items.isEmpty()) return;
        LinearLayout panel = showSheet("حذف " + items.size() + " عنصر نهائيًا؟");
        addSheetRow(panel, "حذف نهائي · لا يمكن التراجع", () -> {
            List<Uri> failed = new ArrayList<>();
            int deleted = 0;
            for (MediaItem m : items) {
                if (MediaOps.deleteForever(this, m)) deleted++;
                else failed.add(m.uri);
            }
            clearSelection();
            if (!failed.isEmpty() && Build.VERSION.SDK_INT >= 30) {
                try {
                    PendingIntent pi = MediaStore.createDeleteRequest(getContentResolver(), failed);
                    Toast.makeText(this, "تم حذف " + deleted + "، ويتطلب الباقي تأكيد النظام", Toast.LENGTH_LONG).show();
                    startIntentSenderForResult(pi.getIntentSender(), 46, null, 0, 0, 0);
                    return;
                } catch (Exception ignored) {}
            }
            Toast.makeText(this, "تم حذف " + deleted + " عنصر نهائيًا", Toast.LENGTH_LONG).show();
            loadMedia();
            openTrash();
        });
        addSheetRow(panel, "إلغاء", () -> {});
    }

'''
replace_once(insert_before, methods + insert_before, "bulk trash methods")

p.write_text(s, encoding="utf-8")
print("Patched", p)
