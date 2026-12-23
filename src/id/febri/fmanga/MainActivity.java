package id.febri.fmanga;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static class MangaItem {
        long id;
        long sourceId;
        String key;
        String title;
        String coverUrl;
        int unread;
    }

    private final List<MangaItem> myList = new ArrayList<>();
    private final List<MangaItem> todayList = new ArrayList<>();
    private final List<MangaItem> weekList = new ArrayList<>();
    private int activeTab = 0; // 0=My List, 1=Today, 2=This Week
    private boolean opening = false;

    private LibraryGridAdapter adMy, adToday, adWeek;
    private PullToRefreshLayout prMy, prToday, prWeek;
    private SwipePager pager;
    private TextView tabMy, tabToday, tabWeek, diskBadge, statusText;
    private ImageView loaderView;
    private ObjectAnimator loaderAnim;
    private String diskTooltip = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0F172A"));

        // Top Bar (seamless with background)
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Color.parseColor("#0F172A"));
        topBar.setPadding(dp(16), dp(14), dp(10), dp(12));

        ImageView logoView = new ImageView(this);
        logoView.setImageResource(R.mipmap.ic_launcher);
        logoView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ApiClient.clipRounded(logoView, dp(8));
        topBar.addView(logoView, new LinearLayout.LayoutParams(dp(32), dp(32)));

        View titleSpacer = new View(this);
        topBar.addView(titleSpacer, new LinearLayout.LayoutParams(0, 1, 1f));

        diskBadge = new TextView(this);
        diskBadge.setText("--%");
        diskBadge.setTextColor(Color.parseColor("#F1F5F9"));
        diskBadge.setTextSize(11f);
        diskBadge.setTypeface(Typeface.DEFAULT_BOLD);
        diskBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable dBg = new GradientDrawable();
        dBg.setColor(Color.TRANSPARENT);
        dBg.setCornerRadius(dp(99));
        dBg.setStroke(dp(1), Color.parseColor("#6D28D9"));
        diskBadge.setBackground(dBg);
        diskBadge.setOnClickListener(v -> {
            if (!diskTooltip.isEmpty()) Toast.makeText(this, diskTooltip, Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.setMargins(0, 0, dp(6), 0);
        topBar.addView(diskBadge, dLp);

        ImageView gearBtn = makeIconBtn(R.drawable.ic_settings);
        gearBtn.setOnClickListener(v -> showSettingsDialog());
        topBar.addView(gearBtn);

        ImageView searchBtn = makeIconBtn(R.drawable.ic_search);
        searchBtn.setOnClickListener(v -> {
            startActivity(new Intent(this, SearchActivity.class));
            overridePendingTransition(R.anim.slide_in_bottom, R.anim.hold);
        });
        topBar.addView(searchBtn);
        root.addView(topBar);

        // Tabs
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(12), dp(4), dp(12), dp(6));
        tabMy = makeTab("My List", 0);
        tabToday = makeTab("Today", 1);
        tabWeek = makeTab("This Week", 2);
        tabs.addView(tabMy, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tabs.addView(tabToday, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tabs.addView(tabWeek, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(tabs);

        statusText = new TextView(this);
        statusText.setTextColor(Color.parseColor("#94A3B8"));
        statusText.setTextSize(12f);
        statusText.setPadding(dp(14), dp(4), dp(14), dp(4));
        statusText.setVisibility(View.GONE);
        root.addView(statusText);

        pager = new SwipePager(this);
        adMy = new LibraryGridAdapter(myList);
        adToday = new LibraryGridAdapter(todayList);
        adWeek = new LibraryGridAdapter(weekList);
        prMy = makeTabPage(myList, adMy);
        prToday = makeTabPage(todayList, adToday);
        prWeek = makeTabPage(weekList, adWeek);
        pager.addView(prMy);
        pager.addView(prToday);
        pager.addView(prWeek);
        pager.setOnPageChangeListener(page -> {
            activeTab = page;
            updateTabsUI();
        });
        FrameLayout contentWrap = new FrameLayout(this);
        contentWrap.addView(pager, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        loaderView = new ImageView(this);
        loaderView.setImageResource(R.drawable.ic_loader);
        loaderView.setColorFilter(Color.parseColor("#6D28D9"));
        loaderView.setVisibility(View.GONE);
        contentWrap.addView(loaderView, new FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER));

        loaderAnim = ObjectAnimator.ofFloat(loaderView, "rotation", 0f, 360f);
        loaderAnim.setDuration(850);
        loaderAnim.setRepeatCount(ValueAnimator.INFINITE);
        loaderAnim.setInterpolator(new LinearInterpolator());

        root.addView(contentWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        ApiClient.applyFullscreen(this);
        updateTabsUI();
        loadAll();
    }

    @Override
    protected void onResume() {
        super.onResume();
        opening = false;
        loadAll();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) ApiClient.applyFullscreen(this);
    }

    private PullToRefreshLayout makeTabPage(List<MangaItem> list, LibraryGridAdapter ad) {
        GridView grid = new GridView(this);
        grid.setNumColumns(2);
        grid.setHorizontalSpacing(dp(10));
        grid.setVerticalSpacing(dp(12));
        grid.setPadding(dp(12), dp(8), dp(12), dp(12));
        grid.setClipToPadding(false);
        grid.setAdapter(ad);
        grid.setOnItemClickListener((p, v, pos, id) -> openManga(list.get(pos)));
        return new PullToRefreshLayout(this, grid, this::loadAll);
    }

    private TextView makeTab(String label, int idx) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(8), dp(8), dp(8), dp(8));
        tv.setTextSize(13f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setOnClickListener(v -> {
            activeTab = idx;
            updateTabsUI();
            pager.setCurrentPage(idx, true);
        });
        return tv;
    }

    private void updateTabsUI() {
        TextView[] arr = {tabMy, tabToday, tabWeek};
        for (int i = 0; i < arr.length; i++) {
            boolean act = (i == activeTab);
            arr[i].setTextColor(act ? Color.WHITE : Color.parseColor("#94A3B8"));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(8));
            bg.setColor(act ? Color.parseColor("#6D28D9") : Color.TRANSPARENT);
            arr[i].setBackground(bg);
        }
    }

    private void showLoader(boolean show) {
        if (show) {
            loaderView.setVisibility(View.VISIBLE);
            if (!loaderAnim.isRunning()) loaderAnim.start();
        } else {
            loaderAnim.cancel();
            loaderView.setVisibility(View.GONE);
        }
    }

    private void loadAll() {
        setStatus(null);
        if (myList.isEmpty() && todayList.isEmpty() && weekList.isEmpty()) {
            showLoader(true);
        }
        ApiClient.EXEC.execute(() -> {
            try {
                String base = ApiClient.getBaseUrl(this);
                List<MangaItem> mList = parseEntries(base, new JSONObject(ApiClient.request("GET", base + "/api/v1/library", null)).optJSONArray("entries"), 0, 0);
                List<MangaItem> tList = new ArrayList<>();
                List<MangaItem> wList = new ArrayList<>();
                try {
                    JSONArray hot = new JSONObject(ApiClient.request("GET", base + "/api/v1/sources/7/listings/hot?page=1", null)).optJSONArray("entries");
                    List<MangaItem> allHot = parseEntries(base, hot, 7, 20);
                    for (int i = 0; i < allHot.size(); i++) {
                        if (i < 10) tList.add(allHot.get(i));
                        else wList.add(allHot.get(i));
                    }
                } catch (Exception ignored) {}

                try {
                    String diskUrl = base.replace(":3000", ":3002") + "/api/disk";
                    JSONObject disk = new JSONObject(ApiClient.request("GET", diskUrl, null));
                    int pct = disk.optInt("freePercent", 0);
                    double freeGB = disk.optDouble("freeBytes", 0) / (1024.0 * 1024.0 * 1024.0);
                    double totGB = disk.optDouble("totalBytes", 0) / (1024.0 * 1024.0 * 1024.0);
                    final String fTip = String.format("HDD Free: %.1f / %.1f GB (%d%%)", freeGB, totGB, pct);
                    final String fPct = pct + "%";
                    ApiClient.MAIN.post(() -> {
                        diskBadge.setText(fPct);
                        diskTooltip = fTip;
                        int borderCol = pct < 10 ? Color.parseColor("#EF4444") : pct < 30 ? Color.parseColor("#F59E0B") : Color.parseColor("#6D28D9");
                        int txtCol = pct < 10 ? Color.parseColor("#FCA5A5") : pct < 30 ? Color.parseColor("#FCD34D") : Color.parseColor("#F1F5F9");
                        GradientDrawable dBg2 = new GradientDrawable();
                        dBg2.setColor(Color.TRANSPARENT);
                        dBg2.setCornerRadius(dp(99));
                        dBg2.setStroke(dp(1), borderCol);
                        diskBadge.setBackground(dBg2);
                        diskBadge.setTextColor(txtCol);
                    });
                } catch (Exception ignored) {}

                final List<MangaItem> fM = mList, fT = tList, fW = wList;
                ApiClient.MAIN.post(() -> {
                    showLoader(false);
                    prMy.setRefreshing(false);
                    prToday.setRefreshing(false);
                    prWeek.setRefreshing(false);
                    myList.clear(); myList.addAll(fM);
                    todayList.clear(); todayList.addAll(fT);
                    weekList.clear(); weekList.addAll(fW);
                    adMy.notifyDataSetChanged();
                    adToday.notifyDataSetChanged();
                    adWeek.notifyDataSetChanged();
                    setStatus(null);
                });
            } catch (Exception e) {
                ApiClient.MAIN.post(() -> {
                    showLoader(false);
                    prMy.setRefreshing(false);
                    prToday.setRefreshing(false);
                    prWeek.setRefreshing(false);
                    setStatus("Cannot reach " + ApiClient.getBaseUrl(this) + " (" + e.getMessage() + ")");
                });
            }
        });
    }

    private List<MangaItem> parseEntries(String base, JSONArray arr, long defaultSourceId, int limit) {
        List<MangaItem> list = new ArrayList<>();
        if (arr == null) return list;
        int n = limit > 0 ? Math.min(limit, arr.length()) : arr.length();
        for (int i = 0; i < n; i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            MangaItem m = new MangaItem();
            m.id = o.isNull("id") ? -1 : o.optLong("id", -1);
            m.sourceId = o.optLong("sourceId", defaultSourceId);
            m.key = o.optString("key", "");
            m.title = o.optString("title", "Untitled");
            m.unread = o.optInt("unreadCount", 0);
            String rawCover = o.optString("cover", "");
            if (m.id > 0) {
                m.coverUrl = base + "/api/v1/manga/" + m.id + "/cover";
            } else if (!rawCover.isEmpty()) {
                if (rawCover.startsWith("/")) {
                    m.coverUrl = base + rawCover;
                } else {
                    try {
                        m.coverUrl = base + "/api/v1/sources/" + m.sourceId + "/image?url=" + URLEncoder.encode(rawCover, "UTF-8");
                    } catch (Exception e) {
                        m.coverUrl = "";
                    }
                }
            } else {
                m.coverUrl = "";
            }
            list.add(m);
        }
        return list;
    }

    private void openManga(MangaItem item) {
        if (opening) return;
        if (item.id > 0) {
            Intent i = new Intent(this, MangaActivity.class);
            i.putExtra("manga_id", item.id);
            i.putExtra("manga_title", item.title);
            startActivity(i);
            return;
        }
        opening = true;
        setStatus("Opening " + item.title + "...");
        ApiClient.EXEC.execute(() -> {
            String base = ApiClient.getBaseUrl(this);
            long resolvedId = -1;
            String usedSource = "";
            Exception lastErr = null;

            // 1. Try card's own source directly (Weeb Central 7 or Asura Scans 2)
            try {
                JSONObject body = new JSONObject();
                body.put("sourceId", item.sourceId);
                body.put("mangaKey", item.key);
                body.put("title", item.title);
                String resp = ApiClient.request("POST", base + "/api/v1/manga", body.toString());
                long id = new JSONObject(resp).getLong("id");
                String chResp = ApiClient.request("GET", base + "/api/v1/manga/" + id + "/chapters", null);
                if (new JSONArray(chResp).length() > 0) {
                    resolvedId = id;
                }
            } catch (Exception e) {
                lastErr = e;
            }

            // 2. Fallback across other sources if primary failed
            if (resolvedId <= 0) {
                long[] preferred = {7L, 2L, 6L, 3L, 13L, 9L};
                String[] prefNames = {"Weeb Central", "Asura Scans", "TCB Scans", "Flame Comics", "WEBTOON", "MangaDex"};
                for (int fi = 0; fi < preferred.length; fi++) {
                    long sid = preferred[fi];
                    if (sid == item.sourceId) continue;
                    try {
                        JSONObject sBody = new JSONObject();
                        sBody.put("query", item.title);
                        sBody.put("page", 1);
                        String sResp = ApiClient.request("POST", base + "/api/v1/sources/" + sid + "/search", sBody.toString());
                        JSONArray entries = new JSONObject(sResp).optJSONArray("entries");
                        if (entries == null || entries.length() == 0) continue;
                        JSONObject best = entries.getJSONObject(0);
                        for (int j = 0; j < entries.length(); j++) {
                            JSONObject cand = entries.getJSONObject(j);
                            if (cand.optString("title", "").equalsIgnoreCase(item.title)) {
                                best = cand;
                                break;
                            }
                        }
                        long cid = best.isNull("id") ? -1 : best.optLong("id", -1);
                        if (cid <= 0) {
                            JSONObject mBody = new JSONObject();
                            mBody.put("sourceId", best.optLong("sourceId", sid));
                            mBody.put("mangaKey", best.optString("key", ""));
                            mBody.put("title", best.optString("title", item.title));
                            String mResp = ApiClient.request("POST", base + "/api/v1/manga", mBody.toString());
                            cid = new JSONObject(mResp).getLong("id");
                        }
                        String chResp = ApiClient.request("GET", base + "/api/v1/manga/" + cid + "/chapters", null);
                        if (new JSONArray(chResp).length() > 0) {
                            resolvedId = cid;
                            usedSource = prefNames[fi];
                            break;
                        }
                    } catch (Exception e) {
                        lastErr = e;
                    }
                }
            }

            final long finalId = resolvedId;
            final String finalSrc = usedSource;
            final Exception finalErr = lastErr;
            ApiClient.MAIN.post(() -> {
                opening = false;
                setStatus(null);
                if (finalId > 0) {
                    item.id = finalId;
                    if (!finalSrc.isEmpty()) {
                        Toast.makeText(this, "Loaded via " + finalSrc, Toast.LENGTH_SHORT).show();
                    }
                    Intent i = new Intent(this, MangaActivity.class);
                    i.putExtra("manga_id", finalId);
                    i.putExtra("manga_title", item.title);
                    startActivity(i);
                } else {
                    Toast.makeText(this, "Error: " + (finalErr != null ? finalErr.getMessage() : "No chapters found"), Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private void showSettingsDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), 0);
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setSingleLine(true);
        input.setText(ApiClient.getBaseUrl(this));
        input.setSelection(input.getText().length());
        box.addView(input);

        new AlertDialog.Builder(this)
                .setTitle("Sumidoku Server URL")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    ApiClient.setBaseUrl(this, input.getText().toString());
                    loadAll();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void setStatus(String msg) {
        if (msg == null || msg.isEmpty()) {
            statusText.setVisibility(View.GONE);
        } else {
            statusText.setText(msg);
            statusText.setVisibility(View.VISIBLE);
        }
    }

    private ImageView makeIconBtn(int resId) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(resId);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int p = dp(8);
        iv.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(36), dp(36));
        lp.setMargins(dp(4), 0, 0, 0);
        iv.setLayoutParams(lp);
        return iv;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private class LibraryGridAdapter extends BaseAdapter {
        private final List<MangaItem> items;
        LibraryGridAdapter(List<MangaItem> items) { this.items = items; }
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int pos) { return items.get(pos); }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            FrameLayout card;
            ImageView img;
            TextView titleTv;
            TextView badgeTv;
            if (convertView == null) {
                card = new FrameLayout(MainActivity.this);
                card.setBackground(ApiClient.roundedBg(Color.parseColor("#1E293B"), dp(12)));
                ApiClient.clipRounded(card, dp(12));

                img = new ImageView(MainActivity.this);
                img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                img.setBackgroundColor(Color.parseColor("#334155"));
                card.addView(img, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(275)));

                View grad = new View(MainActivity.this);
                GradientDrawable scrim = new GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{0x00000000, 0xCC000000});
                grad.setBackground(scrim);
                card.addView(grad, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(96), Gravity.BOTTOM));

                titleTv = new TextView(MainActivity.this);
                titleTv.setTextColor(Color.WHITE);
                titleTv.setTextSize(13.5f);
                titleTv.setTypeface(Typeface.DEFAULT_BOLD);
                titleTv.setMaxLines(2);
                titleTv.setEllipsize(TextUtils.TruncateAt.END);
                titleTv.setPadding(dp(10), dp(8), dp(10), dp(10));
                card.addView(titleTv, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM));

                badgeTv = new TextView(MainActivity.this);
                badgeTv.setTextColor(Color.WHITE);
                badgeTv.setTextSize(11f);
                badgeTv.setTypeface(Typeface.DEFAULT_BOLD);
                badgeTv.setPadding(dp(7), dp(3), dp(7), dp(3));
                badgeTv.setBackground(ApiClient.roundedBg(Color.parseColor("#6D28D9"), dp(6)));
                FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP | Gravity.START);
                blp.setMargins(dp(8), dp(8), 0, 0);
                card.addView(badgeTv, blp);

                card.setTag(new View[]{img, titleTv, badgeTv});
            } else {
                card = (FrameLayout) convertView;
                View[] tags = (View[]) card.getTag();
                img = (ImageView) tags[0];
                titleTv = (TextView) tags[1];
                badgeTv = (TextView) tags[2];
            }

            MangaItem item = items.get(pos);
            titleTv.setText(item.title);
            if (item.unread > 0) {
                badgeTv.setText(String.valueOf(item.unread));
                badgeTv.setVisibility(View.VISIBLE);
            } else {
                badgeTv.setVisibility(View.GONE);
            }
            ApiClient.loadImage(item.coverUrl, img, dp(200));
            return card;
        }
    }
}
