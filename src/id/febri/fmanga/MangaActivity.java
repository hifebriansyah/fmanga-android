package id.febri.fmanga;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class MangaActivity extends Activity {
    private static class ChapterItem {
        long id;
        double number;
        String title;
        String scanlator;
        boolean isRead;
        boolean isDownloaded;
    }

    private long mangaId;
    private String mangaTitle;
    private boolean inLibrary = false;
    private boolean sortDesc = true;

    private final List<ChapterItem> chapters = new ArrayList<>();
    private ChapterAdapter adapter;

    private ImageView coverView;
    private TextView titleView;
    private TextView metaView;
    private TextView descView;
    private ImageView libBtn;
    private PullToRefreshLayout pullRefresh;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ApiClient.applyFullscreen(this);
        mangaId = getIntent().getLongExtra("manga_id", -1);
        mangaTitle = getIntent().getStringExtra("manga_title");
        if (mangaTitle == null) mangaTitle = "Manga";

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0F172A"));

        // Top Bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Color.parseColor("#0F172A"));
        topBar.setPadding(dp(10), dp(12), dp(12), dp(10));

        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_arrow_left);
        back.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int bp = dp(8);
        back.setPadding(bp, bp, bp, bp);
        back.setOnClickListener(v -> finish());
        topBar.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));

        View spacer = new View(this);
        topBar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        ImageView downloadBtn = new ImageView(this);
        downloadBtn.setImageResource(R.drawable.ic_download);
        downloadBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        downloadBtn.setPadding(bp, bp, bp, bp);
        downloadBtn.setOnClickListener(v -> showDownloadDialog());
        topBar.addView(downloadBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));

        ImageView sortBtn = new ImageView(this);
        sortBtn.setImageResource(R.drawable.ic_arrow_up_down);
        sortBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        sortBtn.setPadding(bp, bp, bp, bp);
        sortBtn.setOnClickListener(v -> {
            sortDesc = !sortDesc;
            Collections.reverse(chapters);
            adapter.notifyDataSetChanged();
        });
        topBar.addView(sortBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));

        libBtn = new ImageView(this);
        libBtn.setImageResource(R.drawable.ic_bookmark);
        libBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        libBtn.setPadding(bp, bp, bp, bp);
        libBtn.setOnClickListener(v -> toggleLibrary());
        topBar.addView(libBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));
        root.addView(topBar);

        // Header card (cover left, title + meta + desc in right column)
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setPadding(dp(12), dp(12), dp(12), dp(12));
        GradientDrawable hdrBg = ApiClient.roundedBg(Color.TRANSPARENT, dp(12));
        hdrBg.setStroke(dp(1), Color.parseColor("#6D28D9"));
        header.setBackground(hdrBg);

        coverView = new ImageView(this);
        coverView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverView.setBackgroundColor(Color.parseColor("#334155"));
        ApiClient.clipRounded(coverView, dp(8));
        header.addView(coverView, new LinearLayout.LayoutParams(dp(95), dp(135)));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(12), 0, 0, 0);

        titleView = new TextView(this);
        titleView.setText(mangaTitle);
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(16f);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        info.addView(titleView);

        metaView = new TextView(this);
        metaView.setTextColor(Color.parseColor("#94A3B8"));
        metaView.setTextSize(12f);
        metaView.setPadding(0, dp(4), 0, dp(6));
        info.addView(metaView);

        descView = new TextView(this);
        descView.setTextColor(Color.parseColor("#CBD5E1"));
        descView.setTextSize(12f);
        descView.setMaxLines(4);
        descView.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(descView);

        header.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams hdrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hdrLp.setMargins(dp(12), dp(4), dp(12), dp(8));
        root.addView(header, hdrLp);

        ListView listView = new ListView(this);
        adapter = new ChapterAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((p, v, pos, id) -> openChapter(pos));
        pullRefresh = new PullToRefreshLayout(this, listView, () -> loadChapters(true));
        root.addView(pullRefresh, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        ApiClient.applyFullscreen(this);
        loadDetails();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadChapters(false);
    }

    private void loadDetails() {
        String base = ApiClient.getBaseUrl(this);
        ApiClient.loadImage(base + "/api/v1/manga/" + mangaId + "/cover", coverView, dp(120));
        ApiClient.EXEC.execute(() -> {
            try {
                String resp = ApiClient.request("GET", base + "/api/v1/manga/" + mangaId, null);
                JSONObject o = new JSONObject(resp);
                String t = o.optString("title", mangaTitle);
                String desc = o.optString("description", "");
                String status = o.optString("status", "");
                boolean inLib = o.optBoolean("inLibrary", false);
                JSONArray authors = o.optJSONArray("authors");
                String author = (authors != null && authors.length() > 0) ? authors.optString(0, "") : "";
                ApiClient.MAIN.post(() -> {
                    mangaTitle = t;
                    titleView.setText(t);
                    metaView.setText((author.isEmpty() ? "" : author + " • ") + status);
                    descView.setText(desc);
                    inLibrary = inLib;
                    updateLibBtn();
                });
            } catch (Exception ignored) {
            }
        });
        loadChapters(false);
    }

    private void loadChapters(boolean forceRefresh) {
        String base = ApiClient.getBaseUrl(this);
        String url = base + "/api/v1/manga/" + mangaId + "/chapters" + (forceRefresh ? "?refresh=true" : "");
        ApiClient.EXEC.execute(() -> {
            try {
                String resp = ApiClient.request("GET", url, null);
                JSONArray arr = new JSONArray(resp);
                List<ChapterItem> list = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    ChapterItem c = new ChapterItem();
                    c.id = o.getLong("id");
                    c.number = o.optDouble("chapter_number", i + 1);
                    c.title = o.optString("title", "");
                    c.isRead = o.optBoolean("isRead", false);
                    c.isDownloaded = o.optBoolean("isDownloaded", false);
                    JSONArray scans = o.optJSONArray("scanlators");
                    c.scanlator = (scans != null && scans.length() > 0) ? scans.optString(0, "") : "";
                    list.add(c);
                }
                if (!sortDesc) Collections.reverse(list);
                ApiClient.MAIN.post(() -> {
                    pullRefresh.setRefreshing(false);
                    chapters.clear();
                    chapters.addAll(list);
                    adapter.notifyDataSetChanged();
                });
            } catch (Exception e) {
                ApiClient.MAIN.post(() -> {
                    pullRefresh.setRefreshing(false);
                    Toast.makeText(this, "Chapters error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void toggleLibrary() {
        String base = ApiClient.getBaseUrl(this);
        boolean target = !inLibrary;
        libBtn.setEnabled(false);
        ApiClient.EXEC.execute(() -> {
            try {
                if (target) {
                    JSONObject body = new JSONObject();
                    body.put("mangaId", mangaId);
                    ApiClient.request("POST", base + "/api/v1/library", body.toString());
                } else {
                    ApiClient.request("DELETE", base + "/api/v1/library/" + mangaId, null);
                }
                ApiClient.MAIN.post(() -> {
                    inLibrary = target;
                    updateLibBtn();
                    libBtn.setEnabled(true);
                });
            } catch (Exception e) {
                ApiClient.MAIN.post(() -> {
                    libBtn.setEnabled(true);
                    Toast.makeText(this, "Library update failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void showDownloadDialog() {
        if (chapters.isEmpty()) {
            Toast.makeText(this, "No chapters to download.", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Download Chapters")
                .setItems(new String[]{"Unread Chapters", "All Chapters"}, (d, which) -> queueDownloads(which == 0))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void queueDownloads(boolean unreadOnly) {
        List<Long> ids = new ArrayList<>();
        for (ChapterItem c : chapters) {
            if (c.isDownloaded) continue;
            if (unreadOnly && c.isRead) continue;
            ids.add(c.id);
        }
        if (ids.isEmpty()) {
            Toast.makeText(this, "Nothing new to download.", Toast.LENGTH_SHORT).show();
            return;
        }
        String base = ApiClient.getBaseUrl(this);
        ApiClient.EXEC.execute(() -> {
            try {
                JSONArray arr = new JSONArray();
                for (Long id : ids) arr.put(id);
                JSONObject body = new JSONObject();
                body.put("chapterIds", arr);
                ApiClient.request("POST", base + "/api/v1/downloads", body.toString());
                ApiClient.request("POST", base + "/api/v1/downloads/start", "{}");
                ApiClient.MAIN.post(() -> Toast.makeText(this,
                        "Queued " + ids.size() + " chapter(s) on server", Toast.LENGTH_SHORT).show());
            } catch (Exception e) {
                ApiClient.MAIN.post(() -> Toast.makeText(this,
                        "Download failed: " + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void updateLibBtn() {
        libBtn.setImageResource(inLibrary ? R.drawable.ic_bookmark_filled : R.drawable.ic_bookmark);
    }

    private void openChapter(int pos) {
        long[] ids = new long[chapters.size()];
        String[] names = new String[chapters.size()];
        for (int i = 0; i < chapters.size(); i++) {
            ids[i] = chapters.get(i).id;
            names[i] = formatChapterTitle(chapters.get(i));
        }
        Intent intent = new Intent(this, ReaderActivity.class);
        intent.putExtra("chapter_ids", ids);
        intent.putExtra("chapter_names", names);
        intent.putExtra("index", pos);
        intent.putExtra("manga_title", mangaTitle);
        startActivity(intent);
    }

    private String formatChapterTitle(ChapterItem c) {
        String num = (c.number == Math.floor(c.number))
                ? String.valueOf((long) c.number)
                : String.valueOf(c.number);
        return (c.title == null || c.title.isEmpty())
                ? ("Chapter " + num)
                : ("Ch. " + num + " - " + c.title);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) ApiClient.applyFullscreen(this);
    }

    private class ChapterAdapter extends BaseAdapter {
        @Override public int getCount() { return chapters.size(); }
        @Override public Object getItem(int pos) { return chapters.get(pos); }
        @Override public long getItemId(int pos) { return chapters.get(pos).id; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            LinearLayout row;
            TextView t1;
            TextView t2;
            if (convertView == null) {
                row = new LinearLayout(MangaActivity.this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(14), dp(12), dp(14), dp(12));
                t1 = new TextView(MangaActivity.this);
                t1.setTextSize(14f);
                t2 = new TextView(MangaActivity.this);
                t2.setTextSize(11f);
                t2.setTextColor(Color.parseColor("#64748B"));
                row.addView(t1);
                row.addView(t2);
                row.setTag(new TextView[]{t1, t2});
            } else {
                row = (LinearLayout) convertView;
                TextView[] tags = (TextView[]) row.getTag();
                t1 = tags[0];
                t2 = tags[1];
            }
            ChapterItem c = chapters.get(pos);
            t1.setText(formatChapterTitle(c));
            t1.setTextColor(Color.parseColor(c.isRead ? "#64748B" : "#F1F5F9"));
            String sub = c.scanlator;
            if (c.isDownloaded) sub = (sub.isEmpty() ? "" : sub + " • ") + "Downloaded";
            t2.setText(sub);
            t2.setVisibility(sub.isEmpty() ? View.GONE : View.VISIBLE);
            return row;
        }
    }
}
