package id.febri.fmanga;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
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
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class SearchActivity extends Activity {
    private static class MangaItem {
        long id;
        long sourceId;
        String key;
        String title;
        String coverUrl;
        String sourceName;
        boolean isNsfw;
    }

    private static class SourceItem {
        long id;
        String name;
        boolean isNsfw;
        @Override public String toString() { return name; }
    }

    private final List<MangaItem> searchItems = new ArrayList<>();
    private final List<SourceItem> sources = new ArrayList<>();
    private final List<SourceItem> activeTargets = new ArrayList<>();
    private final Set<String> seenKeys = new HashSet<>();
    private SearchGridAdapter searchAdapter;
    private SourceItem selectedSource;

    private EditText searchInput;
    private TextView statusText;
    private ImageView loaderView;
    private ObjectAnimator loaderAnim;
    private PullToRefreshLayout pullRefresh;
    private int searchSeq = 0;
    private int currentPage = 1;
    private String currentQuery = "";
    private boolean loadingMore = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0F172A"));

        // Top bar with Back button
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Color.parseColor("#0F172A"));
        topBar.setPadding(dp(10), dp(12), dp(12), dp(10));

        ImageView backBtn = new ImageView(this);
        backBtn.setImageResource(R.drawable.ic_x);
        backBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int bp = dp(8);
        backBtn.setPadding(bp, bp, bp, bp);
        backBtn.setOnClickListener(v -> finish());
        topBar.addView(backBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));

        TextView title = new TextView(this);
        title.setText("Search");
        title.setTextColor(Color.WHITE);
        title.setTextSize(19f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        topBar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView filterBtn = new ImageView(this);
        filterBtn.setImageResource(R.drawable.ic_filter);
        filterBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        filterBtn.setPadding(bp, bp, bp, bp);
        filterBtn.setOnClickListener(v -> showSourcePicker());
        topBar.addView(filterBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));
        root.addView(topBar);

        // Search input + Go button
        LinearLayout searchBar = new LinearLayout(this);
        searchBar.setOrientation(LinearLayout.HORIZONTAL);
        searchBar.setPadding(dp(12), dp(4), dp(12), dp(6));
        searchBar.setGravity(Gravity.CENTER_VERTICAL);

        searchInput = new EditText(this);
        searchInput.setHint("Search manga...");
        searchInput.setHintTextColor(Color.parseColor("#64748B"));
        searchInput.setTextColor(Color.WHITE);
        searchInput.setTextSize(13f);
        searchInput.setGravity(Gravity.CENTER_VERTICAL);
        searchInput.setSingleLine(true);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchInput.setBackground(ApiClient.roundedBg(Color.parseColor("#1E293B"), dp(8)));
        searchInput.setPadding(dp(12), 0, dp(12), 0);
        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            runSearch();
            return true;
        });
        searchBar.addView(searchInput, new LinearLayout.LayoutParams(0, dp(36), 1f));

        ImageView goBtn = new ImageView(this);
        goBtn.setImageResource(R.drawable.ic_search);
        goBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int gp = dp(8);
        goBtn.setPadding(gp, gp, gp, gp);
        GradientDrawable goBg = new GradientDrawable();
        goBg.setColor(Color.parseColor("#6D28D9"));
        goBg.setCornerRadius(dp(8));
        goBtn.setBackground(goBg);
        goBtn.setOnClickListener(v -> runSearch());
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(36), dp(36));
        glp.setMargins(dp(8), 0, 0, 0);
        searchBar.addView(goBtn, glp);
        root.addView(searchBar);

        statusText = new TextView(this);
        statusText.setTextColor(Color.parseColor("#94A3B8"));
        statusText.setTextSize(12f);
        statusText.setPadding(dp(14), dp(4), dp(14), dp(4));
        statusText.setVisibility(View.GONE);
        root.addView(statusText);

        GridView grid = new GridView(this);
        grid.setNumColumns(2);
        grid.setHorizontalSpacing(dp(10));
        grid.setVerticalSpacing(dp(12));
        grid.setPadding(dp(12), dp(8), dp(12), dp(12));
        grid.setClipToPadding(false);
        searchAdapter = new SearchGridAdapter();
        grid.setAdapter(searchAdapter);
        grid.setOnItemClickListener((p, v, pos, id) -> openManga(searchItems.get(pos)));
        grid.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int scrollState) {}
            @Override
            public void onScroll(AbsListView view, int firstVisible, int visibleCount, int totalCount) {
                if (totalCount > 0 && firstVisible + visibleCount >= totalCount - 3
                        && !loadingMore && !activeTargets.isEmpty()) {
                    loadNextPage();
                }
            }
        });
        pullRefresh = new PullToRefreshLayout(this, grid, this::runSearch);
        FrameLayout contentWrap = new FrameLayout(this);
        contentWrap.addView(pullRefresh, new FrameLayout.LayoutParams(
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
        loadSources();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, R.anim.slide_out_bottom);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) ApiClient.applyFullscreen(this);
    }

    private void loadSources() {
        ApiClient.EXEC.execute(() -> {
            try {
                String resp = ApiClient.request("GET", ApiClient.getBaseUrl(this) + "/api/v1/sources", null);
                JSONArray arr = new JSONArray(resp);
                List<SourceItem> realSources = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    if (!o.optBoolean("enabled", true)) continue;
                    String key = o.optString("key", "");
                    if ("local.local".equals(key)) continue;
                    long sid = o.getLong("id");
                    if (sid == 5 || sid == 10 || sid == 11) continue;
                    SourceItem s = new SourceItem();
                    s.id = sid;
                    s.name = o.optString("name", key);
                    s.isNsfw = o.optInt("contentRating", 0) >= 2;
                    realSources.add(s);
                }
                Collections.sort(realSources, (a, b) -> a.name.compareToIgnoreCase(b.name));

                List<SourceItem> list = new ArrayList<>();
                SourceItem all = new SourceItem();
                all.id = -1;
                all.name = "All";
                list.add(all);

                SourceItem sfw = new SourceItem();
                sfw.id = -2;
                sfw.name = "All SFW";
                list.add(sfw);

                SourceItem nsfw = new SourceItem();
                nsfw.id = -3;
                nsfw.name = "All NSFW";
                list.add(nsfw);

                list.addAll(realSources);
                ApiClient.MAIN.post(() -> {
                    sources.clear();
                    sources.addAll(list);
                    if (selectedSource == null && sources.size() > 1) {
                        selectedSource = sources.get(1); // All SFW
                    }
                });
            } catch (Exception ignored) {
            }
        });
    }

    private void showSourcePicker() {
        if (sources.isEmpty()) {
            Toast.makeText(this, "Sources still loading...", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[sources.size()];
        int checked = 0;
        for (int i = 0; i < sources.size(); i++) {
            names[i] = sources.get(i).name;
            if (selectedSource != null && sources.get(i).id == selectedSource.id) {
                checked = i;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle("Source")
                .setSingleChoiceItems(names, checked, (d, which) -> {
                    selectedSource = sources.get(which);
                    d.dismiss();
                    if (!searchInput.getText().toString().trim().isEmpty()) {
                        runSearch();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
        }
        searchInput.clearFocus();
    }

    private void runSearch() {
        hideKeyboard();
        String q = searchInput.getText().toString().trim();
        if (q.isEmpty()) {
            pullRefresh.setRefreshing(false);
            return;
        }
        SourceItem selected = selectedSource;
        final int seq = ++searchSeq;
        currentQuery = q;
        currentPage = 1;
        loadingMore = false;
        searchItems.clear();
        seenKeys.clear();
        activeTargets.clear();
        searchAdapter.notifyDataSetChanged();

        List<SourceItem> targets = new ArrayList<>();
        if (selected != null && selected.id > 0) {
            targets.add(selected);
        } else {
            long filterId = selected != null ? selected.id : -2;
            for (SourceItem s : sources) {
                if (s.id <= 0) continue;
                if (filterId == -2 && s.isNsfw) continue;
                if (filterId == -3 && !s.isNsfw) continue;
                targets.add(s);
            }
        }
        if (targets.isEmpty()) {
            pullRefresh.setRefreshing(false);
            setStatus("No sources loaded yet.");
            return;
        }
        searchPage(q, 1, targets, seq);
    }

    private void loadNextPage() {
        if (loadingMore || activeTargets.isEmpty() || currentQuery.isEmpty()) return;
        currentPage++;
        List<SourceItem> targets = new ArrayList<>(activeTargets);
        activeTargets.clear();
        searchPage(currentQuery, currentPage, targets, searchSeq);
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

    private void searchPage(String q, int page, List<SourceItem> targets, int seq) {
        loadingMore = true;
        final int[] remaining = new int[]{targets.size()};
        if (page == 1) {
            setStatus(null);
            showLoader(true);
        }
        final String base = ApiClient.getBaseUrl(this);

        for (SourceItem src : targets) {
            ApiClient.SEARCH_EXEC.execute(() -> {
                List<MangaItem> found = new ArrayList<>();
                boolean hasNext = false;
                try {
                    JSONObject body = new JSONObject();
                    body.put("query", q);
                    body.put("page", page);
                    String resp = ApiClient.request("POST", base + "/api/v1/sources/" + src.id + "/search", body.toString());
                    JSONObject root = new JSONObject(resp);
                    hasNext = root.optBoolean("hasNextPage", false);
                    JSONArray entries = root.optJSONArray("entries");
                    if (entries != null) {
                        for (int i = 0; i < entries.length(); i++) {
                            JSONObject o = entries.getJSONObject(i);
                            MangaItem m = new MangaItem();
                            m.id = o.isNull("id") ? -1 : o.optLong("id", -1);
                            m.sourceId = o.optLong("sourceId", src.id);
                            m.key = o.optString("key", "");
                            m.title = o.optString("title", "Untitled");
                            m.sourceName = src.name;
                            m.isNsfw = src.isNsfw;
                            String rawCover = o.optString("cover", "");
                            if (m.id > 0) {
                                m.coverUrl = base + "/api/v1/manga/" + m.id + "/cover";
                            } else if (!rawCover.isEmpty()) {
                                if (rawCover.startsWith("/")) {
                                    m.coverUrl = base + rawCover;
                                } else {
                                    m.coverUrl = base + "/api/v1/sources/" + m.sourceId + "/image?url="
                                            + URLEncoder.encode(rawCover, "UTF-8");
                                }
                            } else {
                                m.coverUrl = "";
                            }
                            found.add(m);
                        }
                    }
                } catch (Exception ignored) {
                }
                final boolean next = hasNext;
                ApiClient.MAIN.post(() -> {
                    if (seq != searchSeq) return;
                    if (next && !found.isEmpty()) {
                        activeTargets.add(src);
                    }
                    boolean added = false;
                    for (MangaItem m : found) {
                        String dedup = m.sourceId + ":" + m.key;
                        if (seenKeys.add(dedup)) {
                            searchItems.add(m);
                            added = true;
                        }
                    }
                    if (added) {
                        showLoader(false);
                        Collections.sort(searchItems, (a, b) -> {
                            if (a.isNsfw != b.isNsfw) return a.isNsfw ? 1 : -1;
                            int sCmp = a.sourceName.compareToIgnoreCase(b.sourceName);
                            if (sCmp != 0) return sCmp;
                            return a.title.compareToIgnoreCase(b.title);
                        });
                        searchAdapter.notifyDataSetChanged();
                    }
                    remaining[0]--;
                    if (remaining[0] <= 0) {
                        loadingMore = false;
                        showLoader(false);
                        pullRefresh.setRefreshing(false);
                        setStatus(searchItems.isEmpty() ? "No results found." : null);
                    }
                });
            });
        }
    }

    private boolean opening = false;

    @Override
    protected void onResume() {
        super.onResume();
        opening = false;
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
            try {
                String base = ApiClient.getBaseUrl(this);
                JSONObject body = new JSONObject();
                body.put("sourceId", item.sourceId);
                body.put("mangaKey", item.key);
                body.put("title", item.title);
                String resp = ApiClient.request("POST", base + "/api/v1/manga", body.toString());
                JSONObject created = new JSONObject(resp);
                long id = created.getLong("id");
                item.id = id;
                ApiClient.MAIN.post(() -> {
                    opening = false;
                    setStatus(null);
                    Intent i = new Intent(this, MangaActivity.class);
                    i.putExtra("manga_id", id);
                    i.putExtra("manga_title", item.title);
                    startActivity(i);
                });
            } catch (Exception e) {
                ApiClient.MAIN.post(() -> {
                    opening = false;
                    setStatus(null);
                    Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void setStatus(String msg) {
        if (msg == null || msg.isEmpty()) {
            statusText.setVisibility(View.GONE);
        } else {
            statusText.setText(msg);
            statusText.setVisibility(View.VISIBLE);
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private class SearchGridAdapter extends BaseAdapter {
        @Override public int getCount() { return searchItems.size(); }
        @Override public Object getItem(int pos) { return searchItems.get(pos); }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            FrameLayout card;
            ImageView img;
            TextView titleTv;
            TextView badgeTv;
            if (convertView == null) {
                card = new FrameLayout(SearchActivity.this);
                card.setBackground(ApiClient.roundedBg(Color.parseColor("#1E293B"), dp(12)));
                ApiClient.clipRounded(card, dp(12));

                img = new ImageView(SearchActivity.this);
                img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                img.setBackgroundColor(Color.parseColor("#334155"));
                card.addView(img, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(275)));

                View grad = new View(SearchActivity.this);
                GradientDrawable scrim = new GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{0x00000000, 0xCC000000});
                grad.setBackground(scrim);
                card.addView(grad, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(96), Gravity.BOTTOM));

                titleTv = new TextView(SearchActivity.this);
                titleTv.setTextColor(Color.WHITE);
                titleTv.setTextSize(13.5f);
                titleTv.setTypeface(Typeface.DEFAULT_BOLD);
                titleTv.setMaxLines(2);
                titleTv.setEllipsize(TextUtils.TruncateAt.END);
                titleTv.setPadding(dp(10), dp(8), dp(10), dp(10));
                card.addView(titleTv, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM));

                badgeTv = new TextView(SearchActivity.this);
                badgeTv.setTextColor(Color.WHITE);
                badgeTv.setTextSize(10f);
                badgeTv.setTypeface(Typeface.DEFAULT_BOLD);
                badgeTv.setPadding(dp(7), dp(3), dp(7), dp(3));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(Color.parseColor("#6D28D9"));
                bg.setCornerRadius(dp(6));
                badgeTv.setBackground(bg);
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

            MangaItem item = searchItems.get(pos);
            titleTv.setText(item.title);
            if (item.sourceName != null && !item.sourceName.isEmpty()) {
                badgeTv.setText(item.sourceName);
                badgeTv.setVisibility(View.VISIBLE);
            } else {
                badgeTv.setVisibility(View.GONE);
            }
            ApiClient.loadImage(item.coverUrl, img, dp(140));
            return card;
        }
    }
}
