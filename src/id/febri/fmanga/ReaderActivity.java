package id.febri.fmanga;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

public class ReaderActivity extends Activity {
    private long[] chapterIds;
    private String[] chapterNames;
    private int currentChapterIndex;
    private int currentPage = 0;
    private int screenWidth;

    private final List<Integer> pageIndices = new ArrayList<>();

    private ImageView activeView;
    private ImageView stagingView;
    private TextView headerTitle;
    private TextView pageCounter;
    private LinearLayout topBar;
    private LinearLayout bottomBar;
    private boolean barsVisible = false;

    private float downX = 0f;
    private float downY = 0f;
    private boolean dragging = false;
    private boolean animating = false;
    private VelocityTracker velocityTracker;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        chapterIds = getIntent().getLongArrayExtra("chapter_ids");
        chapterNames = getIntent().getStringArrayExtra("chapter_names");
        currentChapterIndex = getIntent().getIntExtra("index", 0);
        screenWidth = Math.max(getResources().getDisplayMetrics().widthPixels, 1080);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        FrameLayout pagerContainer = new FrameLayout(this);
        pagerContainer.setBackgroundColor(Color.BLACK);
        pagerContainer.setOnTouchListener((v, event) -> handleTouch(event));

        stagingView = new ImageView(this);
        stagingView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        stagingView.setBackgroundColor(Color.BLACK);
        stagingView.setVisibility(View.GONE);
        pagerContainer.addView(stagingView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        activeView = new ImageView(this);
        activeView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        activeView.setBackgroundColor(Color.BLACK);
        pagerContainer.addView(activeView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.addView(pagerContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Corner page badge — tap to toggle menu bars
        pageCounter = new TextView(this);
        pageCounter.setTextColor(Color.argb(210, 255, 255, 255));
        pageCounter.setBackgroundColor(Color.argb(120, 0, 0, 0));
        pageCounter.setTextSize(12f);
        pageCounter.setPadding(dp(8), dp(4), dp(8), dp(4));
        pageCounter.setOnClickListener(v -> toggleBars());
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        clp.setMargins(0, dp(10), dp(10), 0);
        root.addView(pageCounter, clp);

        // Top overlay
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Color.argb(215, 15, 23, 42));
        topBar.setPadding(dp(10), dp(12), dp(12), dp(10));
        topBar.setVisibility(View.GONE);

        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_arrow_left);
        back.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int bp = dp(8);
        back.setPadding(bp, bp, bp, bp);
        back.setOnClickListener(v -> finish());
        topBar.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));

        headerTitle = new TextView(this);
        headerTitle.setTextColor(Color.WHITE);
        headerTitle.setTextSize(14f);
        headerTitle.setSingleLine(true);
        topBar.addView(headerTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(topBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        // Bottom overlay
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setBackgroundColor(Color.argb(215, 15, 23, 42));
        bottomBar.setPadding(dp(12), dp(8), dp(12), dp(10));
        bottomBar.setVisibility(View.GONE);

        Button prevChBtn = new Button(this);
        prevChBtn.setText("Prev Ch");
        prevChBtn.setOnClickListener(v -> stepChapter(1));
        bottomBar.addView(prevChBtn);

        TextView spacer = new TextView(this);
        spacer.setText("LTR • Tap anywhere = Next");
        spacer.setTextColor(Color.parseColor("#94A3B8"));
        spacer.setTextSize(12f);
        spacer.setGravity(Gravity.CENTER);
        bottomBar.addView(spacer, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button nextChBtn = new Button(this);
        nextChBtn.setText("Next Ch");
        nextChBtn.setOnClickListener(v -> stepChapter(-1));
        bottomBar.addView(nextChBtn);

        root.addView(bottomBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        setContentView(root);
        ApiClient.applyFullscreen(this);
        loadChapter();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) ApiClient.applyFullscreen(this);
    }

    private boolean handleTouch(MotionEvent event) {
        if (animating || pageIndices.isEmpty()) return true;

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                dragging = false;
                if (velocityTracker != null) velocityTracker.recycle();
                velocityTracker = VelocityTracker.obtain();
                velocityTracker.addMovement(event);
                return true;

            case MotionEvent.ACTION_MOVE:
                if (velocityTracker != null) velocityTracker.addMovement(event);
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (!dragging && Math.abs(dx) > dp(12) && Math.abs(dx) > Math.abs(dy)) {
                    dragging = true;
                    // Prepare stagingView with next or prev page
                    int targetPage = (dx < 0) ? (currentPage + 1) : (currentPage - 1);
                    if (targetPage >= 0 && targetPage < pageIndices.size()) {
                        ApiClient.loadImage(pageUrl(targetPage), stagingView, screenWidth);
                        stagingView.setVisibility(View.VISIBLE);
                        stagingView.setTranslationX((dx < 0) ? screenWidth : -screenWidth);
                    } else {
                        stagingView.setVisibility(View.GONE);
                    }
                }
                if (dragging) {
                    activeView.setTranslationX(dx);
                    if (stagingView.getVisibility() == View.VISIBLE) {
                        stagingView.setTranslationX((dx < 0 ? screenWidth : -screenWidth) + dx);
                    }
                }
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                float totalDx = event.getX() - downX;
                float vx = 0f;
                if (velocityTracker != null) {
                    velocityTracker.addMovement(event);
                    velocityTracker.computeCurrentVelocity(1000);
                    vx = velocityTracker.getXVelocity();
                    velocityTracker.recycle();
                    velocityTracker = null;
                }
                if (dragging) {
                    boolean commitNext = (totalDx < -screenWidth * 0.22f || vx < -600f) && (currentPage + 1 < pageIndices.size());
                    boolean commitPrev = (totalDx > screenWidth * 0.22f || vx > 600f) && (currentPage > 0);
                    if (commitNext) {
                        finishSlide(true);
                    } else if (commitPrev) {
                        finishSlide(false);
                    } else if (totalDx < -screenWidth * 0.25f && currentPage + 1 >= pageIndices.size()) {
                        snapBack();
                        stepChapter(-1);
                    } else {
                        snapBack();
                    }
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP && Math.abs(totalDx) < dp(20)) {
                    // Tap anywhere -> Next page
                    animateToPage(currentPage + 1, true);
                }
                dragging = false;
                return true;
        }
        return false;
    }

    private void animateToPage(int targetPage, boolean forward) {
        if (targetPage >= pageIndices.size()) {
            stepChapter(-1);
            return;
        }
        if (targetPage < 0) {
            Toast.makeText(this, "First page", Toast.LENGTH_SHORT).show();
            return;
        }
        ApiClient.loadImage(pageUrl(targetPage), stagingView, screenWidth);
        stagingView.setVisibility(View.VISIBLE);
        stagingView.setTranslationX(forward ? screenWidth : -screenWidth);
        finishSlide(forward);
    }

    private void finishSlide(final boolean forward) {
        animating = true;
        DecelerateInterpolator interp = new DecelerateInterpolator();
        activeView.animate().translationX(forward ? -screenWidth : screenWidth).setDuration(190).setInterpolator(interp).start();
        stagingView.animate().translationX(0f).setDuration(190).setInterpolator(interp).setListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                stagingView.animate().setListener(null);
                ImageView old = activeView;
                activeView = stagingView;
                stagingView = old;
                stagingView.setVisibility(View.GONE);
                stagingView.setTranslationX(0f);
                activeView.setTranslationX(0f);
                currentPage += forward ? 1 : -1;
                updateCounterAndPreload();
                animating = false;
            }
        }).start();
    }

    private void snapBack() {
        animating = true;
        DecelerateInterpolator interp = new DecelerateInterpolator();
        if (stagingView.getVisibility() == View.VISIBLE) {
            float targetStaging = stagingView.getTranslationX() > 0 ? screenWidth : -screenWidth;
            stagingView.animate().translationX(targetStaging).setDuration(150).setInterpolator(interp).start();
        }
        activeView.animate().translationX(0f).setDuration(150).setInterpolator(interp).setListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                activeView.animate().setListener(null);
                stagingView.setVisibility(View.GONE);
                stagingView.setTranslationX(0f);
                animating = false;
            }
        }).start();
    }

    private void toggleBars() {
        barsVisible = !barsVisible;
        int vis = barsVisible ? View.VISIBLE : View.GONE;
        topBar.setVisibility(vis);
        bottomBar.setVisibility(vis);
    }

    private String pageUrl(int pagePos) {
        long chapId = chapterIds[currentChapterIndex];
        int pageIdx = pageIndices.get(pagePos);
        return ApiClient.getBaseUrl(this) + "/api/v1/chapter/" + chapId + "/page/" + pageIdx;
    }

    private void showCurrentPage() {
        if (pageIndices.isEmpty()) return;
        activeView.setTranslationX(0f);
        stagingView.setVisibility(View.GONE);
        ApiClient.loadImage(pageUrl(currentPage), activeView, screenWidth);
        updateCounterAndPreload();
    }

    private void updateCounterAndPreload() {
        pageCounter.setText((currentPage + 1) + " / " + pageIndices.size());
        // Lazy load 5 pages ahead
        for (int offset = 1; offset <= 5; offset++) {
            if (currentPage + offset < pageIndices.size()) {
                ApiClient.preloadImage(pageUrl(currentPage + offset), screenWidth);
            }
        }
    }

    private void stepChapter(int delta) {
        int next = currentChapterIndex + delta;
        if (chapterIds == null || next < 0 || next >= chapterIds.length) {
            Toast.makeText(this, "No more chapters", Toast.LENGTH_SHORT).show();
            return;
        }
        currentChapterIndex = next;
        loadChapter();
    }

    private void loadChapter() {
        if (chapterIds == null || currentChapterIndex < 0 || currentChapterIndex >= chapterIds.length) return;
        long chapId = chapterIds[currentChapterIndex];
        headerTitle.setText(chapterNames[currentChapterIndex]);
        pageCounter.setText("...");
        pageIndices.clear();
        currentPage = 0;
        activeView.setImageDrawable(null);
        stagingView.setImageDrawable(null);

        String base = ApiClient.getBaseUrl(this);
        ApiClient.EXEC.execute(() -> {
            try {
                String resp = ApiClient.request("GET", base + "/api/v1/chapter/" + chapId + "/pages", null);
                JSONArray arr = new JSONArray(resp);
                List<Integer> list = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    list.add(arr.getJSONObject(i).optInt("index", i));
                }
                ApiClient.MAIN.post(() -> {
                    pageIndices.clear();
                    pageIndices.addAll(list);
                    currentPage = 0;
                    if (!list.isEmpty()) {
                        showCurrentPage();
                    } else {
                        pageCounter.setText("0 / 0");
                    }
                });
            } catch (Exception e) {
                ApiClient.MAIN.post(() -> Toast.makeText(this, "Failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
