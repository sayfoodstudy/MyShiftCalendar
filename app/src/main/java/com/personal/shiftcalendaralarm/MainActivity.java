
package com.personal.shiftcalendaralarm;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.NumberPicker;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int REQUEST_BACKUP_CREATE = 9101;
    private static final int REQUEST_BACKUP_OPEN = 9102;
    private static final int REQUEST_SOUND_RINGTONE = 9103;
    private static final int REQUEST_SOUND_FILE = 9104;

    private static final int MONTH_TONE_CURRENT = 0;
    private static final int MONTH_TONE_PAST = 1;
    private static final int MONTH_TONE_FUTURE = 2;

    private DatabaseHelper db;
    private LocalDate currentMonth;
    private TextView monthTitle;
    private TextView baseInfoText;
    private FrameLayout calendarFrame;
    private GridLayout calendarGrid;
    private GridLayout neighborCalendarGrid;
    private int neighborDelta;
    private float swipeStartX;
    private float swipeStartY;
    private long lastMonthSwipeTime;
    private boolean monthAnimating;
    private boolean monthDragging;
    private LocalDate selectedDate;
    private LocalDate lastRenderedToday;
    private LocalDate lastTappedDate;
    private long lastTapTime;
    private LinearLayout memoPanel;
    private TextView selectedMemoTitle;
    private TextView selectedMemoContent;
    private LimitedHeightScrollView memoContentScroll;
    private LinearLayout selectedMemoList;
    private LinearLayout topHiddenEventIndicator;
    private LinearLayout bottomHiddenEventIndicator;
    private final List<View> memoEventRows = new ArrayList<>();
    private final List<Integer> memoEventColors = new ArrayList<>();
    private boolean touchStartedInCalendar;
    private int titleSecretTapCount;
    private long lastTitleSecretTapTime;
    private SoundPickedCallback pendingSoundCallback;

    private final int[] eventPalette = new int[]{
            Color.rgb(255, 59, 48),
            Color.rgb(255, 149, 0),
            Color.rgb(255, 204, 0),
            Color.rgb(52, 199, 89),
            Color.rgb(48, 209, 88),
            Color.rgb(99, 230, 226),
            Color.rgb(64, 200, 224),
            Color.rgb(0, 122, 255),
            Color.rgb(88, 86, 214),
            Color.rgb(175, 82, 222),
            Color.rgb(255, 45, 85),
            Color.rgb(162, 132, 94),
            Color.rgb(142, 142, 147),
            Color.rgb(90, 200, 250)
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = new DatabaseHelper(this);
        selectedDate = LocalDate.now();
        currentMonth = selectedDate.withDayOfMonth(1);
        AlarmReceiver.createChannel(this);
        buildMainLayout();
        requestNotificationPermissionIfNeeded();
        renderMonth();
        if (!db.isBaseDateSet()) {
            showBaseDateDialog(true);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (lastRenderedToday != null && monthTitle != null && !LocalDate.now().equals(lastRenderedToday)) {
            renderMonth();
        }
        checkMissedAlarmPopup();
    }

    private void checkMissedAlarmPopup() {
        try {
            android.content.SharedPreferences prefs = getSharedPreferences(
                    AlarmForegroundService.PREFS_NAME, MODE_PRIVATE);
            String title = prefs.getString(AlarmForegroundService.KEY_MISSED_ALARM_TITLE, null);
            String time = prefs.getString(AlarmForegroundService.KEY_MISSED_ALARM_TIME, null);
            if (title == null || time == null) return;
            prefs.edit()
                    .remove(AlarmForegroundService.KEY_MISSED_ALARM_TITLE)
                    .remove(AlarmForegroundService.KEY_MISSED_ALARM_TIME)
                    .apply();
            new AlertDialog.Builder(this)
                    .setTitle("자동 꺼짐 알람")
                    .setMessage(time + "에 '" + title + "' 알람이 울렸으나 받지 않아 자동으로 꺼졌습니다.")
                    .setPositiveButton("확인", null)
                    .show();
        } catch (Exception ignored) { }
    }

    private void buildMainLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);
        root.setPadding(dp(6), getStatusBarHeight() + dp(8), dp(6), getNavigationBarHeight() + dp(2));
        root.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT));

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        topRow.setPadding(0, 0, 0, dp(4));
        root.addView(topRow, matchWrap());

        TextView appTitle = new TextView(this);
        appTitle.setText("3교대달력");
        appTitle.setTextSize(24);
        appTitle.setTypeface(Typeface.DEFAULT_BOLD);
        appTitle.setTextColor(Color.rgb(28, 28, 30));
        appTitle.setGravity(Gravity.CENTER_VERTICAL);
        appTitle.setOnClickListener(v -> handleTitleSecretTap());
        topRow.addView(appTitle, new LinearLayout.LayoutParams(0, dp(38), 1));

        Button alarmButton = makeCompactButton("⏰");
        alarmButton.setTextSize(18);
        alarmButton.setOnClickListener(v -> showAlarmManager());
        topRow.addView(alarmButton, new LinearLayout.LayoutParams(dp(42), dp(34)));

        Button settingsButton = makeCompactButton("설정");
        settingsButton.setOnClickListener(v -> showSettingsDialog());
        LinearLayout.LayoutParams settingsParams = new LinearLayout.LayoutParams(dp(54), dp(34));
        settingsParams.setMargins(dp(5), 0, 0, 0);
        topRow.addView(settingsButton, settingsParams);

        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setGravity(Gravity.CENTER_VERTICAL);
        navRow.setPadding(0, 0, 0, dp(4));
        root.addView(navRow, matchWrap());

        Button prevButton = makeCompactButton("<");
        prevButton.setOnClickListener(v -> changeMonth(-1, true));
        navRow.addView(prevButton, new LinearLayout.LayoutParams(dp(38), dp(34)));

        monthTitle = new TextView(this);
        monthTitle.setTextSize(21);
        monthTitle.setTypeface(Typeface.DEFAULT_BOLD);
        monthTitle.setGravity(Gravity.CENTER);
        monthTitle.setSingleLine(true);
        monthTitle.setTextColor(Color.rgb(28, 28, 30));
        navRow.addView(monthTitle, new LinearLayout.LayoutParams(0, dp(34), 1));

        Button todayButton = makeCompactButton("오늘");
        todayButton.setOnClickListener(v -> {
            selectedDate = LocalDate.now();
            currentMonth = selectedDate.withDayOfMonth(1);
            renderMonth();
            updateSelectedMemoPanel(selectedDate);
        });
        navRow.addView(todayButton, new LinearLayout.LayoutParams(dp(52), dp(34)));

        Button nextButton = makeCompactButton(">");
        nextButton.setOnClickListener(v -> changeMonth(1, true));
        LinearLayout.LayoutParams nextParams = new LinearLayout.LayoutParams(dp(38), dp(34));
        nextParams.setMargins(dp(4), 0, 0, 0);
        navRow.addView(nextButton, nextParams);

        baseInfoText = new TextView(this);
        baseInfoText.setTextSize(11);
        baseInfoText.setSingleLine(true);
        baseInfoText.setTextColor(Color.rgb(142, 142, 147));
        baseInfoText.setPadding(dp(3), 0, dp(3), dp(4));
        root.addView(baseInfoText, matchWrap());

        calendarFrame = new FrameLayout(this);
        root.addView(calendarFrame, matchWrap());

        calendarGrid = new GridLayout(this);
        calendarGrid.setColumnCount(7);
        calendarGrid.setUseDefaultMargins(false);
        calendarFrame.addView(calendarGrid, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        neighborCalendarGrid = new GridLayout(this);
        neighborCalendarGrid.setColumnCount(7);
        neighborCalendarGrid.setUseDefaultMargins(false);
        neighborCalendarGrid.setVisibility(View.GONE);
        calendarFrame.addView(neighborCalendarGrid, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        memoPanel = new LinearLayout(this);
        memoPanel.setOrientation(LinearLayout.VERTICAL);
        memoPanel.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable memoBg = new GradientDrawable();
        memoBg.setColor(Color.rgb(242, 242, 247));
        memoBg.setCornerRadius(dp(16));
        memoPanel.setBackground(memoBg);
        LinearLayout.LayoutParams memoParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        memoParams.setMargins(0, dp(0), 0, 0);
        root.addView(memoPanel, memoParams);

        selectedMemoTitle = new TextView(this);
        selectedMemoTitle.setTextSize(16);
        selectedMemoTitle.setTypeface(Typeface.DEFAULT_BOLD);
        selectedMemoTitle.setTextColor(Color.rgb(28, 28, 30));
        memoPanel.addView(selectedMemoTitle, matchWrap());

        topHiddenEventIndicator = new LinearLayout(this);
        topHiddenEventIndicator.setOrientation(LinearLayout.HORIZONTAL);
        topHiddenEventIndicator.setVisibility(View.GONE);
        memoPanel.addView(topHiddenEventIndicator, matchWrap());

        memoContentScroll = new LimitedHeightScrollView(this, dp(190));
        memoContentScroll.setFillViewport(false);
        memoContentScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        memoContentScroll.setOnTouchListener((v, event) -> {
            v.getParent().requestDisallowInterceptTouchEvent(true);
            if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                v.getParent().requestDisallowInterceptTouchEvent(false);
            }
            return false;
        });
        memoContentScroll.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> updateMemoHiddenIndicators());

        selectedMemoList = new LinearLayout(this);
        selectedMemoList.setOrientation(LinearLayout.VERTICAL);
        selectedMemoList.setPadding(0, dp(4), 0, 0);
        memoContentScroll.addView(selectedMemoList, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        memoPanel.addView(memoContentScroll, matchWrap());

        bottomHiddenEventIndicator = new LinearLayout(this);
        bottomHiddenEventIndicator.setOrientation(LinearLayout.HORIZONTAL);
        bottomHiddenEventIndicator.setVisibility(View.GONE);
        memoPanel.addView(bottomHiddenEventIndicator, matchWrap());

        selectedMemoContent = new TextView(this);

        setContentView(root);
        root.post(() -> adjustMemoPanelHeight(root));
    }

    private void adjustMemoPanelHeight(LinearLayout root) {
        if (root == null || memoPanel == null || memoContentScroll == null || selectedMemoTitle == null) return;
        int available = root.getHeight() - memoPanel.getTop() - root.getPaddingBottom();
        int reserved = memoPanel.getPaddingTop() + memoPanel.getPaddingBottom()
                + Math.max(selectedMemoTitle.getHeight(), dp(24)) + dp(4);
        int maxContentHeight = available - reserved;
        maxContentHeight = Math.max(dp(42), Math.min(dp(190), maxContentHeight));
        memoContentScroll.setMaxHeight(maxContentHeight);
        memoPanel.requestLayout();
        memoContentScroll.post(this::updateMemoHiddenIndicators);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_SOUND_RINGTONE || requestCode == REQUEST_SOUND_FILE) {
            handleSoundPickResult(requestCode, resultCode, data);
            return;
        }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQUEST_BACKUP_CREATE) {
            exportBackupToUri(uri);
        } else if (requestCode == REQUEST_BACKUP_OPEN) {
            confirmRestoreBackup(uri);
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (calendarGrid == null || neighborCalendarGrid == null) return super.dispatchTouchEvent(event);

        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            swipeStartX = event.getX();
            swipeStartY = event.getY();
            touchStartedInCalendar = isTouchInsideView(calendarFrame, event);
            monthDragging = false;
            if (!monthAnimating && touchStartedInCalendar) {
                calendarGrid.animate().cancel();
                neighborCalendarGrid.animate().cancel();
            }
        } else if (event.getAction() == MotionEvent.ACTION_MOVE) {
            if (!touchStartedInCalendar) return super.dispatchTouchEvent(event);
            if (!monthAnimating) {
                float dx = event.getX() - swipeStartX;
                float dy = event.getY() - swipeStartY;
                if (monthDragging || (Math.abs(dy) > dp(26) && Math.abs(dy) > Math.abs(dx) * 1.45f)) {
                    monthDragging = true;
                    float height = Math.max(1, calendarGrid.getHeight());
                    float dragY = dy * 0.86f;
                    int delta = dragY < 0 ? 1 : -1;
                    prepareNeighborMonth(delta);
                    calendarGrid.setTranslationY(dragY);
                    neighborCalendarGrid.setTranslationY((delta > 0 ? height : -height) + dragY);
                    return true;
                }
            }
        } else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
            if (!touchStartedInCalendar) return super.dispatchTouchEvent(event);
            if (monthDragging) {
                float dy = event.getY() - swipeStartY;
                float dragY = dy * 0.86f;
                int threshold = dp(120);
                long now = System.currentTimeMillis();
                if (Math.abs(dy) > threshold && now - lastMonthSwipeTime > 350) {
                    lastMonthSwipeTime = now;
                    changeMonthFromDrag(dy < 0 ? 1 : -1, dragY);
                } else {
                    cancelMonthDrag(dragY < 0 ? 1 : -1, dragY);
                }
                monthDragging = false;
                return true;
            }
        }
        return super.dispatchTouchEvent(event);
    }

    private void changeMonth(int delta, boolean animate) {
        if (monthAnimating) return;
        if (!animate || calendarGrid == null || calendarGrid.getWidth() == 0) {
            currentMonth = currentMonth.plusMonths(delta);
            selectedDate = currentMonth.withDayOfMonth(1);
            renderMonth();
            updateSelectedMemoPanel(selectedDate);
            return;
        }
        animateMonthTransition(delta, 0f);
    }

    private void changeMonthFromDrag(int delta, float dragTranslation) {
        if (monthAnimating) return;
        animateMonthTransition(delta, dragTranslation);
    }

    private void prepareNeighborMonth(int delta) {
        if (neighborDelta == delta && neighborCalendarGrid.getVisibility() == View.VISIBLE) return;
        neighborDelta = delta;
        renderMonthIntoGrid(neighborCalendarGrid, currentMonth.plusMonths(delta));
        neighborCalendarGrid.setVisibility(View.VISIBLE);
        float height = Math.max(1, calendarGrid.getHeight());
        neighborCalendarGrid.setTranslationY(delta > 0 ? height : -height);
        neighborCalendarGrid.setTranslationX(0);
    }

    private void cancelMonthDrag(int delta, float dragTranslation) {
        float height = Math.max(1, calendarGrid.getHeight());
        calendarGrid.animate()
                .translationY(0)
                .setDuration(180)
                .setInterpolator(new DecelerateInterpolator())
                .start();
        if (neighborCalendarGrid.getVisibility() == View.VISIBLE) {
            neighborCalendarGrid.animate()
                    .translationY(delta > 0 ? height : -height)
                    .setDuration(180)
                    .setInterpolator(new DecelerateInterpolator())
                    .withEndAction(() -> neighborCalendarGrid.setVisibility(View.GONE))
                    .start();
        }
    }

    private void animateMonthTransition(int delta, float startTranslation) {
        monthAnimating = true;
        prepareNeighborMonth(delta);
        float height = Math.max(1, calendarGrid.getHeight());
        float outY = delta > 0 ? -height : height;

        calendarGrid.animate().cancel();
        neighborCalendarGrid.animate().cancel();
        calendarGrid.setTranslationY(startTranslation);
        neighborCalendarGrid.setTranslationY((delta > 0 ? height : -height) + startTranslation);
        calendarGrid.setTranslationX(0);
        neighborCalendarGrid.setTranslationX(0);

        float remainingRatio = Math.abs(outY - startTranslation) / height;
        long duration = Math.max(120L, (long) (260L * remainingRatio));

        calendarGrid.animate()
                .translationY(outY)
                .setDuration(duration)
                .setInterpolator(new DecelerateInterpolator())
                .start();
        neighborCalendarGrid.animate()
                .translationY(0)
                .setDuration(duration)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> {
                    currentMonth = currentMonth.plusMonths(delta);
                    selectedDate = currentMonth.withDayOfMonth(1);
                    calendarGrid.setTranslationX(0);
                    calendarGrid.setTranslationY(0);
                    neighborCalendarGrid.setTranslationX(0);
                    neighborCalendarGrid.setTranslationY(0);
                    renderMonth();
                    updateSelectedMemoPanel(selectedDate);
                    neighborCalendarGrid.setVisibility(View.GONE);
                    monthAnimating = false;
                })
                .start();
    }

    private void renderMonth() {
        monthTitle.setText(currentMonth.format(DateUtil.MONTH_TITLE));
        lastRenderedToday = LocalDate.now();

        LocalDate monthEnd = currentMonth.withDayOfMonth(currentMonth.lengthOfMonth());
        DatabaseHelper.BaseDateChange patternChange = DatabaseHelper.findBaseDateChange(db.getBaseDateChanges(), monthEnd);
        LocalDate baseDate = db.getBaseDate();
        if (patternChange != null) {
            baseInfoText.setText("패턴 변경 " + DateUtil.iso(patternChange.fromDate) + "부터 / 주→당→비 / 주간+휴일=주휴");
        } else if (baseDate == null) {
            baseInfoText.setText("주간 시작일 미설정");
        } else {
            baseInfoText.setText("주간 시작일 " + DateUtil.iso(baseDate) + " / 주→당→비 / 주간+휴일=주휴");
        }

        renderMonthIntoGrid(calendarGrid, currentMonth);
        if (neighborCalendarGrid != null) neighborCalendarGrid.setVisibility(View.GONE);

        if (selectedDate == null || selectedDate.getYear() != currentMonth.getYear() ||
                selectedDate.getMonthValue() != currentMonth.getMonthValue()) {
            selectedDate = currentMonth.withDayOfMonth(1);
        }
        updateSelectedMemoPanel(selectedDate);
    }

    private void renderMonthIntoGrid(GridLayout grid, LocalDate displayMonth) {
        grid.removeAllViews();
        int monthTone = monthToneFor(displayMonth);
        grid.setBackgroundColor(monthTone == MONTH_TONE_CURRENT
                ? Color.TRANSPARENT : monthBackgroundColor(monthTone, true));
        addWeekHeaders(grid, monthTone);

        List<PeriodEvent> monthEvents = db.getEventsForMonth(displayMonth);
        LocalDate firstDay = displayMonth.withDayOfMonth(1);
        int startOffset = firstDay.getDayOfWeek().getValue() % 7;
        LocalDate gridStart = firstDay.minusDays(startOffset);
        LocalDate gridEnd = gridStart.plusDays(41);
        Map<Long, Integer> eventLaneMap = buildEventLaneMap(monthEvents, gridStart, gridEnd);
        int eventLaneCount = calculateEventLaneCount(eventLaneMap);

        for (int i = 0; i < 42; i++) {
            LocalDate date = gridStart.plusDays(i);
            grid.addView(createDayCell(date, monthEvents, eventLaneMap, displayMonth, eventLaneCount, monthTone));
        }
    }

    private int monthToneFor(LocalDate displayMonth) {
        LocalDate thisMonth = LocalDate.now().withDayOfMonth(1);
        LocalDate targetMonth = displayMonth.withDayOfMonth(1);
        if (targetMonth.isBefore(thisMonth)) return MONTH_TONE_PAST;
        if (targetMonth.isAfter(thisMonth)) return MONTH_TONE_FUTURE;
        return MONTH_TONE_CURRENT;
    }

    private int monthBackgroundColor(int monthTone, boolean inCurrentMonth) {
        if (monthTone == MONTH_TONE_PAST) return Color.rgb(235, 235, 238);
        if (monthTone == MONTH_TONE_FUTURE) return Color.rgb(255, 253, 246);
        return inCurrentMonth ? Color.WHITE : Color.rgb(250, 250, 250);
    }

    private int toneColor(int color, int monthTone) {
        if (monthTone != MONTH_TONE_PAST || isNoColor(color)) return color;
        return blendColor(color, Color.rgb(150, 150, 156), 0.38f);
    }

    private int blendColor(int color, int target, float targetRatio) {
        float keep = 1f - targetRatio;
        int r = (int) (Color.red(color) * keep + Color.red(target) * targetRatio);
        int g = (int) (Color.green(color) * keep + Color.green(target) * targetRatio);
        int b = (int) (Color.blue(color) * keep + Color.blue(target) * targetRatio);
        return Color.rgb(r, g, b);
    }

    private void addWeekHeaders(GridLayout grid, int monthTone) {
        String[] headers = new String[]{"일", "월", "화", "수", "목", "금", "토"};
        for (int i = 0; i < headers.length; i++) {
            TextView tv = new TextView(this);
            tv.setText(headers[i]);
            tv.setGravity(Gravity.CENTER);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setTextSize(12);
            tv.setPadding(0, dp(2), 0, dp(2));
            if (i == 0) tv.setTextColor(toneColor(Color.rgb(211, 47, 47), monthTone));
            else if (i == 6) tv.setTextColor(toneColor(Color.rgb(21, 101, 192), monthTone));
            else tv.setTextColor(toneColor(Color.DKGRAY, monthTone));

            GridLayout.LayoutParams params = new GridLayout.LayoutParams();
            params.width = 0;
            params.height = LinearLayout.LayoutParams.WRAP_CONTENT;
            params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            tv.setLayoutParams(params);
            grid.addView(tv);
        }
    }

    private View createDayCell(final LocalDate date, List<PeriodEvent> monthEvents, Map<Long, Integer> eventLaneMap, LocalDate displayMonth, int eventLaneCount, int monthTone) {
        boolean inCurrentMonth = date.getMonthValue() == displayMonth.getMonthValue() && date.getYear() == displayMonth.getYear();
        boolean isToday = date.equals(LocalDate.now());
        boolean isSelected = selectedDate != null && date.equals(selectedDate);
        boolean isHoliday = db.isHoliday(date);
        String publicHolidayName = db.getCustomHolidayName(date);
        if (publicHolidayName == null) publicHolidayName = HolidayProvider.getPublicHolidayName(date);

        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        cell.setPadding(0, dp(2), 0, dp(1));
        boolean todayHighlight = isToday && inCurrentMonth;
        int cellBackground = todayHighlight ? Color.rgb(255, 235, 241) : monthBackgroundColor(monthTone, inCurrentMonth);
        cell.setBackground(makeCellBackground(cellBackground, monthTone, todayHighlight, isSelected));
        cell.setOnClickListener(v -> {
            long now = System.currentTimeMillis();
            boolean doubleTap = lastTappedDate != null && lastTappedDate.equals(date) && now - lastTapTime < 420;
            selectedDate = date;
            updateSelectedMemoPanel(date);
            renderMonth();
            if (doubleTap) {
                lastTappedDate = null;
                lastTapTime = 0L;
                showDayDetail(date);
            } else {
                lastTappedDate = date;
                lastTapTime = now;
            }
        });
        GridLayout.LayoutParams params = new GridLayout.LayoutParams();
        params.width = 0;
        params.height = dp(76);
        params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        params.setMargins(0, 0, 0, 0);
        cell.setLayoutParams(params);

        TextView dateText = new TextView(this);
        dateText.setText(String.valueOf(date.getDayOfMonth()));
        dateText.setTextSize(isToday ? 12 : 10);
        dateText.setTypeface(isToday ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        dateText.setGravity(Gravity.CENTER);
        if (!inCurrentMonth) dateText.setTextColor(monthTone == MONTH_TONE_PAST ? Color.rgb(176, 176, 182) : Color.rgb(190, 190, 195));
        else if (isHoliday || date.getDayOfWeek() == DayOfWeek.SUNDAY) dateText.setTextColor(toneColor(Color.rgb(255, 59, 48), monthTone));
        else if (date.getDayOfWeek() == DayOfWeek.SATURDAY) dateText.setTextColor(toneColor(Color.rgb(0, 122, 255), monthTone));
        else dateText.setTextColor(toneColor(Color.rgb(28, 28, 30), monthTone));

        if (isToday) {
            GradientDrawable todayBox = new GradientDrawable();
            todayBox.setColor(inCurrentMonth ? Color.WHITE : Color.TRANSPARENT);
            todayBox.setCornerRadius(dp(4));
            todayBox.setStroke(Math.max(2, Math.round(getResources().getDisplayMetrics().density * 1.5f)),
                    inCurrentMonth ? Color.rgb(0, 122, 255) : Color.rgb(150, 150, 155));
            dateText.setBackground(todayBox);
            dateText.setIncludeFontPadding(false);
            dateText.setMinWidth(dp(24));
            dateText.setPadding(dp(3), 0, dp(3), 0);
            LinearLayout.LayoutParams todayBoxParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(17));
            todayBoxParams.gravity = Gravity.CENTER_HORIZONTAL;
            todayBoxParams.setMargins(0, 0, 0, dp(1));
            cell.addView(dateText, todayBoxParams);
        } else {
            cell.addView(dateText, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(15)));
            cell.addView(new View(this), new LinearLayout.LayoutParams(dp(16), dp(3)));
        }

        ShiftResult result = calculateShift(date);
        if (result.finalShift != null) {
            int shiftColor = toneColor(result.finalShift.color, monthTone);
            int badgeColor = inCurrentMonth ? shiftColor : fadeColor(shiftColor, monthTone);
            TextView shiftBadge = new TextView(this);
            shiftBadge.setText(result.finalShift.displayShortName());
            shiftBadge.setSingleLine(true);
            shiftBadge.setGravity(Gravity.CENTER);
            shiftBadge.setTextSize(12.5f);
            shiftBadge.setTypeface(Typeface.DEFAULT_BOLD);
            shiftBadge.setTextColor(inCurrentMonth ? toneColor(Color.rgb(45, 45, 48), monthTone) : Color.rgb(150, 150, 155));
            shiftBadge.setBackground(makeCircleBackground(badgeColor));
            LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(dp(30), dp(30));
            badgeParams.gravity = Gravity.CENTER_HORIZONTAL;
            badgeParams.setMargins(0, 0, 0, 0);
            cell.addView(shiftBadge, badgeParams);
            shiftBadge.post(() -> {
                int size = (int) (cell.getWidth() * 0.56f);
                if (size > dp(24)) {
                    LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) shiftBadge.getLayoutParams();
                    lp.width = size;
                    lp.height = size;
                    lp.gravity = Gravity.CENTER_HORIZONTAL;
                    shiftBadge.setLayoutParams(lp);
                }
            });
        }

        if (publicHolidayName != null && inCurrentMonth) {
            TextView holidayText = new TextView(this);
            holidayText.setText(publicHolidayName);
            holidayText.setTextSize(7);
            holidayText.setSingleLine(true);
            holidayText.setGravity(Gravity.CENTER);
            holidayText.setTextColor(toneColor(Color.rgb(255, 59, 48), monthTone));
            cell.addView(holidayText, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(8)));
        }

        View spacer = new View(this);
        cell.addView(spacer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        int renderLaneCount = Math.min(eventLaneCount, 6);
        if (renderLaneCount > 0) {
            PeriodEvent[] laneEvents = new PeriodEvent[renderLaneCount];
            for (PeriodEvent event : monthEvents) {
                if (!event.covers(date)) continue;
                Integer lane = eventLaneMap.get(event.id);
                if (lane != null && lane >= 0 && lane < renderLaneCount) {
                    laneEvents[lane] = event;
                }
            }

            LinearLayout eventArea = new LinearLayout(this);
            eventArea.setOrientation(LinearLayout.VERTICAL);
            eventArea.setGravity(Gravity.BOTTOM);
            int barHeight = lineBarHeightForLaneCount(renderLaneCount);
            for (int lane = 0; lane < renderLaneCount; lane++) {
                View bar = new View(this);
                if (laneEvents[lane] != null) {
                    int eventColor = toneColor(laneEvents[lane].color, monthTone);
                    int barColor = inCurrentMonth ? eventColor : fadeColor(eventColor, monthTone);
                    bar.setBackgroundColor(barColor);
                } else {
                    bar.setBackgroundColor(Color.TRANSPARENT);
                }
                LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(barHeight));
                barParams.setMargins(0, lane == 0 ? 0 : dp(1), 0, 0);
                eventArea.addView(bar, barParams);
            }
            cell.addView(eventArea, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(20)));
        }
        return cell;
    }

    private Map<Long, Integer> buildEventLaneMap(List<PeriodEvent> events, LocalDate gridStart, LocalDate gridEnd) {
        Map<Long, Integer> result = new HashMap<>();
        List<PeriodEvent> sorted = new ArrayList<>(events);
        // 나중에 추가한 일정일수록 위쪽 라인을 우선 사용한다.
        sorted.sort((a, b) -> Long.compare(b.id, a.id));

        List<List<PeriodEvent>> lanes = new ArrayList<>();
        for (PeriodEvent event : sorted) {
            LocalDate clippedStart = event.startDate.isBefore(gridStart) ? gridStart : event.startDate;
            LocalDate clippedEnd = event.endDate.isAfter(gridEnd) ? gridEnd : event.endDate;
            int assignedLane = -1;

            for (int lane = 0; lane < lanes.size(); lane++) {
                boolean overlaps = false;
                for (PeriodEvent existing : lanes.get(lane)) {
                    LocalDate existingStart = existing.startDate.isBefore(gridStart) ? gridStart : existing.startDate;
                    LocalDate existingEnd = existing.endDate.isAfter(gridEnd) ? gridEnd : existing.endDate;
                    if (!clippedEnd.isBefore(existingStart) && !clippedStart.isAfter(existingEnd)) {
                        overlaps = true;
                        break;
                    }
                }
                if (!overlaps) {
                    assignedLane = lane;
                    break;
                }
            }

            if (assignedLane == -1) {
                assignedLane = lanes.size();
                lanes.add(new ArrayList<>());
            }
            lanes.get(assignedLane).add(event);
            result.put(event.id, assignedLane);
        }
        return result;
    }

    private int calculateEventLaneCount(Map<Long, Integer> eventLaneMap) {
        int maxLane = -1;
        for (Integer lane : eventLaneMap.values()) {
            if (lane != null && lane > maxLane) maxLane = lane;
        }
        return Math.max(0, maxLane + 1);
    }

    private int lineBarHeightForLaneCount(int laneCount) {
        if (laneCount <= 3) return 4;
        if (laneCount == 4) return 3;
        return 2;
    }

    private void updateSelectedMemoPanel(LocalDate date) {
        if (selectedMemoTitle == null || selectedMemoList == null || date == null) return;

        ShiftResult shift = calculateShift(date);
        List<PeriodEvent> events = db.getEventsForDate(date);

        String header = date.format(DateUtil.KOREAN_DATE);
        if (shift.finalShift != null) {
            header += "   " + shift.finalShift.name;
            if (shift.manualOverride) header += "*";
        }
        selectedMemoTitle.setText(header);
        selectedMemoList.removeAllViews();
        memoEventRows.clear();
        memoEventColors.clear();
        if (topHiddenEventIndicator != null) topHiddenEventIndicator.setVisibility(View.GONE);
        if (bottomHiddenEventIndicator != null) bottomHiddenEventIndicator.setVisibility(View.GONE);

        if (events.isEmpty()) {
            // 공간 확보를 위해 빈 일정 안내 문구는 표시하지 않는다.
        } else {
            for (PeriodEvent event : events) {
                View row = addMainEventRow(selectedMemoList, event, date);
                memoEventRows.add(row);
                memoEventColors.add(event.color);
            }
        }
        if (memoContentScroll != null) {
            memoContentScroll.post(() -> {
                memoContentScroll.scrollTo(0, 0);
                updateMemoHiddenIndicators();
            });
        }
    }

    private TextView makeMemoText(String text, int sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setPadding(0, dp(2), 0, dp(2));
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private View addMainEventRow(LinearLayout parent, final PeriodEvent event, final LocalDate selectedDate) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(5), 0, dp(5));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        View colorBar = new View(this);
        colorBar.setBackgroundColor(event.color);
        LinearLayout.LayoutParams colorParams = new LinearLayout.LayoutParams(dp(5), dp(28));
        colorParams.setMargins(0, 0, dp(7), 0);
        titleRow.addView(colorBar, colorParams);

        TextView title = makeMemoText(event.title, 14, Color.rgb(28, 28, 30), true);
        title.setSingleLine(true);
        titleRow.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        String range = formatEventDateRange(event);
        if (!range.isEmpty()) {
            TextView rangeText = makeMemoText(range, 12, Color.rgb(142, 142, 147), false);
            rangeText.setGravity(Gravity.RIGHT);
            titleRow.addView(rangeText, new LinearLayout.LayoutParams(dp(92), LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        box.addView(titleRow, matchWrap());

        if (event.memo != null && !event.memo.trim().isEmpty()) {
            TextView memo = makeMemoText(event.memo.trim(), 12, Color.rgb(72, 72, 74), false);
            memo.setPadding(dp(12), 0, 0, dp(2));
            box.addView(memo, matchWrap());
        }

        parent.addView(box, matchWrap());
        return box;
    }

    private void updateMemoHiddenIndicators() {
        if (memoContentScroll == null || memoEventRows.isEmpty()) {
            renderHiddenEventIndicator(topHiddenEventIndicator, new ArrayList<HiddenEventMarker>());
            renderHiddenEventIndicator(bottomHiddenEventIndicator, new ArrayList<HiddenEventMarker>());
            return;
        }

        int scrollTop = memoContentScroll.getScrollY();
        int scrollBottom = scrollTop + memoContentScroll.getHeight();
        List<HiddenEventMarker> above = new ArrayList<>();
        List<HiddenEventMarker> below = new ArrayList<>();

        for (int i = 0; i < memoEventRows.size(); i++) {
            View row = memoEventRows.get(i);
            int color = memoEventColors.get(i);
            int rowTop = row.getTop();
            int rowBottom = row.getBottom();
            int rowHeight = Math.max(1, row.getHeight());

            if (rowBottom <= scrollTop) {
                above.add(new HiddenEventMarker(color, 1f));
            } else if (rowTop < scrollTop) {
                float ratio = Math.min(1f, Math.max(0.25f, (float) (scrollTop - rowTop) / rowHeight));
                above.add(new HiddenEventMarker(color, ratio));
            } else if (rowTop >= scrollBottom) {
                below.add(new HiddenEventMarker(color, 1f));
            } else if (rowBottom > scrollBottom) {
                float ratio = Math.min(1f, Math.max(0.25f, (float) (rowBottom - scrollBottom) / rowHeight));
                below.add(new HiddenEventMarker(color, ratio));
            }
        }
        renderHiddenEventIndicator(topHiddenEventIndicator, above);
        renderHiddenEventIndicator(bottomHiddenEventIndicator, below);
    }

    private void renderHiddenEventIndicator(LinearLayout indicator, List<HiddenEventMarker> markers) {
        if (indicator == null) return;
        indicator.removeAllViews();
        if (markers == null || markers.isEmpty()) {
            indicator.setVisibility(View.GONE);
            return;
        }
        indicator.setVisibility(View.VISIBLE);
        indicator.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        indicator.setPadding(0, dp(2), 0, dp(2));
        int max = Math.min(markers.size(), 12);
        for (int i = 0; i < max; i++) {
            HiddenEventMarker marker = markers.get(i);
            View bar = new View(this);
            bar.setBackgroundColor(marker.color);
            int width = Math.max(dp(8), (int) (dp(28) * marker.ratio));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, dp(3));
            params.setMargins(dp(2), 0, dp(2), 0);
            indicator.addView(bar, params);
        }
    }

    private static class HiddenEventMarker {
        int color;
        float ratio;

        HiddenEventMarker(int color, float ratio) {
            this.color = color;
            this.ratio = ratio;
        }
    }

    private String formatEventDateRange(PeriodEvent event) {
        if (event.startDate.equals(event.endDate)) return "";
        return String.format(Locale.KOREAN, "%02d.%02d-%02d.%02d",
                event.startDate.getMonthValue(), event.startDate.getDayOfMonth(),
                event.endDate.getMonthValue(), event.endDate.getDayOfMonth());
    }

    private List<PeriodEvent> eventsCovering(LocalDate date, List<PeriodEvent> events) {
        List<PeriodEvent> result = new ArrayList<>();
        for (PeriodEvent event : events) {
            if (event.covers(date)) result.add(event);
        }
        return result;
    }

    private ShiftResult calculateShift(LocalDate date) {
        return ShiftCalculator.calculate(db, date);
    }

    private void showDayDetail(final LocalDate date) {
        ShiftResult result = calculateShift(date);
        List<PeriodEvent> events = db.getEventsForDate(date);

        ScrollView scrollView = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(14), dp(18), dp(10));
        scrollView.addView(root);

        TextView title = new TextView(this);
        title.setText(date.format(DateUtil.KOREAN_DATE));
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        root.addView(title, matchWrap());

        addInfoLine(root, "휴일", result.holidayLabel == null ? "아님" : result.holidayLabel);
        addInfoLine(root, "기본 순번", result.baseShift == null ? "-" : result.baseShift.name);
        addInfoLine(root, "최종 표시", result.finalShift == null ? "-" : result.finalShift.name + (result.manualOverride ? "  (수동 변경)" : ""));

        TextView eventTitle = new TextView(this);
        eventTitle.setText("\n기간 일정");
        eventTitle.setTypeface(Typeface.DEFAULT_BOLD);
        eventTitle.setTextSize(16);
        root.addView(eventTitle, matchWrap());

        if (events.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("등록된 기간 일정 없음");
            empty.setTextColor(Color.GRAY);
            root.addView(empty, matchWrap());
        } else {
            for (PeriodEvent event : events) {
                addEventRow(root, event, date);
            }
        }

        Button shiftButton = new Button(this);
        shiftButton.setText("이 날짜 근무 변경");
        root.addView(shiftButton, matchWrap());

        Button eventButton = new Button(this);
        eventButton.setText("기간 일정 추가");
        root.addView(eventButton, matchWrap());

        Button closeButton = new Button(this);
        closeButton.setText("닫기");
        root.addView(closeButton, matchWrap());

        final AlertDialog dialog = new AlertDialog.Builder(this).setView(scrollView).create();
        shiftButton.setOnClickListener(v -> {
            dialog.dismiss();
            showShiftOverrideDialog(date);
        });
        eventButton.setOnClickListener(v -> {
            dialog.dismiss();
            showAddEventDialog(date);
        });
        closeButton.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private void addInfoLine(LinearLayout root, String label, String value) {
        TextView tv = new TextView(this);
        tv.setText(label + ": " + value);
        tv.setTextSize(15);
        tv.setPadding(0, dp(5), 0, 0);
        root.addView(tv, matchWrap());
    }

    private void addEventRow(LinearLayout root, final PeriodEvent event, final LocalDate selectedDate) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));

        View colorView = new View(this);
        colorView.setBackgroundColor(event.color);
        row.addView(colorView, new LinearLayout.LayoutParams(dp(12), dp(36)));

        TextView text = new TextView(this);
        String memoPart = event.memo == null || event.memo.trim().isEmpty() ? "" : "\n" + event.memo;
        text.setText(event.title + "\n" + DateUtil.iso(event.startDate) + " ~ " + DateUtil.iso(event.endDate) + memoPart);
        text.setTextSize(13);
        text.setPadding(dp(8), 0, dp(8), 0);
        row.addView(text, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        Button edit = new Button(this);
        edit.setText("수정");
        edit.setTextSize(12);
        row.addView(edit, new LinearLayout.LayoutParams(dp(66), LinearLayout.LayoutParams.WRAP_CONTENT));

        Button delete = new Button(this);
        delete.setText("삭제");
        delete.setTextSize(12);
        row.addView(delete, new LinearLayout.LayoutParams(dp(66), LinearLayout.LayoutParams.WRAP_CONTENT));

        edit.setOnClickListener(v -> showEditEventDialog(event, selectedDate, () -> {
            String memoPartUpdated = event.memo == null || event.memo.trim().isEmpty() ? "" : "\n" + event.memo;
            text.setText(event.title + "\n" + DateUtil.iso(event.startDate) + " ~ " + DateUtil.iso(event.endDate) + memoPartUpdated);
            colorView.setBackgroundColor(event.color);
        }));
        delete.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("기간 일정 삭제")
                .setMessage("'" + event.title + "' 일정을 삭제할까요?")
                .setPositiveButton("삭제", (dialog, which) -> {
                    db.deletePeriodEvent(event.id);
                    root.removeView(row);
                    renderMonth();
                    updateSelectedMemoPanel(selectedDate);
                    Toast.makeText(this, "삭제했습니다.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("취소", null)
                .show());
        root.addView(row, matchWrap());
    }

    private void showShiftOverrideDialog(final LocalDate date) {
        final List<ShiftType> types = db.getAllShiftTypes();
        String[] items = new String[types.size() + 1];
        items[0] = "자동 계산으로 되돌리기";
        for (int i = 0; i < types.size(); i++) {
            ShiftType type = types.get(i);
            items[i + 1] = type.name + " (" + type.category + ")";
        }

        new AlertDialog.Builder(this)
                .setTitle(date.format(DateUtil.SHORT_DATE) + " 근무 변경")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        db.clearShiftOverride(date);
                        Toast.makeText(this, "자동 계산으로 되돌렸습니다.", Toast.LENGTH_SHORT).show();
                    } else {
                        ShiftType selected = types.get(which - 1);
                        db.setShiftOverride(date, selected.id);
                        Toast.makeText(this, selected.name + "으로 변경했습니다.", Toast.LENGTH_SHORT).show();
                    }

                    renderMonth();
                    showDayDetail(date);
                    AlarmScheduler.scheduleAllEnabledAsync(getApplicationContext());
                })
                .show();
    }

    private void showAddEventDialog(final LocalDate selectedDate) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(10), dp(18), 0);

        final EditText titleInput = new EditText(this);
        titleInput.setHint("일정 제목 예: 일주일 작업");
        titleInput.setSingleLine(true);
        root.addView(titleInput, matchWrap());

        final LocalDate[] startDate = new LocalDate[]{selectedDate};
        final LocalDate[] endDate = new LocalDate[]{selectedDate};

        final TextView startText = new TextView(this);
        startText.setText("시작: " + DateUtil.iso(startDate[0]));
        startText.setTextSize(15);
        root.addView(startText, matchWrap());

        Button startButton = new Button(this);
        startButton.setText("시작 날짜 선택");
        startButton.setOnClickListener(v -> pickDate(startDate[0], picked -> {
            startDate[0] = picked;
            startText.setText("시작: " + DateUtil.iso(startDate[0]));
        }));
        root.addView(startButton, matchWrap());

        final TextView endText = new TextView(this);
        endText.setText("종료: " + DateUtil.iso(endDate[0]));
        endText.setTextSize(15);
        root.addView(endText, matchWrap());

        Button endButton = new Button(this);
        endButton.setText("종료 날짜 선택");
        endButton.setOnClickListener(v -> pickDate(endDate[0], picked -> {
            endDate[0] = picked;
            endText.setText("종료: " + DateUtil.iso(endDate[0]));
        }));
        root.addView(endButton, matchWrap());

        final EditText memoInput = new EditText(this);
        memoInput.setHint("메모 선택사항");
        memoInput.setMinLines(2);
        memoInput.setGravity(Gravity.TOP);
        root.addView(memoInput, matchWrap());

        TextView colorLabel = new TextView(this);
        colorLabel.setText("색상 선택");
        colorLabel.setTypeface(Typeface.DEFAULT_BOLD);
        colorLabel.setPadding(0, dp(8), 0, dp(4));
        root.addView(colorLabel, matchWrap());

        final int[] selectedColor = new int[]{eventPalette[0]};
        final TextView colorPreview = new TextView(this);
        colorPreview.setText("선택된 색상");
        colorPreview.setGravity(Gravity.CENTER);
        colorPreview.setTextColor(Color.WHITE);
        colorPreview.setBackground(makeRoundBackground(selectedColor[0], dp(6)));
        root.addView(colorPreview, matchWrap());

        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int color : eventPalette) {
            Button colorButton = new Button(this);
            colorButton.setText(" ");
            colorButton.setBackground(makeRoundBackground(color, dp(8)));
            colorButton.setOnClickListener(v -> {
                selectedColor[0] = color;
                colorPreview.setBackground(makeRoundBackground(selectedColor[0], dp(6)));
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, dp(46), 1);
            cp.setMargins(dp(2), dp(2), dp(2), dp(2));
            colorRow.addView(colorButton, cp);
        }
        root.addView(colorRow, matchWrap());

        new AlertDialog.Builder(this)
                .setTitle("기간 일정 추가")
                .setView(wrapInScrollView(root))
                .setPositiveButton("저장", (dialog, which) -> {
                    String title = titleInput.getText().toString().trim();
                    String memo = memoInput.getText().toString().trim();
                    if (title.isEmpty()) {
                        title = memo.isEmpty() ? "일정" : "메모";
                    }
                    if (endDate[0].isBefore(startDate[0])) {
                        Toast.makeText(this, "종료 날짜가 시작 날짜보다 빠릅니다.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    db.addPeriodEvent(title, startDate[0], endDate[0], selectedColor[0], memo);
                    Toast.makeText(this, "기간 일정을 추가했습니다.", Toast.LENGTH_SHORT).show();
                    renderMonth();
                    updateSelectedMemoPanel(selectedDate);
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void showEditEventDialog(final PeriodEvent event, final LocalDate selectedDate) {
        showEditEventDialog(event, selectedDate, null);
    }

    private void showEditEventDialog(final PeriodEvent event, final LocalDate selectedDate, final Runnable afterSave) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(10), dp(18), 0);

        final EditText titleInput = new EditText(this);
        titleInput.setHint("일정 제목");
        titleInput.setSingleLine(true);
        titleInput.setText(event.title);
        root.addView(titleInput, matchWrap());

        final LocalDate[] startDate = new LocalDate[]{event.startDate};
        final LocalDate[] endDate = new LocalDate[]{event.endDate};

        final TextView startText = new TextView(this);
        startText.setText("시작: " + DateUtil.iso(startDate[0]));
        startText.setTextSize(15);
        root.addView(startText, matchWrap());

        Button startButton = new Button(this);
        startButton.setText("시작 날짜 선택");
        startButton.setOnClickListener(v -> pickDate(startDate[0], picked -> {
            startDate[0] = picked;
            startText.setText("시작: " + DateUtil.iso(startDate[0]));
        }));
        root.addView(startButton, matchWrap());

        final TextView endText = new TextView(this);
        endText.setText("종료: " + DateUtil.iso(endDate[0]));
        endText.setTextSize(15);
        root.addView(endText, matchWrap());

        Button endButton = new Button(this);
        endButton.setText("종료 날짜 선택");
        endButton.setOnClickListener(v -> pickDate(endDate[0], picked -> {
            endDate[0] = picked;
            endText.setText("종료: " + DateUtil.iso(endDate[0]));
        }));
        root.addView(endButton, matchWrap());

        final EditText memoInput = new EditText(this);
        memoInput.setHint("메모 선택사항");
        memoInput.setMinLines(2);
        memoInput.setGravity(Gravity.TOP);
        memoInput.setText(event.memo == null ? "" : event.memo);
        root.addView(memoInput, matchWrap());

        TextView colorLabel = new TextView(this);
        colorLabel.setText("색상 선택");
        colorLabel.setTypeface(Typeface.DEFAULT_BOLD);
        colorLabel.setPadding(0, dp(8), 0, dp(4));
        root.addView(colorLabel, matchWrap());

        final int[] selectedColor = new int[]{event.color};
        final TextView colorPreview = new TextView(this);
        colorPreview.setText("선택된 색상");
        colorPreview.setGravity(Gravity.CENTER);
        colorPreview.setTextColor(contrastTextColor(selectedColor[0]));
        colorPreview.setBackground(makeRoundBackground(selectedColor[0], dp(6)));
        root.addView(colorPreview, matchWrap());

        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int color : eventPalette) {
            Button colorButton = new Button(this);
            colorButton.setText(" ");
            colorButton.setBackground(makeRoundBackground(color, dp(8)));
            colorButton.setOnClickListener(v -> {
                selectedColor[0] = color;
                colorPreview.setTextColor(contrastTextColor(selectedColor[0]));
                colorPreview.setBackground(makeRoundBackground(selectedColor[0], dp(6)));
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, dp(46), 1);
            cp.setMargins(dp(2), dp(2), dp(2), dp(2));
            colorRow.addView(colorButton, cp);
        }
        root.addView(colorRow, matchWrap());

        new AlertDialog.Builder(this)
                .setTitle("기간 일정 수정")
                .setView(wrapInScrollView(root))
                .setPositiveButton("저장", (dialog, which) -> {
                    String title = titleInput.getText().toString().trim();
                    String memo = memoInput.getText().toString().trim();
                    if (title.isEmpty()) title = memo.isEmpty() ? "일정" : "메모";
                    if (endDate[0].isBefore(startDate[0])) {
                        Toast.makeText(this, "종료 날짜가 시작 날짜보다 빠릅니다.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    db.updatePeriodEvent(event.id, title, startDate[0], endDate[0], selectedColor[0], memo);
                    event.title = title;
                    event.startDate = startDate[0];
                    event.endDate = endDate[0];
                    event.color = selectedColor[0];
                    event.memo = memo;
                    Toast.makeText(this, "기간 일정을 수정했습니다.", Toast.LENGTH_SHORT).show();
                    renderMonth();
                    updateSelectedMemoPanel(selectedDate);
                    if (afterSave != null) afterSave.run();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private interface DatePickedCallback {
        void onPicked(LocalDate date);
    }

    private void pickDate(LocalDate initialDate, final DatePickedCallback callback) {
        DatePickerDialog dialog = new DatePickerDialog(this,
                (DatePicker view, int year, int month, int dayOfMonth) -> callback.onPicked(LocalDate.of(year, month + 1, dayOfMonth)),
                initialDate.getYear(), initialDate.getMonthValue() - 1, initialDate.getDayOfMonth());
        dialog.show();
    }

    private void confirmDeleteEvent(final PeriodEvent event, final LocalDate selectedDate) {
        new AlertDialog.Builder(this)
                .setTitle("기간 일정 삭제")
                .setMessage("'" + event.title + "' 일정을 삭제할까요?")
                .setPositiveButton("삭제", (dialog, which) -> {
                    db.deletePeriodEvent(event.id);
                    Toast.makeText(this, "삭제했습니다.", Toast.LENGTH_SHORT).show();
                    renderMonth();
                    updateSelectedMemoPanel(selectedDate);
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void showAlarmManager() {
        requestNotificationPermissionIfNeeded();
        if (!AlarmScheduler.canScheduleExact(this)) {
            showExactAlarmPermissionDialog();
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(10), dp(18), dp(4));

        Button allButton = new Button(this);
        allButton.setText("전체 알람 보기");
        root.addView(allButton, matchWrap());

        Button addBasic = new Button(this);
        addBasic.setText("기본 알람 만들기");
        root.addView(addBasic, matchWrap());

        Button addShift = new Button(this);
        addShift.setText("3교대 조건 알람 만들기");
        root.addView(addShift, matchWrap());

        Button soundButton = new Button(this);
        soundButton.setText("기본 알람음 설정");
        root.addView(soundButton, matchWrap());

        Button permissionButton = new Button(this);
        permissionButton.setText("알람/배터리 권한 안내");
        root.addView(permissionButton, matchWrap());

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("알람")
                .setView(wrapInScrollView(root))
                .setNegativeButton("닫기", null)
                .create();

        allButton.setOnClickListener(v -> { dialog.dismiss(); showAlarmListForFolder(-1L, "전체 알람", false); });
        addBasic.setOnClickListener(v -> { dialog.dismiss(); showAddBasicAlarmDialog(); });
        addShift.setOnClickListener(v -> { dialog.dismiss(); showAddShiftAlarmDialog(); });
        soundButton.setOnClickListener(v -> showDefaultAlarmSoundDialog());
        permissionButton.setOnClickListener(v -> showAlarmPermissionGuide());
        dialog.show();
    }

    private interface SoundPickedCallback {
        void onPicked(String soundUri);
    }

    private void showDefaultAlarmSoundDialog() {
        final String current = db.getDefaultAlarmSound();
        new AlertDialog.Builder(this)
                .setTitle("기본 알람음 설정")
                .setMessage("현재: " + AlarmSound.title(this, current) + "\n\n"
                        + "알람마다 따로 지정하지 않으면 이 알람음이 울립니다.\n"
                        + "알람별 알람음은 알람 만들기/수정 화면에서 바꿀 수 있습니다.")
                .setPositiveButton("변경", (dialog, which) -> showSoundSourcePicker(
                        "기본 알람음 선택", AlarmSound.PHONE_DEFAULT_LABEL + " 사용", current, picked -> {
                            db.setDefaultAlarmSound(picked);
                            Toast.makeText(this, "기본 알람음: " + AlarmSound.title(this, picked), Toast.LENGTH_SHORT).show();
                        }))
                .setNegativeButton("닫기", null)
                .show();
    }

    private void showSoundSourcePicker(String title, String defaultOptionLabel, final String currentSound, final SoundPickedCallback callback) {
        String[] items = new String[]{
                defaultOptionLabel,
                "알람음 목록에서 선택",
                "벨소리 목록에서 선택",
                "음악 파일에서 선택"
        };
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(items, (dialog, which) -> {
                    if (which == 0) callback.onPicked("");
                    else if (which == 1) openRingtonePicker(RingtoneManager.TYPE_ALARM, currentSound, callback);
                    else if (which == 2) openRingtonePicker(RingtoneManager.TYPE_RINGTONE, currentSound, callback);
                    else openSoundFilePicker(callback);
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void openRingtonePicker(int ringtoneType, String currentSound, SoundPickedCallback callback) {
        try {
            Intent intent = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
            intent.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, ringtoneType);
            intent.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "알람음 선택");
            intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
            intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false);
            Uri existing = AlarmSound.parse(currentSound);
            if (existing == null) existing = RingtoneManager.getActualDefaultRingtoneUri(this, ringtoneType);
            if (existing != null) intent.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existing);
            pendingSoundCallback = callback;
            startActivityForResult(intent, REQUEST_SOUND_RINGTONE);
        } catch (Exception e) {
            pendingSoundCallback = null;
            Toast.makeText(this, "알람음 선택 화면을 열지 못했습니다.", Toast.LENGTH_LONG).show();
        }
    }

    private void openSoundFilePicker(SoundPickedCallback callback) {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("audio/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            pendingSoundCallback = callback;
            startActivityForResult(intent, REQUEST_SOUND_FILE);
        } catch (Exception e) {
            pendingSoundCallback = null;
            Toast.makeText(this, "음악 파일 선택 화면을 열지 못했습니다.", Toast.LENGTH_LONG).show();
        }
    }

    private void handleSoundPickResult(int requestCode, int resultCode, Intent data) {
        SoundPickedCallback callback = pendingSoundCallback;
        pendingSoundCallback = null;
        if (resultCode != RESULT_OK || data == null || callback == null) return;

        Uri picked;
        if (requestCode == REQUEST_SOUND_RINGTONE) {
            picked = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
        } else {
            picked = data.getData();
            if (picked != null) {
                try {
                    getContentResolver().takePersistableUriPermission(picked, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignored) { }
            }
        }
        if (picked == null) {
            Toast.makeText(this, "알람음을 선택하지 않았습니다.", Toast.LENGTH_SHORT).show();
            return;
        }
        callback.onPicked(picked.toString());
    }

    private Button makeAlarmSoundButton(final String[] soundUri) {
        final Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(alarmSoundButtonLabel(soundUri[0]));
        button.setOnClickListener(v -> showSoundSourcePicker("알람음 선택", "앱 기본 알람음 사용", soundUri[0], picked -> {
            soundUri[0] = picked;
            button.setText(alarmSoundButtonLabel(picked));
        }));
        return button;
    }

    private String alarmSoundButtonLabel(String soundUri) {
        if (AlarmSound.isEmpty(soundUri)) {
            return "알람음: 앱 기본 (" + AlarmSound.title(this, db.getDefaultAlarmSound()) + ")";
        }
        return "알람음: " + AlarmSound.title(this, soundUri);
    }

    private void showAddAlarmFolderDialog(final Runnable afterAdd) {
        final EditText input = new EditText(this);
        input.setHint("폴더 이름");
        input.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle("알람 폴더 만들기")
                .setView(input)
                .setPositiveButton("저장", (dialog, which) -> {
                    db.addAlarmFolder(input.getText().toString().trim());
                    Toast.makeText(this, "폴더를 만들었습니다.", Toast.LENGTH_SHORT).show();
                    if (afterAdd != null) afterAdd.run();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void showAlarmList() {
        showAlarmListForFolder(-1L, "전체 알람", false);
    }

    private void showAlarmListForFolder(final long folderId, final String titleText, final boolean canDeleteFolder) {
        requestNotificationPermissionIfNeeded();

        ScrollView scrollView = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(8), dp(14), dp(8));
        scrollView.addView(root);

        final AlertDialog[] dialogRef = new AlertDialog[1];
        final Runnable refresh = () -> {
            if (dialogRef[0] != null) dialogRef[0].dismiss();
            showAlarmListForFolder(folderId, titleText, canDeleteFolder);
        };

        if (canDeleteFolder) {
            TextView folderHeader = new TextView(this);
            folderHeader.setText("← " + titleText + "   오른쪽으로 밀면 전체 알람");
            folderHeader.setTextSize(14);
            folderHeader.setTypeface(Typeface.DEFAULT_BOLD);
            folderHeader.setTextColor(Color.rgb(0, 122, 255));
            folderHeader.setPadding(0, dp(4), 0, dp(6));
            final float[] folderSwipeStartX = new float[]{0f};
            folderHeader.setOnTouchListener((v, event) -> {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    folderSwipeStartX[0] = event.getX();
                } else if (event.getAction() == MotionEvent.ACTION_UP) {
                    float dx = event.getX() - folderSwipeStartX[0];
                    if (dx > dp(60)) {
                        if (dialogRef[0] != null) dialogRef[0].dismiss();
                        showAlarmListForFolder(-1L, "전체 알람", false);
                        return true;
                    }
                }
                return true;
            });
            root.addView(folderHeader, matchWrap());
        }

        if (folderId < 0) {
            List<AlarmFolder> folders = db.getAlarmFolders();
            for (AlarmFolder folder : folders) {
                Button folderButton = new Button(this);
                folderButton.setText("📁 " + folder.name);
                root.addView(folderButton, matchWrap());
                folderButton.setOnClickListener(v -> {
                    if (dialogRef[0] != null) dialogRef[0].dismiss();
                    showAlarmListForFolder(folder.id, folder.name, true);
                });
            }
        }

        List<AlarmItem> alarms = folderId < 0 ? db.getAlarmsInFolder(AlarmItem.FOLDER_NONE) : db.getAlarmsInFolder(folderId);

        if (alarms.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(folderId < 0 ? "폴더 밖 알람 없음" : "이 폴더에 알람 없음");
            empty.setTextColor(Color.GRAY);
            empty.setPadding(0, dp(12), 0, dp(8));
            root.addView(empty, matchWrap());
        } else {
            for (int i = 0; i < alarms.size(); i++) {
                long previousId = i > 0 ? alarms.get(i - 1).id : -1L;
                long nextId = i < alarms.size() - 1 ? alarms.get(i + 1).id : -1L;
                addAlarmRow(root, alarms.get(i), folderId, refresh, previousId, nextId);
            }
        }

        if (canDeleteFolder) {
            Button deleteFolder = new Button(this);
            deleteFolder.setText("이 폴더 삭제");
            root.addView(deleteFolder, matchWrap());
            deleteFolder.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("폴더 삭제")
                    .setMessage("폴더를 삭제해도 알람은 삭제되지 않고 폴더 밖으로 이동합니다. 삭제할까요?")
                    .setPositiveButton("삭제", (d, w) -> {
                        db.deleteAlarmFolder(folderId);
                        Toast.makeText(this, "폴더를 삭제했습니다.", Toast.LENGTH_SHORT).show();
                        if (dialogRef[0] != null) dialogRef[0].dismiss();
                        showAlarmListForFolder(-1L, "전체 알람", false);
                    })
                    .setNegativeButton("취소", null)
                    .show());
        }

        Button closeButton = new Button(this);
        closeButton.setText("닫기");
        root.addView(closeButton, matchWrap());

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(titleText)
                .setView(scrollView)
                .create();
        dialogRef[0] = dialog;
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                d.dismiss();
                if (canDeleteFolder) showAlarmListForFolder(-1L, "전체 알람", false);
                else showAlarmManager();
                return true;
            }
            return false;
        });
        closeButton.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private Button makeSmallAlarmButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(12);
        button.setAllCaps(false);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setPadding(0, dp(4), 0, dp(4));
        return button;
    }

    private void addAlarmRow(LinearLayout root, final AlarmItem alarm, final long currentFolderId, final Runnable refresh, final long previousAlarmId, final long nextAlarmId) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(10), dp(8), dp(10), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(242, 242, 247));
        bg.setCornerRadius(dp(12));
        box.setBackground(bg);
        LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        boxParams.setMargins(0, dp(6), 0, dp(3));
        root.addView(box, boxParams);

        TextView title = new TextView(this);
        setAlarmTitleText(title, alarm);
        title.setTextSize(15);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(title, matchWrap());

        TextView desc = new TextView(this);
        desc.setText(describeAlarm(alarm));
        desc.setTextSize(12);
        desc.setTextColor(Color.rgb(72, 72, 74));
        desc.setPadding(0, dp(3), 0, dp(3));
        box.addView(desc, matchWrap());

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        box.addView(buttons, matchWrap());

        Button toggle = makeSmallAlarmButton(alarm.enabled ? "끄기" : "켜기");
        buttons.addView(toggle, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        Button edit = makeSmallAlarmButton("수정");
        buttons.addView(edit, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        Button delete = makeSmallAlarmButton("삭제");
        buttons.addView(delete, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        box.setOnLongClickListener(v -> {
            showAlarmLongPressMenu(alarm, previousAlarmId, nextAlarmId, refresh);
            return true;
        });

        toggle.setOnClickListener(v -> {
            if (alarm.enabled) {
                db.updateAlarmEnabled(alarm.id, false);
                db.updateAlarmNextTrigger(alarm.id, -1L);
                AlarmScheduler.cancelAlarm(this, alarm.id);
                alarm.enabled = false;
                alarm.nextTriggerMillis = -1L;
                Toast.makeText(this, "알람을 껐습니다.", Toast.LENGTH_SHORT).show();
            } else {
                db.updateAlarmEnabled(alarm.id, true);
                alarm.enabled = true;
                AlarmScheduler.scheduleAlarm(this, alarm.id);
                AlarmItem updated = db.getAlarm(alarm.id);
                if (updated != null) alarm.nextTriggerMillis = updated.nextTriggerMillis;
                Toast.makeText(this, "알람을 켰습니다.", Toast.LENGTH_SHORT).show();
            }
            setAlarmTitleText(title, alarm);
            desc.setText(describeAlarm(alarm));
            toggle.setText(alarm.enabled ? "끄기" : "켜기");
        });
        edit.setOnClickListener(v -> {
            if (AlarmItem.MODE_SHIFT.equals(alarm.alarmMode)) showEditShiftAlarmDialog(alarm, title, desc, toggle);
            else showEditBasicAlarmDialog(alarm, title, desc, toggle);
        });
        delete.setOnClickListener(v -> confirmDeleteAlarm(alarm, root, box));
    }

    private void showAlarmLongPressMenu(final AlarmItem alarm, final long previousAlarmId, final long nextAlarmId, final Runnable refresh) {
        String[] items = new String[]{"▲ 위로 이동", "▼ 아래로 이동", "폴더 이동", "폴더 만들기", "알람 복사"};
        new AlertDialog.Builder(this)
                .setTitle("알람 위치/분류")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        if (previousAlarmId > 0 && db.swapAlarmOrder(alarm.id, previousAlarmId)) refresh.run();
                        else Toast.makeText(this, "위로 이동할 수 없습니다.", Toast.LENGTH_SHORT).show();
                    } else if (which == 1) {
                        if (nextAlarmId > 0 && db.swapAlarmOrder(alarm.id, nextAlarmId)) refresh.run();
                        else Toast.makeText(this, "아래로 이동할 수 없습니다.", Toast.LENGTH_SHORT).show();
                    } else if (which == 2) {
                        showAlarmFolderPicker(alarm, refresh);
                    } else if (which == 3) {
                        showAddAlarmFolderDialog(refresh);
                    } else {
                        copyAlarmDisabled(alarm, refresh);
                    }
                })
                .show();
    }

    private void copyAlarmDisabled(final AlarmItem source, final Runnable refresh) {
        long newId = db.addAlarm(
                source.title + " 복사",
                source.memo,
                source.alarmMode,
                source.hour,
                source.minute,
                DateUtil.parse(source.startDate),
                source.repeatType,
                source.shiftTypeId,
                source.holidayFilter,
                source.weekdayMask,
                source.vibrate);
        if (newId > 0) {
            db.updateAlarmEnabled(newId, false);
            db.updateAlarmNextTrigger(newId, -1L);
            db.updateAlarmFolder(newId, source.folderId);
            db.updateAlarmSound(newId, source.soundUri);
            if (AlarmItem.MODE_SHIFT.equals(source.alarmMode)) {
                List<AlarmCondition> oldConditions = db.getAlarmConditions(source.id);
                List<AlarmCondition> newConditions = new ArrayList<>();
                for (int i = 0; i < oldConditions.size(); i++) {
                    newConditions.add(oldConditions.get(i).copyForAlarm(newId, i + 1));
                }
                if (!newConditions.isEmpty()) db.replaceAlarmConditions(newId, newConditions);
            }
            Toast.makeText(this, "알람을 꺼진 상태로 복사했습니다.", Toast.LENGTH_SHORT).show();
            if (refresh != null) refresh.run();
        }
    }

    private void showAlarmFolderPicker(final AlarmItem alarm, final Runnable refresh) {
        List<AlarmFolder> folders = db.getAlarmFolders();
        String[] items = new String[folders.size() + 1];
        items[0] = "폴더 밖";
        for (int i = 0; i < folders.size(); i++) items[i + 1] = folders.get(i).name;
        new AlertDialog.Builder(this)
                .setTitle("알람 폴더 이동")
                .setItems(items, (dialog, which) -> {
                    long targetFolder = which == 0 ? AlarmItem.FOLDER_NONE : folders.get(which - 1).id;
                    db.updateAlarmFolder(alarm.id, targetFolder);
                    alarm.folderId = targetFolder;
                    Toast.makeText(this, "폴더를 변경했습니다.", Toast.LENGTH_SHORT).show();
                    if (refresh != null) refresh.run();
                })
                .show();
    }

    private void confirmDeleteAlarm(final AlarmItem alarm, final LinearLayout listRoot, final View alarmBox) {
        new AlertDialog.Builder(this)
                .setTitle("알람 삭제")
                .setMessage("'" + alarm.title + "' 알람을 삭제할까요?")
                .setPositiveButton("삭제", (dialog, which) -> {
                    AlarmScheduler.cancelAlarm(this, alarm.id);
                    db.deleteAlarm(alarm.id);
                    listRoot.removeView(alarmBox);
                    Toast.makeText(this, "알람을 삭제했습니다.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void showAddBasicAlarmDialog() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(10), dp(18), 0);

        final EditText titleInput = new EditText(this);
        titleInput.setHint("알람 제목 예: 약 먹기");
        titleInput.setSingleLine(true);
        titleInput.setText("알람");
        root.addView(titleInput, matchWrap());

        final EditText memoInput = new EditText(this);
        memoInput.setHint("메모 선택사항");
        memoInput.setMinLines(2);
        memoInput.setGravity(Gravity.TOP);
        root.addView(memoInput, matchWrap());

        java.time.LocalDateTime defaultDateTime = java.time.LocalDateTime.now().plusMinutes(2);
        final LocalDate[] selectedDate = new LocalDate[]{defaultDateTime.toLocalDate()};
        final TextView dateText = new TextView(this);
        dateText.setText("날짜: " + DateUtil.iso(selectedDate[0]));
        dateText.setTextSize(15);
        root.addView(dateText, matchWrap());

        Button dateButton = new Button(this);
        dateButton.setText("날짜 선택");
        dateButton.setOnClickListener(v -> pickDate(selectedDate[0], picked -> {
            selectedDate[0] = picked;
            dateText.setText("날짜: " + DateUtil.iso(selectedDate[0]));
        }));
        root.addView(dateButton, matchWrap());

        java.time.LocalTime defaultTime = defaultDateTime.toLocalTime();
        final int[] alarmTime = new int[]{defaultTime.getHour(), defaultTime.getMinute()};
        root.addView(createTimeWheelView(alarmTime), matchWrap());

        final String[] repeatType = new String[]{AlarmItem.REPEAT_ONCE};
        Button repeatButton = new Button(this);
        repeatButton.setText("반복: 한번만");
        repeatButton.setOnClickListener(v -> showRepeatPicker(repeatType, repeatButton));
        root.addView(repeatButton, matchWrap());

        final String[] soundUri = new String[]{""};
        root.addView(makeAlarmSoundButton(soundUri), matchWrap());

        new AlertDialog.Builder(this)
                .setTitle("기본 알람 추가")
                .setView(wrapInScrollView(root))
                .setPositiveButton("저장", (dialog, which) -> {
                    int hour = alarmTime[0];
                    int minute = alarmTime[1];
                    if (AlarmItem.REPEAT_ONCE.equals(repeatType[0])) {
                        java.time.LocalDateTime candidate = java.time.LocalDateTime.of(
                                selectedDate[0], java.time.LocalTime.of(hour, minute));
                        if (!candidate.isAfter(java.time.LocalDateTime.now())) {
                            Toast.makeText(this, "한번만 알람은 미래 시간을 선택해야 합니다.", Toast.LENGTH_LONG).show();
                            return;
                        }
                    }
                    long id = db.addAlarm(
                            titleInput.getText().toString().trim(),
                            memoInput.getText().toString().trim(),
                            AlarmItem.MODE_BASIC,
                            hour,
                            minute,
                            selectedDate[0],
                            repeatType[0],
                            AlarmItem.SHIFT_ANY,
                            AlarmItem.HOLIDAY_ANY,
                            AlarmItem.WEEKDAY_ALL_MASK,
                            true);
                    db.updateAlarmSound(id, soundUri[0]);
                    AlarmScheduler.scheduleAlarm(this, id);
                    Toast.makeText(this, "알람을 추가했습니다.", Toast.LENGTH_SHORT).show();
                    showAlarmList();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void showAddShiftAlarmDialog() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(10), dp(18), 0);

        final EditText titleInput = new EditText(this);
        titleInput.setHint("알람 제목 예: 주간 출근 준비");
        titleInput.setSingleLine(true);
        titleInput.setText("3교대 알람");
        root.addView(titleInput, matchWrap());

        final EditText memoInput = new EditText(this);
        memoInput.setHint("메모 선택사항");
        memoInput.setMinLines(2);
        memoInput.setGravity(Gravity.TOP);
        root.addView(memoInput, matchWrap());

        final int[] alarmTime = new int[]{8, 0};
        root.addView(createTimeWheelView(alarmTime), matchWrap());

        final LocalDate[] startDate = new LocalDate[]{LocalDate.now()};
        final TextView startText = new TextView(this);
        startText.setText("적용 시작일: " + DateUtil.iso(startDate[0]));
        startText.setTextSize(15);
        root.addView(startText, matchWrap());

        Button startButton = new Button(this);
        startButton.setText("적용 시작일 선택");
        startButton.setOnClickListener(v -> pickDate(startDate[0], picked -> {
            startDate[0] = picked;
            startText.setText("적용 시작일: " + DateUtil.iso(startDate[0]));
        }));
        root.addView(startButton, matchWrap());

        final List<AlarmCondition> conditionGroups = new ArrayList<>();
        conditionGroups.add(new AlarmCondition(-1L, -1L, 1, AlarmItem.SHIFT_ANY, AlarmItem.HOLIDAY_ANY, AlarmItem.WEEKDAY_ALL_MASK));
        LinearLayout conditionRoot = new LinearLayout(this);
        conditionRoot.setOrientation(LinearLayout.VERTICAL);
        root.addView(conditionRoot, matchWrap());
        renderConditionGroups(conditionRoot, conditionGroups);

        Button addConditionButton = new Button(this);
        addConditionButton.setText("OR 조건세트 추가");
        addConditionButton.setOnClickListener(v -> showAddConditionGroupDialog(conditionGroups, conditionRoot));
        root.addView(addConditionButton, matchWrap());

        final String[] soundUri = new String[]{""};
        root.addView(makeAlarmSoundButton(soundUri), matchWrap());

        new AlertDialog.Builder(this)
                .setTitle("3교대 조건 알람 추가")
                .setView(wrapInScrollView(root))
                .setPositiveButton("저장", (dialog, which) -> {
                    int hour = alarmTime[0];
                    int minute = alarmTime[1];
                    long id = db.addAlarm(
                            titleInput.getText().toString().trim(),
                            memoInput.getText().toString().trim(),
                            AlarmItem.MODE_SHIFT,
                            hour,
                            minute,
                            startDate[0],
                            AlarmItem.REPEAT_DAILY,
                            conditionGroups.get(0).shiftTypeId,
                            conditionGroups.get(0).holidayFilter,
                            conditionGroups.get(0).weekdayMask,
                            true);
                    db.replaceAlarmConditions(id, conditionGroups);
                    db.updateAlarmSound(id, soundUri[0]);
                    AlarmScheduler.scheduleAlarm(this, id);
                    Toast.makeText(this, "3교대 조건 알람을 추가했습니다.", Toast.LENGTH_SHORT).show();
                    showAlarmList();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void showEditBasicAlarmDialog(final AlarmItem alarm, final TextView rowTitle, final TextView rowDesc, final Button rowToggle) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(10), dp(18), 0);

        final EditText titleInput = new EditText(this);
        titleInput.setHint("알람 제목");
        titleInput.setSingleLine(true);
        titleInput.setText(alarm.title);
        root.addView(titleInput, matchWrap());

        final EditText memoInput = new EditText(this);
        memoInput.setHint("메모 선택사항");
        memoInput.setMinLines(2);
        memoInput.setGravity(Gravity.TOP);
        memoInput.setText(alarm.memo == null ? "" : alarm.memo);
        root.addView(memoInput, matchWrap());

        final LocalDate[] selectedDate = new LocalDate[]{DateUtil.parse(alarm.startDate)};
        final TextView dateText = new TextView(this);
        dateText.setText("날짜: " + DateUtil.iso(selectedDate[0]));
        dateText.setTextSize(15);
        root.addView(dateText, matchWrap());

        Button dateButton = new Button(this);
        dateButton.setText("날짜 선택");
        dateButton.setOnClickListener(v -> pickDate(selectedDate[0], picked -> {
            selectedDate[0] = picked;
            dateText.setText("날짜: " + DateUtil.iso(selectedDate[0]));
        }));
        root.addView(dateButton, matchWrap());

        final int[] alarmTime = new int[]{alarm.hour, alarm.minute};
        root.addView(createTimeWheelView(alarmTime), matchWrap());

        final String[] repeatType = new String[]{alarm.repeatType};
        Button repeatButton = new Button(this);
        repeatButton.setText("반복: " + repeatLabel(repeatType[0]));
        repeatButton.setOnClickListener(v -> showRepeatPicker(repeatType, repeatButton));
        root.addView(repeatButton, matchWrap());

        final String[] soundUri = new String[]{alarm.soundUri == null ? "" : alarm.soundUri};
        root.addView(makeAlarmSoundButton(soundUri), matchWrap());

        new AlertDialog.Builder(this)
                .setTitle("기본 알람 수정")
                .setView(wrapInScrollView(root))
                .setPositiveButton("저장", (dialog, which) -> {
                    int hour = alarmTime[0];
                    int minute = alarmTime[1];
                    if (AlarmItem.REPEAT_ONCE.equals(repeatType[0])) {
                        java.time.LocalDateTime candidate = java.time.LocalDateTime.of(
                                selectedDate[0], java.time.LocalTime.of(hour, minute));
                        if (!candidate.isAfter(java.time.LocalDateTime.now())) {
                            Toast.makeText(this, "한번만 알람은 미래 시간을 선택해야 합니다.", Toast.LENGTH_LONG).show();
                            return;
                        }
                    }
                    AlarmScheduler.cancelAlarm(this, alarm.id);
                    db.updateAlarm(
                            alarm.id,
                            titleInput.getText().toString().trim(),
                            memoInput.getText().toString().trim(),
                            AlarmItem.MODE_BASIC,
                            true,
                            hour,
                            minute,
                            selectedDate[0],
                            repeatType[0],
                            AlarmItem.SHIFT_ANY,
                            AlarmItem.HOLIDAY_ANY,
                            AlarmItem.WEEKDAY_ALL_MASK,
                            true);
                    db.updateAlarmSound(alarm.id, soundUri[0]);
                    AlarmScheduler.scheduleAlarm(this, alarm.id);
                    refreshAlarmRowAfterEdit(alarm, rowTitle, rowDesc, rowToggle);
                    Toast.makeText(this, "알람을 수정했습니다.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void showEditShiftAlarmDialog(final AlarmItem alarm, final TextView rowTitle, final TextView rowDesc, final Button rowToggle) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(10), dp(18), 0);

        final EditText titleInput = new EditText(this);
        titleInput.setHint("알람 제목");
        titleInput.setSingleLine(true);
        titleInput.setText(alarm.title);
        root.addView(titleInput, matchWrap());

        final EditText memoInput = new EditText(this);
        memoInput.setHint("메모 선택사항");
        memoInput.setMinLines(2);
        memoInput.setGravity(Gravity.TOP);
        memoInput.setText(alarm.memo == null ? "" : alarm.memo);
        root.addView(memoInput, matchWrap());

        final int[] alarmTime = new int[]{alarm.hour, alarm.minute};
        root.addView(createTimeWheelView(alarmTime), matchWrap());

        final LocalDate[] startDate = new LocalDate[]{DateUtil.parse(alarm.startDate)};
        final TextView startText = new TextView(this);
        startText.setText("적용 시작일: " + DateUtil.iso(startDate[0]));
        startText.setTextSize(15);
        root.addView(startText, matchWrap());

        Button startButton = new Button(this);
        startButton.setText("적용 시작일 선택");
        startButton.setOnClickListener(v -> pickDate(startDate[0], picked -> {
            startDate[0] = picked;
            startText.setText("적용 시작일: " + DateUtil.iso(startDate[0]));
        }));
        root.addView(startButton, matchWrap());

        final List<AlarmCondition> conditionGroups = db.getAlarmConditions(alarm.id);
        if (conditionGroups.isEmpty()) {
            conditionGroups.add(new AlarmCondition(-1L, alarm.id, 1, alarm.shiftTypeId, alarm.holidayFilter, alarm.weekdayMask));
        }
        LinearLayout conditionRoot = new LinearLayout(this);
        conditionRoot.setOrientation(LinearLayout.VERTICAL);
        root.addView(conditionRoot, matchWrap());
        renderConditionGroups(conditionRoot, conditionGroups);

        Button addConditionButton = new Button(this);
        addConditionButton.setText("OR 조건세트 추가");
        addConditionButton.setOnClickListener(v -> showAddConditionGroupDialog(conditionGroups, conditionRoot));
        root.addView(addConditionButton, matchWrap());

        final String[] soundUri = new String[]{alarm.soundUri == null ? "" : alarm.soundUri};
        root.addView(makeAlarmSoundButton(soundUri), matchWrap());

        new AlertDialog.Builder(this)
                .setTitle("3교대 조건 알람 수정")
                .setView(wrapInScrollView(root))
                .setPositiveButton("저장", (dialog, which) -> {
                    int hour = alarmTime[0];
                    int minute = alarmTime[1];
                    AlarmScheduler.cancelAlarm(this, alarm.id);
                    db.updateAlarm(
                            alarm.id,
                            titleInput.getText().toString().trim(),
                            memoInput.getText().toString().trim(),
                            AlarmItem.MODE_SHIFT,
                            true,
                            hour,
                            minute,
                            startDate[0],
                            AlarmItem.REPEAT_DAILY,
                            conditionGroups.get(0).shiftTypeId,
                            conditionGroups.get(0).holidayFilter,
                            conditionGroups.get(0).weekdayMask,
                            true);
                    db.replaceAlarmConditions(alarm.id, conditionGroups);
                    db.updateAlarmSound(alarm.id, soundUri[0]);
                    AlarmScheduler.scheduleAlarm(this, alarm.id);
                    refreshAlarmRowAfterEdit(alarm, rowTitle, rowDesc, rowToggle);
                    Toast.makeText(this, "조건 알람을 수정했습니다.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void refreshAlarmRowAfterEdit(AlarmItem alarm, TextView rowTitle, TextView rowDesc, Button rowToggle) {
        AlarmItem updated = db.getAlarm(alarm.id);
        if (updated == null) return;
        alarm.title = updated.title;
        alarm.memo = updated.memo;
        alarm.alarmMode = updated.alarmMode;
        alarm.enabled = updated.enabled;
        alarm.hour = updated.hour;
        alarm.minute = updated.minute;
        alarm.startDate = updated.startDate;
        alarm.repeatType = updated.repeatType;
        alarm.shiftTypeId = updated.shiftTypeId;
        alarm.holidayFilter = updated.holidayFilter;
        alarm.weekdayMask = updated.weekdayMask;
        alarm.vibrate = updated.vibrate;
        alarm.nextTriggerMillis = updated.nextTriggerMillis;
        alarm.soundUri = updated.soundUri;
        setAlarmTitleText(rowTitle, alarm);
        rowDesc.setText(describeAlarm(alarm));
        rowToggle.setText(alarm.enabled ? "끄기" : "켜기");
    }

    private void renderConditionGroups(LinearLayout root, final List<AlarmCondition> groups) {
        root.removeAllViews();
        TextView header = new TextView(this);
        header.setText("조건세트 OR 목록");
        header.setTextSize(15);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(header, matchWrap());

        for (int i = 0; i < groups.size(); i++) {
            final int index = i;
            AlarmCondition condition = groups.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(3), 0, dp(3));

            TextView text = new TextView(this);
            text.setText((i + 1) + ". " + describeCondition(condition));
            text.setTextSize(13);
            row.addView(text, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

            Button edit = new Button(this);
            edit.setText("수정");
            edit.setTextSize(12);
            row.addView(edit, new LinearLayout.LayoutParams(dp(64), LinearLayout.LayoutParams.WRAP_CONTENT));

            Button delete = new Button(this);
            delete.setText("삭제");
            delete.setTextSize(12);
            row.addView(delete, new LinearLayout.LayoutParams(dp(64), LinearLayout.LayoutParams.WRAP_CONTENT));

            edit.setOnClickListener(v -> showEditConditionGroupDialog(groups, index, root));
            delete.setOnClickListener(v -> {
                if (groups.size() <= 1) {
                    Toast.makeText(this, "조건세트는 최소 1개가 필요합니다.", Toast.LENGTH_SHORT).show();
                    return;
                }
                groups.remove(index);
                renderConditionGroups(root, groups);
            });
            root.addView(row, matchWrap());
        }
    }

    private void showAddConditionGroupDialog(final List<AlarmCondition> groups, final LinearLayout root) {
        AlarmCondition condition = new AlarmCondition(-1L, -1L, groups.size() + 1,
                AlarmItem.SHIFT_ANY, AlarmItem.HOLIDAY_ANY, AlarmItem.WEEKDAY_ALL_MASK);
        showConditionGroupDialog("조건세트 추가", condition, () -> {
            groups.add(condition);
            renderConditionGroups(root, groups);
        });
    }

    private void showEditConditionGroupDialog(final List<AlarmCondition> groups, final int index, final LinearLayout root) {
        AlarmCondition original = groups.get(index);
        AlarmCondition copy = new AlarmCondition(original.id, original.alarmId, original.groupOrder,
                original.shiftTypeId, original.shiftTypeIds, original.holidayFilter, original.weekdayMask);
        showConditionGroupDialog("조건세트 수정", copy, () -> {
            groups.set(index, copy);
            renderConditionGroups(root, groups);
        });
    }

    private void showConditionGroupDialog(String title, final AlarmCondition condition, final Runnable onSave) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(10), dp(18), 0);

        final String[] shiftIds = new String[]{condition.shiftTypeIds};
        Button shiftButton = new Button(this);
        shiftButton.setText("근무 조건: " + shiftNamesForAlarm(shiftIds[0]));
        shiftButton.setOnClickListener(v -> showShiftMultiConditionPicker(shiftIds, shiftButton));
        root.addView(shiftButton, matchWrap());

        final int[] holidayFilter = new int[]{condition.holidayFilter};
        Button holidayButton = new Button(this);
        holidayButton.setText("휴일 조건: " + holidayFilterLabel(holidayFilter[0]));
        holidayButton.setOnClickListener(v -> showHolidayFilterPicker(holidayFilter, holidayButton));
        root.addView(holidayButton, matchWrap());

        final int[] weekdayMask = new int[]{condition.weekdayMask};
        Button weekdayButton = new Button(this);
        weekdayButton.setText("요일 조건: " + weekdayMaskLabel(weekdayMask[0]));
        weekdayButton.setOnClickListener(v -> showWeekdayPicker(weekdayMask, weekdayButton));
        root.addView(weekdayButton, matchWrap());

        TextView tip = new TextView(this);
        tip.setText("예: [당직+토,일] 조건세트와 [당직+공휴일만+월~금] 조건세트를 모두 추가하면 OR 조건으로 작동합니다.");
        tip.setTextSize(12);
        tip.setTextColor(Color.GRAY);
        tip.setPadding(0, dp(6), 0, 0);
        root.addView(tip, matchWrap());

        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(wrapInScrollView(root))
                .setPositiveButton("저장", (dialog, which) -> {
                    condition.shiftTypeIds = shiftIds[0];
                    condition.shiftTypeId = firstShiftIdFromIds(shiftIds[0]);
                    condition.holidayFilter = holidayFilter[0];
                    condition.weekdayMask = weekdayMask[0];
                    onSave.run();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private String describeCondition(AlarmCondition condition) {
        return shiftNamesForAlarm(condition.shiftTypeIds)
                + " + " + holidayFilterLabel(condition.holidayFilter)
                + " + " + weekdayMaskLabel(condition.weekdayMask);
    }

    private void showRepeatPicker(final String[] repeatType, final Button button) {
        String[] labels = new String[]{"한번만", "매일", "매주", "매월", "매년"};
        String[] values = new String[]{AlarmItem.REPEAT_ONCE, AlarmItem.REPEAT_DAILY, AlarmItem.REPEAT_WEEKLY,
                AlarmItem.REPEAT_MONTHLY, AlarmItem.REPEAT_YEARLY};
        new AlertDialog.Builder(this)
                .setTitle("반복 선택")
                .setItems(labels, (dialog, which) -> {
                    repeatType[0] = values[which];
                    button.setText("반복: " + labels[which]);
                })
                .show();
    }

    private void showShiftConditionPicker(final long[] selectedShiftId, final Button button) {
        List<ShiftType> types = db.getAllShiftTypes();
        String[] items = new String[types.size() + 1];
        items[0] = "전체";
        for (int i = 0; i < types.size(); i++) items[i + 1] = types.get(i).name;
        new AlertDialog.Builder(this)
                .setTitle("근무 조건")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        selectedShiftId[0] = AlarmItem.SHIFT_ANY;
                        button.setText("근무 조건: 전체");
                    } else {
                        ShiftType type = types.get(which - 1);
                        selectedShiftId[0] = type.id;
                        button.setText("근무 조건: " + type.name);
                    }
                })
                .show();
    }

    private void showShiftMultiConditionPicker(final String[] selectedShiftIds, final Button button) {
        List<ShiftType> types = db.getAllShiftTypes();
        String[] items = new String[types.size() + 1];
        items[0] = "전체";
        for (int i = 0; i < types.size(); i++) items[i + 1] = types.get(i).name;

        boolean[] checked = new boolean[items.length];
        if (containsShiftId(selectedShiftIds[0], AlarmItem.SHIFT_ANY)) {
            checked[0] = true;
        } else {
            for (int i = 0; i < types.size(); i++) {
                checked[i + 1] = containsShiftId(selectedShiftIds[0], types.get(i).id);
            }
        }

        new AlertDialog.Builder(this)
                .setTitle("근무 조건")
                .setMultiChoiceItems(items, checked, (dialog, which, isChecked) -> {
                    if (which == 0 && isChecked) {
                        for (int i = 1; i < checked.length; i++) checked[i] = false;
                    } else if (which > 0 && isChecked) {
                        checked[0] = false;
                    }
                    checked[which] = isChecked;
                })
                .setPositiveButton("확인", (dialog, which) -> {
                    if (checked[0]) {
                        selectedShiftIds[0] = String.valueOf(AlarmItem.SHIFT_ANY);
                    } else {
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < types.size(); i++) {
                            if (checked[i + 1]) {
                                if (sb.length() > 0) sb.append(",");
                                sb.append(types.get(i).id);
                            }
                        }
                        if (sb.length() == 0) selectedShiftIds[0] = String.valueOf(AlarmItem.SHIFT_ANY);
                        else selectedShiftIds[0] = sb.toString();
                    }
                    button.setText("근무 조건: " + shiftNamesForAlarm(selectedShiftIds[0]));
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private boolean containsShiftId(String csv, long id) {
        if (csv == null || csv.trim().isEmpty()) return false;
        String[] parts = csv.split(",");
        for (String part : parts) {
            try {
                if (Long.parseLong(part.trim()) == id) return true;
            } catch (Exception ignored) { }
        }
        return false;
    }

    private long firstShiftIdFromIds(String csv) {
        if (csv == null || csv.trim().isEmpty()) return AlarmItem.SHIFT_ANY;
        try {
            return Long.parseLong(csv.split(",")[0].trim());
        } catch (Exception e) {
            return AlarmItem.SHIFT_ANY;
        }
    }

    private String shiftNamesForAlarm(String csv) {
        if (csv == null || csv.trim().isEmpty() || containsShiftId(csv, AlarmItem.SHIFT_ANY)) return "전체";
        StringBuilder sb = new StringBuilder();
        String[] parts = csv.split(",");
        for (String part : parts) {
            try {
                long id = Long.parseLong(part.trim());
                if (sb.length() > 0) sb.append(",");
                sb.append(shiftNameForAlarm(id));
            } catch (Exception ignored) { }
        }
        return sb.length() == 0 ? "전체" : sb.toString();
    }

    private void showHolidayFilterPicker(final int[] filter, final Button button) {
        String[] labels = new String[]{"상관없음", "공휴일만", "공휴일 제외"};
        int[] values = new int[]{AlarmItem.HOLIDAY_ANY, AlarmItem.HOLIDAY_ONLY, AlarmItem.HOLIDAY_EXCEPT_PUBLIC};
        new AlertDialog.Builder(this)
                .setTitle("휴일 조건")
                .setItems(labels, (dialog, which) -> {
                    filter[0] = values[which];
                    button.setText("휴일 조건: " + labels[which]);
                })
                .show();
    }

    private void showWeekdayPicker(final int[] weekdayMask, final Button button) {
        String[] labels = new String[]{"월", "화", "수", "목", "금", "토", "일"};
        boolean[] checked = new boolean[7];
        for (int i = 0; i < 7; i++) checked[i] = (weekdayMask[0] & (1 << i)) != 0;
        new AlertDialog.Builder(this)
                .setTitle("요일 조건")
                .setMultiChoiceItems(labels, checked, (dialog, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("확인", (dialog, which) -> {
                    int mask = 0;
                    for (int i = 0; i < 7; i++) if (checked[i]) mask |= (1 << i);
                    if (mask == 0) {
                        mask = AlarmItem.WEEKDAY_ALL_MASK;
                        Toast.makeText(this, "요일을 선택하지 않아 전체로 설정했습니다.", Toast.LENGTH_SHORT).show();
                    }
                    weekdayMask[0] = mask;
                    button.setText("요일 조건: " + weekdayMaskLabel(mask));
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private View createTimeWheelView(final int[] alarmTime) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setPadding(0, dp(8), 0, dp(8));

        TextView title = new TextView(this);
        title.setText("시간 설정");
        title.setTextSize(15);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.rgb(28, 28, 30));
        wrapper.addView(title, matchWrap());

        final TextView preview = new TextView(this);
        preview.setText("선택 시간: " + AlarmCalculator.formatTime(alarmTime[0], alarmTime[1]));
        preview.setTextSize(14);
        preview.setTextColor(Color.rgb(0, 122, 255));
        preview.setGravity(Gravity.CENTER);
        preview.setPadding(0, dp(4), 0, dp(4));
        wrapper.addView(preview, matchWrap());

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, dp(2), 0, dp(2));

        NumberPicker hourPicker = createNumberWheel(0, 23, alarmTime[0]);
        NumberPicker minutePicker = createNumberWheel(0, 59, alarmTime[1]);

        hourPicker.setOnValueChangedListener((picker, oldVal, newVal) -> {
            alarmTime[0] = newVal;
            preview.setText("선택 시간: " + AlarmCalculator.formatTime(alarmTime[0], alarmTime[1]));
        });
        minutePicker.setOnValueChangedListener((picker, oldVal, newVal) -> {
            alarmTime[1] = newVal;
            preview.setText("선택 시간: " + AlarmCalculator.formatTime(alarmTime[0], alarmTime[1]));
        });

        LinearLayout hourBox = makeWheelBox("시", hourPicker);
        LinearLayout minuteBox = makeWheelBox("분", minutePicker);

        TextView colon = new TextView(this);
        colon.setText(":");
        colon.setTextSize(32);
        colon.setTypeface(Typeface.DEFAULT_BOLD);
        colon.setGravity(Gravity.CENTER);
        colon.setTextColor(Color.rgb(99, 99, 102));

        row.addView(hourBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        row.addView(colon, new LinearLayout.LayoutParams(dp(28), LinearLayout.LayoutParams.MATCH_PARENT));
        row.addView(minuteBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        wrapper.addView(row, matchWrap());

        TextView guide = new TextView(this);
        guide.setText("시/분 숫자를 위아래로 드래그해서 맞추세요.");
        guide.setTextSize(12);
        guide.setGravity(Gravity.CENTER);
        guide.setTextColor(Color.GRAY);
        wrapper.addView(guide, matchWrap());

        return wrapper;
    }

    private NumberPicker createNumberWheel(int min, int max, int value) {
        NumberPicker picker = new NumberPicker(this);
        picker.setMinValue(min);
        picker.setMaxValue(max);
        picker.setValue(value);
        picker.setWrapSelectorWheel(true);
        picker.setFormatter(v -> String.format(Locale.KOREAN, "%02d", v));
        picker.setDescendantFocusability(NumberPicker.FOCUS_BLOCK_DESCENDANTS);
        picker.setOnTouchListener((v, event) -> {
            v.getParent().requestDisallowInterceptTouchEvent(true);
            if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                v.getParent().requestDisallowInterceptTouchEvent(false);
            }
            return false;
        });
        return picker;
    }

    private LinearLayout makeWheelBox(String label, NumberPicker picker) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);

        TextView labelView = new TextView(this);
        labelView.setText(label);
        labelView.setTextSize(13);
        labelView.setGravity(Gravity.CENTER);
        labelView.setTextColor(Color.rgb(99, 99, 102));
        box.addView(labelView, matchWrap());

        LinearLayout.LayoutParams pickerParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(116));
        box.addView(picker, pickerParams);
        return box;
    }

    private void setAlarmTitleText(TextView titleView, AlarmItem alarm) {
        String dot = alarm.enabled ? "●" : "○";
        String text = dot + " " + alarm.title;
        SpannableString span = new SpannableString(text);
        int dotColor = alarm.enabled ? Color.rgb(52, 199, 89) : Color.LTGRAY;
        int titleColor = alarm.enabled ? Color.rgb(28, 28, 30) : Color.GRAY;
        span.setSpan(new ForegroundColorSpan(dotColor), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (text.length() > 2) {
            span.setSpan(new ForegroundColorSpan(titleColor), 2, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        titleView.setText(span);
    }

    private String describeAlarm(AlarmItem alarm) {
        StringBuilder sb = new StringBuilder();
        sb.append(AlarmCalculator.formatTime(alarm.hour, alarm.minute)).append("  ");
        if (AlarmItem.MODE_SHIFT.equals(alarm.alarmMode)) {
            sb.append("3교대 조건");
            List<AlarmCondition> conditions = db.getAlarmConditions(alarm.id);
            if (conditions.isEmpty()) {
                conditions.add(new AlarmCondition(-1L, alarm.id, 1, alarm.shiftTypeId, alarm.holidayFilter, alarm.weekdayMask));
            }
            sb.append(" / OR ").append(conditions.size()).append("개");
            int shown = Math.min(conditions.size(), 2);
            for (int i = 0; i < shown; i++) {
                sb.append("\n").append(i + 1).append(") ").append(describeCondition(conditions.get(i)));
            }
            if (conditions.size() > shown) sb.append("\n...");
        } else {
            sb.append("기본 알람 / ").append(repeatLabel(alarm.repeatType));
            sb.append(" / 시작: ").append(alarm.startDate);
        }
        if (!AlarmSound.isEmpty(alarm.soundUri)) {
            sb.append("\n알람음: ").append(AlarmSound.title(this, alarm.soundUri));
        }
        sb.append("\n다음: ").append(formatTrigger(alarm.nextTriggerMillis));
        return sb.toString();
    }

    private String shiftNameForAlarm(long shiftTypeId) {
        if (shiftTypeId == AlarmItem.SHIFT_ANY) return "전체";
        ShiftType type = db.getShiftTypeById(shiftTypeId);
        return type == null ? "삭제된 근무" : type.name;
    }

    private String repeatLabel(String repeatType) {
        if (AlarmItem.REPEAT_DAILY.equals(repeatType)) return "매일";
        if (AlarmItem.REPEAT_WEEKLY.equals(repeatType)) return "매주";
        if (AlarmItem.REPEAT_MONTHLY.equals(repeatType)) return "매월";
        if (AlarmItem.REPEAT_YEARLY.equals(repeatType)) return "매년";
        return "한번만";
    }

    private String holidayFilterLabel(int filter) {
        if (filter == AlarmItem.HOLIDAY_ONLY) return "공휴일만";
        if (filter == AlarmItem.HOLIDAY_EXCEPT_PUBLIC) return "공휴일 제외";
        if (filter == AlarmItem.HOLIDAY_WEEKDAY_ONLY) return "평일만(이전)";
        return "상관없음";
    }

    private String weekdayMaskLabel(int mask) {
        if (mask == AlarmItem.WEEKDAY_ALL_MASK) return "전체";
        String[] labels = new String[]{"월", "화", "수", "목", "금", "토", "일"};
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            if ((mask & (1 << i)) != 0) {
                if (sb.length() > 0) sb.append(",");
                sb.append(labels[i]);
            }
        }
        return sb.length() == 0 ? "전체" : sb.toString();
    }

    private String formatTrigger(long triggerMillis) {
        if (triggerMillis <= 0) return "예약 없음";
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREAN);
        return sdf.format(new Date(triggerMillis));
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7001);
            }
        }
    }

    private void showExactAlarmPermissionDialog() {
        new AlertDialog.Builder(this)
                .setTitle("정확한 알람 권한 필요")
                .setMessage("삼성폰에서 알람을 안정적으로 울리려면 '알람 및 리마인더' 또는 정확한 알람 권한을 허용하는 것이 좋습니다.")
                .setPositiveButton("설정 열기", (dialog, which) -> {
                    try {
                        startActivity(AlarmScheduler.exactAlarmSettingsIntent());
                    } catch (Exception e) {
                        openAppSettings();
                    }
                })
                .setNegativeButton("나중에", null)
                .show();
    }

    private void showAlarmPermissionGuide() {
        String message = "알람 안정화 설정\n\n" +
                "1. 앱 알림 허용\n" +
                "2. 정확한 알람/알람 및 리마인더 허용\n" +
                "3. 가능하면 전체화면 알림 허용\n" +
                "4. 앱 정보 → 배터리 → 제한 없음\n" +
                "5. 방해금지 모드 확인\n\n" +
                "테스트는 2분 뒤 기본 알람을 만들어서 화면을 끄고 확인하는 것을 추천합니다.";
        new AlertDialog.Builder(this)
                .setTitle("알람/배터리 권한 안내")
                .setMessage(message)
                .setPositiveButton("앱 설정", (dialog, which) -> openAppSettings())
                .setNegativeButton("정확한 알람 설정", (dialog, which) -> {
                    try {
                        startActivity(AlarmScheduler.exactAlarmSettingsIntent());
                    } catch (Exception e) {
                        openAppSettings();
                    }
                })
                .setNeutralButton("닫기", null)
                .show();
    }

    private void openAppSettings() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.parse("package:" + getPackageName()));
        startActivity(intent);
    }

    private void showPeriodEventList() {
        List<PeriodEvent> events = db.getAllPeriodEvents();

        ScrollView scrollView = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(8), dp(14), dp(8));
        scrollView.addView(root);

        final View[] firstFutureRow = new View[]{null};
        LocalDate today = LocalDate.now();
        boolean futureFound = false;

        if (events.isEmpty()) {
            TextView empty = makeMemoText("등록된 기간 일정 없음", 14, Color.GRAY, false);
            empty.setPadding(0, dp(14), 0, dp(14));
            root.addView(empty, matchWrap());
        } else {
            for (PeriodEvent event : events) {
                View row = addPeriodEventListRow(root, event);
                if (!futureFound && !event.endDate.isBefore(today)) {
                    firstFutureRow[0] = row;
                    futureFound = true;
                }
            }
            if (firstFutureRow[0] == null && root.getChildCount() > 1) {
                firstFutureRow[0] = root.getChildAt(root.getChildCount() - 1);
            }
        }

        Button closeButton = new Button(this);
        closeButton.setText("닫기");
        root.addView(closeButton, matchWrap());

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("기간 일정 목록")
                .setView(scrollView)
                .create();
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                d.dismiss();
                showSettingsDialog();
                return true;
            }
            return false;
        });
        closeButton.setOnClickListener(v -> dialog.dismiss());
        dialog.setOnShowListener(d -> {
            if (firstFutureRow[0] != null) {
                scrollView.post(() -> scrollView.scrollTo(0, Math.max(0, firstFutureRow[0].getTop() - dp(8))));
            }
        });
        dialog.show();
    }

    private View addPeriodEventListRow(LinearLayout root, final PeriodEvent event) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(10), dp(8), dp(10), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(242, 242, 247));
        bg.setCornerRadius(dp(12));
        box.setBackground(bg);
        LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        boxParams.setMargins(0, dp(8), 0, dp(4));
        root.addView(box, boxParams);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        box.addView(titleRow, matchWrap());

        View colorView = new View(this);
        colorView.setBackgroundColor(event.color);
        LinearLayout.LayoutParams colorParams = new LinearLayout.LayoutParams(dp(5), dp(30));
        colorParams.setMargins(0, 0, dp(8), 0);
        titleRow.addView(colorView, colorParams);

        TextView titleText = makeMemoText(event.title, 15, Color.rgb(28, 28, 30), true);
        titleText.setSingleLine(true);
        titleRow.addView(titleText, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        TextView dateText = makeMemoText(formatEventListRange(event), 12, Color.rgb(99, 99, 102), false);
        dateText.setGravity(Gravity.RIGHT);
        titleRow.addView(dateText, new LinearLayout.LayoutParams(dp(142), LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView memoText = makeMemoText(event.memo == null ? "" : event.memo.trim(), 12, Color.rgb(72, 72, 74), false);
        memoText.setPadding(dp(13), dp(2), 0, dp(2));
        memoText.setVisibility(memoText.getText().toString().isEmpty() ? View.GONE : View.VISIBLE);
        box.addView(memoText, matchWrap());

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.RIGHT);
        box.addView(buttons, matchWrap());

        Button editButton = new Button(this);
        editButton.setText("수정");
        editButton.setTextSize(12);
        buttons.addView(editButton, new LinearLayout.LayoutParams(dp(72), LinearLayout.LayoutParams.WRAP_CONTENT));

        Button deleteButton = new Button(this);
        deleteButton.setText("삭제");
        deleteButton.setTextSize(12);
        buttons.addView(deleteButton, new LinearLayout.LayoutParams(dp(72), LinearLayout.LayoutParams.WRAP_CONTENT));
        
        editButton.setOnClickListener(v -> showEditEventDialog(event, selectedDate == null ? LocalDate.now() : selectedDate,
                () -> updatePeriodEventListRow(event, titleText, dateText, memoText, colorView)));
        deleteButton.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("기간 일정 삭제")
                .setMessage("'" + event.title + "' 일정을 삭제할까요?")
                .setPositiveButton("삭제", (dialog, which) -> {
                    db.deletePeriodEvent(event.id);
                    root.removeView(box);
                    renderMonth();
                    updateSelectedMemoPanel(selectedDate == null ? LocalDate.now() : selectedDate);
                    Toast.makeText(this, "삭제했습니다.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("취소", null)
                .show());

        return box;
    }

    private void updatePeriodEventListRow(PeriodEvent event, TextView titleText, TextView dateText,
                                          TextView memoText, View colorView) {
        titleText.setText(event.title);
        dateText.setText(formatEventListRange(event));
        memoText.setText(event.memo == null ? "" : event.memo.trim());
        memoText.setVisibility(memoText.getText().toString().isEmpty() ? View.GONE : View.VISIBLE);
        colorView.setBackgroundColor(event.color);
    }

    private String formatEventListRange(PeriodEvent event) {
        if (event.startDate.equals(event.endDate)) {
            return String.format(Locale.KOREAN, "%04d.%02d.%02d",
                    event.startDate.getYear(), event.startDate.getMonthValue(), event.startDate.getDayOfMonth());
        }
        return String.format(Locale.KOREAN, "%04d.%02d.%02d-%04d.%02d.%02d",
                event.startDate.getYear(), event.startDate.getMonthValue(), event.startDate.getDayOfMonth(),
                event.endDate.getYear(), event.endDate.getMonthValue(), event.endDate.getDayOfMonth());
    }

    private void handleTitleSecretTap() {
        long now = System.currentTimeMillis();
        if (now - lastTitleSecretTapTime > 1500) {
            titleSecretTapCount = 0;
        }
        lastTitleSecretTapTime = now;
        titleSecretTapCount++;
        if (titleSecretTapCount >= 5) {
            titleSecretTapCount = 0;
            showBackupRestoreSecretDialog();
        }
    }

    private void showBackupRestoreSecretDialog() {
        String[] items = new String[]{"데이터 백업", "데이터 복원"};
        new AlertDialog.Builder(this)
                .setTitle("데이터 백업/복원")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) startBackupExport();
                    else startBackupImport();
                })
                .setNegativeButton("닫기", null)
                .show();
    }

    private void startBackupExport() {
        try {
            String fileName = "ShiftCalendarBackup_" + new SimpleDateFormat("yyyyMMdd_HHmm", Locale.KOREAN).format(new Date()) + ".json";
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, fileName);
            startActivityForResult(intent, REQUEST_BACKUP_CREATE);
        } catch (Exception e) {
            Toast.makeText(this, "백업 파일 선택 화면을 열지 못했습니다.", Toast.LENGTH_LONG).show();
        }
    }

    private void startBackupImport() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQUEST_BACKUP_OPEN);
        } catch (Exception e) {
            Toast.makeText(this, "복원 파일 선택 화면을 열지 못했습니다.", Toast.LENGTH_LONG).show();
        }
    }

    private void exportBackupToUri(Uri uri) {
        try (OutputStream outputStream = getContentResolver().openOutputStream(uri)) {
            if (outputStream == null) throw new Exception("OutputStream null");
            String json = db.exportBackupJson();
            outputStream.write(json.getBytes(StandardCharsets.UTF_8));
            outputStream.flush();
            Toast.makeText(this, "데이터 백업을 완료했습니다.", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "백업 실패: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void confirmRestoreBackup(final Uri uri) {
        new AlertDialog.Builder(this)
                .setTitle("데이터 복원")
                .setMessage("백업 파일로 복원하면 현재 앱 안의 설정, 근무 변경, 기간 일정, 알람, 수동 휴일 데이터가 백업 내용으로 바뀝니다. 계속할까요?")
                .setPositiveButton("복원", (dialog, which) -> restoreBackupFromUri(uri))
                .setNegativeButton("취소", null)
                .show();
    }

    private void restoreBackupFromUri(Uri uri) {
        try {
            String json = readTextFromUri(uri);
            for (AlarmItem alarm : db.getAllAlarms()) {
                AlarmScheduler.cancelAlarm(this, alarm.id);
            }
            db.restoreBackupJson(json);
            db.close();
            db = new DatabaseHelper(this);
            selectedDate = LocalDate.now();
            currentMonth = selectedDate.withDayOfMonth(1);
            renderMonth();
            updateSelectedMemoPanel(selectedDate);
            AlarmScheduler.scheduleAllEnabledAsync(getApplicationContext());
            Toast.makeText(this, "데이터 복원을 완료했습니다.", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "복원 실패: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private String readTextFromUri(Uri uri) throws Exception {
        try (InputStream inputStream = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            if (inputStream == null) throw new Exception("InputStream null");
            byte[] data = new byte[4096];
            int read;
            while ((read = inputStream.read(data)) != -1) {
                buffer.write(data, 0, read);
            }
            return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private void showSettingsDialog() {
        String[] items = new String[]{
                "주간 시작일(근무 패턴) 설정",
                "근무 종류 관리",
                "기간 일정 목록",
                "휴일 수동 관리",
                "공휴일 보기",
                "기본 알람음 설정",
                "앱 정보"
        };
        new AlertDialog.Builder(this)
                .setTitle("설정")
                .setItems(items, (dialog, which) -> {
                    if (which == 0) showBaseDateDialog(false);
                    else if (which == 1) showShiftTypesManager();
                    else if (which == 2) showPeriodEventList();
                    else if (which == 3) showManualHolidayManager();
                    else if (which == 4) showHolidayInfo();
                    else if (which == 5) showDefaultAlarmSoundDialog();
                    else showAboutDialog();
                })
                .show();
    }

    private void showBaseDateDialog(boolean firstRun) {
        final List<DatabaseHelper.BaseDateChange> changes = firstRun
                ? new ArrayList<DatabaseHelper.BaseDateChange>() : db.getBaseDateChanges();
        final LocalDate wholeBaseDate = db.getBaseDate();
        LocalDate initial = firstRun ? null : db.getBaseDateFor(LocalDate.now());
        if (initial == null) initial = wholeBaseDate;
        if (initial == null) initial = LocalDate.now();
        final LocalDate[] selected = new LocalDate[]{initial};
        final int[] shiftOffset = new int[]{0};

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(10), dp(16), 0);

        TextView guide = new TextView(this);
        guide.setText(firstRun
                ? "주간 근무가 시작되는 날짜를 선택하세요. 이 날짜를 기준으로 주간 → 당직 → 비번이 반복됩니다."
                : "기준 날짜와 그 날의 근무를 선택하세요. 그 날짜부터 주간 → 당직 → 비번 순서로 반복됩니다.");
        guide.setTextSize(15);
        root.addView(guide, matchWrap());

        final TextView selectedText = new TextView(this);
        selectedText.setText("선택: " + selected[0].format(DateUtil.KOREAN_DATE));
        selectedText.setTextSize(16);
        selectedText.setTypeface(Typeface.DEFAULT_BOLD);
        selectedText.setPadding(0, dp(10), 0, dp(8));
        root.addView(selectedText, matchWrap());

        Button pickButton = new Button(this);
        pickButton.setText("날짜 선택");
        pickButton.setOnClickListener(v -> pickDate(selected[0], picked -> {
            selected[0] = picked;
            selectedText.setText("선택: " + selected[0].format(DateUtil.KOREAN_DATE));
        }));
        root.addView(pickButton, matchWrap());

        final RadioButton fromDateOption = new RadioButton(this);
        final RadioButton allOption = new RadioButton(this);
        Button undoButton = null;
        if (!firstRun) {
            final String[] baseShiftNames = baseShiftNames();
            final Button shiftButton = new Button(this);
            shiftButton.setAllCaps(false);
            shiftButton.setText("선택한 날짜의 근무: " + baseShiftNames[0]);
            shiftButton.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("선택한 날짜의 근무")
                    .setItems(baseShiftNames, (d, which) -> {
                        shiftOffset[0] = which;
                        shiftButton.setText("선택한 날짜의 근무: " + baseShiftNames[which]);
                    })
                    .show());
            root.addView(shiftButton, matchWrap());

            TextView scopeTitle = new TextView(this);
            scopeTitle.setText("적용 범위");
            scopeTitle.setTextSize(15);
            scopeTitle.setTypeface(Typeface.DEFAULT_BOLD);
            scopeTitle.setPadding(0, dp(12), 0, dp(2));
            root.addView(scopeTitle, matchWrap());

            RadioGroup scopeGroup = new RadioGroup(this);
            scopeGroup.setOrientation(RadioGroup.VERTICAL);
            fromDateOption.setId(View.generateViewId());
            fromDateOption.setText("선택한 날짜부터 적용 (이전 근무는 그대로 유지)");
            fromDateOption.setTextSize(14);
            scopeGroup.addView(fromDateOption, matchWrap());
            allOption.setId(View.generateViewId());
            allOption.setText("전체 기간에 적용 (과거 근무도 함께 변경)");
            allOption.setTextSize(14);
            scopeGroup.addView(allOption, matchWrap());
            scopeGroup.check(fromDateOption.getId());
            root.addView(scopeGroup, matchWrap());

            StringBuilder history = new StringBuilder();
            history.append("처음 주간 시작일: ").append(wholeBaseDate == null ? "-" : DateUtil.iso(wholeBaseDate));
            if (changes.isEmpty()) {
                history.append("\n패턴 변경 이력: 없음");
            } else {
                history.append("\n패턴 변경 이력:");
                for (DatabaseHelper.BaseDateChange change : changes) {
                    int offset = (int) Math.floorMod(ChronoUnit.DAYS.between(change.baseDate, change.fromDate), 3L);
                    history.append("\n · ").append(DateUtil.iso(change.fromDate))
                            .append("부터 (그날 ").append(baseShiftNames[offset]).append(")");
                }
            }
            TextView historyText = new TextView(this);
            historyText.setText(history.toString());
            historyText.setTextSize(13);
            historyText.setTextColor(Color.rgb(99, 99, 102));
            historyText.setPadding(0, dp(10), 0, dp(4));
            root.addView(historyText, matchWrap());

            if (!changes.isEmpty()) {
                undoButton = new Button(this);
                undoButton.setText("마지막 패턴 변경 취소 (" + DateUtil.iso(changes.get(changes.size() - 1).fromDate) + ")");
                undoButton.setTextSize(13);
                root.addView(undoButton, matchWrap());
            }
        }

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(firstRun ? "첫 설정: 주간 시작일" : "주간 시작일(근무 패턴) 설정")
                .setView(wrapInScrollView(root))
                .setPositiveButton("저장", (d, which) -> {
                    final LocalDate fromDate = selected[0];
                    final LocalDate newBaseDate = fromDate.minusDays(shiftOffset[0]);
                    if (firstRun || allOption.isChecked()) {
                        if (changes.isEmpty()) {
                            applyBaseDateForAll(newBaseDate);
                        } else {
                            new AlertDialog.Builder(this)
                                    .setTitle("전체 기간에 적용")
                                    .setMessage("전체 기간에 적용하면 패턴 변경 이력 " + changes.size()
                                            + "건이 지워지고, 과거 근무 표시도 새 기준으로 바뀝니다. 계속할까요?")
                                    .setPositiveButton("적용", (confirm, w) -> applyBaseDateForAll(newBaseDate))
                                    .setNegativeButton("취소", null)
                                    .show();
                        }
                        return;
                    }
                    boolean hasLaterChange = !changes.isEmpty()
                            && changes.get(changes.size() - 1).fromDate.isAfter(fromDate);
                    LocalDate currentBaseDate = db.getBaseDateFor(fromDate);
                    boolean samePattern = currentBaseDate != null
                            && Math.floorMod(ChronoUnit.DAYS.between(currentBaseDate, newBaseDate), 3L) == 0;
                    if (samePattern && !hasLaterChange) {
                        Toast.makeText(this, "선택한 날짜부터의 근무가 지금과 같아서 변경할 내용이 없습니다.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    db.addBaseDateChange(fromDate, newBaseDate);
                    Toast.makeText(this, DateUtil.iso(fromDate) + "부터 새 근무 패턴을 적용했습니다. 이전 근무는 유지됩니다.",
                            Toast.LENGTH_LONG).show();
                    renderMonth();
                    AlarmScheduler.scheduleAllEnabledAsync(getApplicationContext());
                })
                .create();
        if (!firstRun) dialog.setButton(AlertDialog.BUTTON_NEGATIVE, "취소", (d, which) -> d.dismiss());
        if (undoButton != null) {
            undoButton.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("패턴 변경 취소")
                    .setMessage(DateUtil.iso(changes.get(changes.size() - 1).fromDate)
                            + "부터 적용한 패턴 변경을 취소할까요? 그 날짜 이후는 바로 이전 패턴으로 돌아갑니다.")
                    .setPositiveButton("변경 취소", (confirm, w) -> {
                        db.removeLastBaseDateChange();
                        Toast.makeText(this, "패턴 변경을 취소했습니다.", Toast.LENGTH_SHORT).show();
                        renderMonth();
                        dialog.dismiss();
                        showBaseDateDialog(false);
                        AlarmScheduler.scheduleAllEnabledAsync(getApplicationContext());
                    })
                    .setNegativeButton("닫기", null)
                    .show());
        }
        dialog.setCancelable(!firstRun);
        dialog.show();
    }

    private String[] baseShiftNames() {
        String[] codes = new String[]{DatabaseHelper.CODE_DAY, DatabaseHelper.CODE_DUTY, DatabaseHelper.CODE_OFF};
        String[] fallbackNames = new String[]{"주간", "당직", "비번"};
        String[] names = new String[codes.length];
        for (int i = 0; i < codes.length; i++) {
            ShiftType type = db.getShiftTypeByCode(codes[i]);
            names[i] = type == null || type.name == null || type.name.trim().isEmpty() ? fallbackNames[i] : type.name;
        }
        return names;
    }

    private void applyBaseDateForAll(LocalDate date) {
        db.setBaseDateForAll(date);
        Toast.makeText(this, "주간 시작일을 저장했습니다.", Toast.LENGTH_SHORT).show();
        renderMonth();
        AlarmScheduler.scheduleAllEnabledAsync(getApplicationContext());
    }

    private void showShiftTypesManager() {
        ScrollView scrollView = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(8), dp(14), dp(8));
        scrollView.addView(root);

        TextView guide = new TextView(this);
        guide.setText("기본 3교대 순번은 주간/당직/비번만 사용합니다. 여기서 추가한 근무 종류는 날짜별 수동 변경에서 선택할 수 있습니다.");
        guide.setTextSize(14);
        guide.setTextColor(Color.DKGRAY);
        root.addView(guide, matchWrap());

        List<ShiftType> types = db.getAllShiftTypes();
        for (ShiftType type : types) {
            addShiftTypeRow(root, type);
        }

        Button addButton = new Button(this);
        addButton.setText("근무 종류 추가");
        root.addView(addButton, matchWrap());

        Button closeButton = new Button(this);
        closeButton.setText("닫기");
        root.addView(closeButton, matchWrap());

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("근무 종류 관리")
                .setView(scrollView)
                .create();
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                d.dismiss();
                showSettingsDialog();
                return true;
            }
            return false;
        });
        addButton.setOnClickListener(v -> {
            dialog.dismiss();
            showAddShiftTypeDialog();
        });
        closeButton.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private void addShiftTypeRow(LinearLayout root, final ShiftType type) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(5), 0, dp(5));

        TextView badge = new TextView(this);
        badge.setGravity(Gravity.CENTER);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        applyShiftBadgeStyle(badge, type);
        row.addView(badge, new LinearLayout.LayoutParams(dp(44), dp(34)));

        TextView info = new TextView(this);
        updateShiftTypeInfoText(info, type);
        info.setTextSize(14);
        info.setPadding(dp(8), 0, dp(8), 0);
        row.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        Button editButton = new Button(this);
        editButton.setText("수정");
        editButton.setTextSize(12);
        editButton.setOnClickListener(v -> showEditShiftTypeDialog(type, badge, info));
        row.addView(editButton, new LinearLayout.LayoutParams(dp(62), LinearLayout.LayoutParams.WRAP_CONTENT));

        if (!type.isDefault) {
            Button conditionButton = new Button(this);
            conditionButton.setText("조건");
            conditionButton.setTextSize(12);
            conditionButton.setOnClickListener(v -> showShiftTypeConditionDialog(type));
            row.addView(conditionButton, new LinearLayout.LayoutParams(dp(62), LinearLayout.LayoutParams.WRAP_CONTENT));

            Button deleteButton = new Button(this);
            deleteButton.setText("삭제");
            deleteButton.setTextSize(12);
            deleteButton.setOnClickListener(v -> confirmDeleteShiftType(type, root, row));
            row.addView(deleteButton, new LinearLayout.LayoutParams(dp(62), LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        root.addView(row, matchWrap());
    }

    private void applyShiftBadgeStyle(TextView badge, ShiftType type) {
        badge.setText(type.displayShortName());
        badge.setTextColor(contrastTextColor(type.color));
        badge.setBackground(makeRoundBackground(type.color, dp(6)));
    }

    private void updateShiftTypeInfoText(TextView info, ShiftType type) {
        String fixed = type.isDefault ? "기본" : "사용자";
        info.setText(type.name + "  /  " + type.category + "  /  " + fixed + describeShiftConditionShort(type));
    }

    private String describeShiftConditionShort(ShiftType type) {
        if (!type.autoConditionEnabled) return "";
        return "  /  자동조건: " + shiftNameForAlarm(type.conditionBaseShiftTypeId)
                + "+" + holidayFilterLabel(type.conditionHolidayFilter)
                + "+" + weekdayMaskLabel(type.conditionWeekdayMask);
    }

    private void showShiftTypeConditionDialog(final ShiftType type) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(10), dp(18), 0);

        TextView guide = new TextView(this);
        guide.setText("조건을 켜면 달력에서 해당 조건에 맞는 날이 이 근무 종류로 자동 표시됩니다. 수동 근무 변경이 있는 날짜는 수동 변경이 우선합니다.\n\n" +
                "예: '휴일당직' 근무를 만들고 근무 조건=당직, 휴일 조건=공휴일만으로 설정하면 당직+휴일인 날이 자동으로 휴일당직으로 표시됩니다.");
        guide.setTextSize(13);
        guide.setTextColor(Color.DKGRAY);
        root.addView(guide, matchWrap());

        final boolean[] enabled = new boolean[]{type.autoConditionEnabled};
        Button enabledButton = new Button(this);
        enabledButton.setText(enabled[0] ? "자동 조건: 켜짐" : "자동 조건: 꺼짐");
        enabledButton.setOnClickListener(v -> {
            enabled[0] = !enabled[0];
            enabledButton.setText(enabled[0] ? "자동 조건: 켜짐" : "자동 조건: 꺼짐");
        });
        root.addView(enabledButton, matchWrap());

        final long[] baseShiftId = new long[]{type.conditionBaseShiftTypeId};
        Button baseButton = new Button(this);
        baseButton.setText("근무 조건: " + shiftNameForAlarm(baseShiftId[0]));
        baseButton.setOnClickListener(v -> showShiftConditionPicker(baseShiftId, baseButton));
        root.addView(baseButton, matchWrap());

        final int[] holidayFilter = new int[]{type.conditionHolidayFilter};
        Button holidayButton = new Button(this);
        holidayButton.setText("휴일 조건: " + holidayFilterLabel(holidayFilter[0]));
        holidayButton.setOnClickListener(v -> showHolidayFilterPicker(holidayFilter, holidayButton));
        root.addView(holidayButton, matchWrap());

        final int[] weekdayMask = new int[]{type.conditionWeekdayMask};
        Button weekdayButton = new Button(this);
        weekdayButton.setText("요일 조건: " + weekdayMaskLabel(weekdayMask[0]));
        weekdayButton.setOnClickListener(v -> showWeekdayPicker(weekdayMask, weekdayButton));
        root.addView(weekdayButton, matchWrap());

        new AlertDialog.Builder(this)
                .setTitle(type.name + " 자동 조건")
                .setView(wrapInScrollView(root))
                .setPositiveButton("저장", (dialog, which) -> {
                    db.updateShiftTypeCondition(type.id, enabled[0], baseShiftId[0], holidayFilter[0], weekdayMask[0]);
                    Toast.makeText(this, "근무 자동 조건을 저장했습니다.", Toast.LENGTH_SHORT).show();
                    renderMonth();
                    AlarmScheduler.scheduleAllEnabledAsync(getApplicationContext());
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void showEditShiftTypeDialog(final ShiftType type, final TextView badge, final TextView info) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(10), dp(18), 0);

        final EditText nameInput = new EditText(this);
        nameInput.setHint("근무 이름");
        nameInput.setSingleLine(true);
        nameInput.setText(type.name);
        root.addView(nameInput, matchWrap());

        final EditText shortInput = new EditText(this);
        shortInput.setHint("짧은 표시 예: 주간, 당직, 휴일당직");
        shortInput.setSingleLine(true);
        shortInput.setText(type.shortName);
        root.addView(shortInput, matchWrap());

        final EditText categoryInput = new EditText(this);
        categoryInput.setHint("분류 예: 근무, 휴무, 기타");
        categoryInput.setSingleLine(true);
        categoryInput.setText(type.category);
        root.addView(categoryInput, matchWrap());

        final int[] selectedColor = new int[]{type.color};
        final int[] selectedBaseColor = new int[]{type.baseColor};
        final int[] selectedTone = new int[]{type.colorTone};
        final TextView colorPreview = new TextView(this);
        colorPreview.setGravity(Gravity.CENTER);
        colorPreview.setPadding(0, dp(8), 0, dp(8));
        updateColorPreview(colorPreview, selectedColor[0]);
        root.addView(colorPreview, matchWrap());

        addColorPickerViews(root, selectedColor, selectedBaseColor, selectedTone, colorPreview);

        new AlertDialog.Builder(this)
                .setTitle(type.name + " 수정")
                .setView(wrapInScrollView(root))
                .setPositiveButton("저장", (dialog, which) -> {
                    String name = nameInput.getText().toString().trim();
                    String shortName = shortInput.getText().toString().trim();
                    String category = categoryInput.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, "근무 이름을 입력하세요.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (shortName.isEmpty()) shortName = name.substring(0, Math.min(2, name.length()));
                    if (category.isEmpty()) category = "기타";
                    db.updateShiftTypeDetails(type.id, name, shortName, category, selectedColor[0], selectedBaseColor[0], selectedTone[0]);
                    type.name = name;
                    type.shortName = shortName;
                    type.category = category;
                    type.color = selectedColor[0];
                    type.baseColor = selectedBaseColor[0];
                    type.colorTone = selectedTone[0];
                    applyShiftBadgeStyle(badge, type);
                    updateShiftTypeInfoText(info, type);
                    renderMonth();
                    AlarmScheduler.scheduleAllEnabledAsync(getApplicationContext());
                    Toast.makeText(this, "근무 종류를 수정했습니다.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void addColorPickerViews(LinearLayout root, final int[] selectedColor,
                                     final int[] selectedBaseColor, final int[] selectedTone,
                                     final TextView colorPreview) {
        final TextView toneLabel = new TextView(this);
        toneLabel.setTextSize(13);
        toneLabel.setTextColor(Color.DKGRAY);
        toneLabel.setGravity(Gravity.CENTER);

        final SeekBar toneSeek = new SeekBar(this);
        toneSeek.setMax(200);
        toneSeek.setProgress(Math.max(0, Math.min(200, selectedTone[0])));

        final Runnable[] updateTone = new Runnable[1];
        updateTone[0] = () -> {
            selectedTone[0] = toneSeek.getProgress();
            selectedColor[0] = adjustColorTone(selectedBaseColor[0], selectedTone[0]);
            updateColorPreview(colorPreview, selectedColor[0]);
            toneLabel.setText(toneLabelText(selectedTone[0]));
        };

        Button noColorButton = new Button(this);
        noColorButton.setText("색상 없음");
        noColorButton.setOnClickListener(v -> {
            selectedBaseColor[0] = Color.TRANSPARENT;
            toneSeek.setProgress(100);
            updateTone[0].run();
        });
        root.addView(noColorButton, matchWrap());

        root.addView(toneLabel, matchWrap());
        root.addView(toneSeek, matchWrap());
        toneSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                updateTone[0].run();
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });

        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int color : eventPalette) {
            Button colorButton = new Button(this);
            colorButton.setText(" ");
            colorButton.setBackground(makeRoundBackground(color, dp(8)));
            colorButton.setOnClickListener(v -> {
                selectedBaseColor[0] = color;
                toneSeek.setProgress(100);
                updateTone[0].run();
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, dp(46), 1);
            cp.setMargins(dp(2), dp(6), dp(2), dp(2));
            colorRow.addView(colorButton, cp);
        }
        root.addView(colorRow, matchWrap());
        updateTone[0].run();
    }

    private int adjustColorTone(int baseColor, int level) {
        if (isNoColor(baseColor)) return Color.TRANSPARENT;
        level = Math.max(0, Math.min(200, level));
        if (level == 100) return baseColor;
        if (level < 100) {
            float factor = level / 100f;
            return Color.rgb(
                    Math.round(Color.red(baseColor) * factor),
                    Math.round(Color.green(baseColor) * factor),
                    Math.round(Color.blue(baseColor) * factor));
        }
        float factor = (level - 100) / 100f;
        return Color.rgb(
                Math.round(Color.red(baseColor) + (255 - Color.red(baseColor)) * factor),
                Math.round(Color.green(baseColor) + (255 - Color.green(baseColor)) * factor),
                Math.round(Color.blue(baseColor) + (255 - Color.blue(baseColor)) * factor));
    }

    private String toneLabelText(int level) {
        int value = level - 100;
        if (value == 0) return "색상 농도: 기본";
        if (value < 0) return "색상 농도: " + (-value) + "% 진하게";
        return "색상 농도: " + value + "% 옅게";
    }

    private void updateColorPreview(TextView preview, int color) {
        if (isNoColor(color)) {
            preview.setText("선택된 색상: 없음");
            preview.setTextColor(Color.rgb(72, 72, 74));
        } else {
            preview.setText("선택된 색상");
            preview.setTextColor(contrastTextColor(color));
        }
        preview.setBackground(makeRoundBackground(color, dp(6)));
    }

    private void showAddShiftTypeDialog() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(10), dp(18), 0);

        final EditText nameInput = new EditText(this);
        nameInput.setHint("근무 이름 예: 연차, 교육, 출장");
        nameInput.setSingleLine(true);
        root.addView(nameInput, matchWrap());

        final EditText shortInput = new EditText(this);
        shortInput.setHint("짧은 표시 예: 연, 교, 출");
        shortInput.setSingleLine(true);
        root.addView(shortInput, matchWrap());

        final EditText categoryInput = new EditText(this);
        categoryInput.setHint("분류 예: 근무, 휴무, 기타");
        categoryInput.setSingleLine(true);
        categoryInput.setText("기타");
        root.addView(categoryInput, matchWrap());

        final int[] selectedColor = new int[]{eventPalette[1]};
        final int[] selectedBaseColor = new int[]{eventPalette[1]};
        final int[] selectedTone = new int[]{100};
        final TextView colorPreview = new TextView(this);
        colorPreview.setGravity(Gravity.CENTER);
        colorPreview.setPadding(0, dp(8), 0, dp(8));
        updateColorPreview(colorPreview, selectedColor[0]);
        root.addView(colorPreview, matchWrap());
        addColorPickerViews(root, selectedColor, selectedBaseColor, selectedTone, colorPreview);

        new AlertDialog.Builder(this)
                .setTitle("근무 종류 추가")
                .setView(wrapInScrollView(root))
                .setPositiveButton("저장", (dialog, which) -> {
                    String name = nameInput.getText().toString().trim();
                    String shortName = shortInput.getText().toString().trim();
                    String category = categoryInput.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, "근무 이름을 입력하세요.", Toast.LENGTH_SHORT).show();
                        showShiftTypesManager();
                        return;
                    }
                    if (shortName.isEmpty()) shortName = name.substring(0, Math.min(2, name.length()));
                    if (category.isEmpty()) category = "기타";
                    db.addShiftType(name, shortName, selectedColor[0], selectedBaseColor[0], selectedTone[0], category);
                    Toast.makeText(this, "근무 종류를 추가했습니다.", Toast.LENGTH_SHORT).show();
                    renderMonth();
                    showShiftTypesManager();
                })
                .setNegativeButton("취소", (dialog, which) -> showShiftTypesManager())
                .show();
    }

    private void confirmDeleteShiftType(final ShiftType type, final LinearLayout listRoot, final View rowView) {
        if (db.isShiftTypeUsed(type.id)) {
            new AlertDialog.Builder(this)
                    .setTitle("삭제 불가")
                    .setMessage("'" + type.name + "'은 이미 수동 변경 날짜에서 사용 중이라 삭제할 수 없습니다. 해당 날짜를 자동 계산으로 되돌린 뒤 삭제하세요.")
                    .setPositiveButton("확인", null)
                    .show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("근무 종류 삭제")
                .setMessage("'" + type.name + "' 근무 종류를 삭제할까요?")
                .setPositiveButton("삭제", (dialog, which) -> {
                    boolean deleted = db.deleteCustomShiftType(type.id);
                    if (deleted) {
                        listRoot.removeView(rowView);
                        renderMonth();
                        AlarmScheduler.scheduleAllEnabledAsync(getApplicationContext());
                    }
                    Toast.makeText(this, deleted ? "삭제했습니다." : "삭제하지 못했습니다.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void showManualHolidayManager() {
        ScrollView scrollView = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(8), dp(14), dp(8));
        scrollView.addView(root);

        int year = currentMonth.getYear();
        List<String> lines = db.getCustomHolidayLinesForYear(year);
        TextView yearTitle = new TextView(this);
        yearTitle.setText(year + "년 수동 휴일");
        yearTitle.setTextSize(16);
        yearTitle.setTypeface(Typeface.DEFAULT_BOLD);
        yearTitle.setPadding(0, dp(10), 0, dp(4));
        root.addView(yearTitle, matchWrap());

        if (lines.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("등록된 수동 휴일 없음");
            empty.setTextColor(Color.GRAY);
            root.addView(empty, matchWrap());
        } else {
            for (String line : lines) addManualHolidayRow(root, line);
        }

        Button addButton = new Button(this);
        addButton.setText("수동 휴일 추가");
        root.addView(addButton, matchWrap());

        Button closeButton = new Button(this);
        closeButton.setText("닫기");
        root.addView(closeButton, matchWrap());

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("휴일 수동 관리")
                .setView(scrollView)
                .create();
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                d.dismiss();
                showSettingsDialog();
                return true;
            }
            return false;
        });
        addButton.setOnClickListener(v -> {
            dialog.dismiss();
            showAddManualHolidayDialog();
        });
        closeButton.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private void addManualHolidayRow(LinearLayout root, String line) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));

        TextView text = new TextView(this);
        text.setText(line);
        text.setTextSize(14);
        row.addView(text, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        Button delete = new Button(this);
        delete.setText("삭제");
        row.addView(delete, new LinearLayout.LayoutParams(dp(72), LinearLayout.LayoutParams.WRAP_CONTENT));

        String dateText = line.length() >= 10 ? line.substring(0, 10) : "";
        delete.setOnClickListener(v -> {
            try {
                LocalDate date = DateUtil.parse(dateText);
                db.deleteCustomHoliday(date);
                root.removeView(row);
                renderMonth();
                AlarmScheduler.scheduleAllEnabledAsync(getApplicationContext());
                Toast.makeText(this, "수동 휴일을 삭제했습니다.", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "삭제하지 못했습니다.", Toast.LENGTH_SHORT).show();
            }
        });
        root.addView(row, matchWrap());
    }

    private void showAddManualHolidayDialog() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(10), dp(18), 0);

        final LocalDate[] selected = new LocalDate[]{selectedDate == null ? LocalDate.now() : selectedDate};
        final TextView dateText = new TextView(this);
        dateText.setText("날짜: " + DateUtil.iso(selected[0]));
        dateText.setTextSize(15);
        root.addView(dateText, matchWrap());

        Button dateButton = new Button(this);
        dateButton.setText("날짜 선택");
        dateButton.setOnClickListener(v -> pickDate(selected[0], picked -> {
            selected[0] = picked;
            dateText.setText("날짜: " + DateUtil.iso(selected[0]));
        }));
        root.addView(dateButton, matchWrap());

        final EditText nameInput = new EditText(this);
        nameInput.setHint("휴일 이름 예: 회사 휴무, 임시 휴일");
        nameInput.setSingleLine(true);
        nameInput.setText("수동 휴일");
        root.addView(nameInput, matchWrap());

        new AlertDialog.Builder(this)
                .setTitle("수동 휴일 추가")
                .setView(wrapInScrollView(root))
                .setPositiveButton("저장", (dialog, which) -> {
                    db.addCustomHoliday(selected[0], nameInput.getText().toString().trim());
                    renderMonth();
                    AlarmScheduler.scheduleAllEnabledAsync(getApplicationContext());
                    Toast.makeText(this, "수동 휴일을 추가했습니다.", Toast.LENGTH_SHORT).show();
                    showManualHolidayManager();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private void showHolidayInfo() {
        int year = currentMonth.getYear();
        List<String> lines = HolidayProvider.getPublicHolidayLinesForYear(year);
        StringBuilder sb = new StringBuilder();
        sb.append(HolidayProvider.getDataRangeText()).append("\n");
        sb.append("토요일/일요일은 자동으로 휴일 처리됩니다.\n\n");
        List<String> customLines = db.getCustomHolidayLinesForYear(year);
        if (!customLines.isEmpty()) {
            sb.append(year).append("년 수동 추가 휴일\n");
            for (String line : customLines) sb.append(line).append("\n");
            sb.append("\n");
        }
        sb.append(year).append("년 내장 공휴일\n");
        if (lines.isEmpty()) {
            sb.append("내장 공휴일 데이터가 없습니다.\n");
        } else {
            for (String line : lines) sb.append(line).append("\n");
        }
        sb.append("\n주의: 임시공휴일과 법 변경은 앱 업데이트가 필요할 수 있습니다.");
        new AlertDialog.Builder(this)
                .setTitle("공휴일 보기")
                .setMessage(sb.toString())
                .setPositiveButton("확인", null)
                .show();
    }

    private void showAboutDialog() {
        String message = "3교대 달력알람 v0.32-sound-month-pattern-fix\n\n" +
                "현재 버전 기능:\n" +
                "- 주간 → 당직 → 비번 반복 달력\n" +
                "- 주간 시작일 설정 (전체 적용 / 선택한 날짜부터 적용)\n" +
                "- 토/일/공휴일 + 주간이면 주휴 표시\n" +
                "- 날짜별 수동 근무 변경\n" +
                "- 근무 종류 추가/자동 조건\n" +
                "- 수동 휴일 추가\n" +
                "- 기간 일정 색 라인 표시\n" +
                "- 기본 날짜/반복 알람\n" +
                "- 3교대 조건 알람\n" +
                "- 알람음 선택 (기본 알람음 / 알람별 알람음)\n" +
                "- 지난 달/다음 달 배경색 구분, 오늘 날짜 강조\n" +
                "- 패턴 변경 즉시 달력 반영 (앱 재실행 불필요)\n\n" +
                "알람 볼륨 조절은 다음 단계에서 추가 예정입니다.";
        new AlertDialog.Builder(this)
                .setTitle("앱 정보")
                .setMessage(message)
                .setPositiveButton("확인", null)
                .show();
    }

    private GradientDrawable makeCellBackground(int backgroundColor, int monthTone, boolean todayHighlight, boolean isSelected) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(backgroundColor);
        if (isSelected) {
            drawable.setStroke(dp(1), toneColor(Color.rgb(90, 200, 250), monthTone));
        } else if (todayHighlight) {
            drawable.setStroke(1, Color.rgb(255, 200, 214));
        } else if (monthTone == MONTH_TONE_PAST) {
            drawable.setStroke(1, Color.rgb(226, 226, 230));
        } else if (monthTone == MONTH_TONE_FUTURE) {
            drawable.setStroke(1, Color.rgb(251, 248, 238));
        } else {
            drawable.setStroke(1, Color.rgb(248, 248, 250));
        }
        return drawable;
    }

    private Button makeCompactButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(12);
        button.setTextColor(Color.rgb(0, 122, 255));
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setPadding(dp(1), 0, dp(1), 0);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(242, 242, 247));
        bg.setCornerRadius(dp(14));
        button.setBackground(bg);
        return button;
    }

    private boolean isNoColor(int color) {
        return Color.alpha(color) == 0;
    }

    private int fadeColor(int color, int monthTone) {
        if (isNoColor(color)) return Color.TRANSPARENT;
        int target = monthTone == MONTH_TONE_CURRENT ? Color.WHITE : monthBackgroundColor(monthTone, false);
        return blendColor(color, target, 0.75f);
    }

    private GradientDrawable makeCircleBackground(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        if (isNoColor(color)) {
            drawable.setColor(Color.TRANSPARENT);
            drawable.setStroke(1, Color.rgb(229, 229, 234));
        } else {
            drawable.setColor(color);
        }
        return drawable;
    }

    private GradientDrawable makeRoundBackground(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setCornerRadius(radius);
        if (isNoColor(color)) {
            drawable.setColor(Color.TRANSPARENT);
            drawable.setStroke(1, Color.rgb(210, 210, 215));
        } else {
            drawable.setColor(color);
        }
        return drawable;
    }

    private int contrastTextColor(int backgroundColor) {
        if (isNoColor(backgroundColor)) return Color.rgb(45, 45, 48);
        int r = Color.red(backgroundColor);
        int g = Color.green(backgroundColor);
        int b = Color.blue(backgroundColor);
        double luminance = (0.299 * r + 0.587 * g + 0.114 * b);
        return luminance > 150 ? Color.BLACK : Color.WHITE;
    }

    private int getNavigationBarHeight() {
        int result = 0;
        int resourceId = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        if (resourceId > 0) {
            result = getResources().getDimensionPixelSize(resourceId);
        }
        return result;
    }

    private int getStatusBarHeight() {
        int result = 0;
        int resourceId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resourceId > 0) {
            result = getResources().getDimensionPixelSize(resourceId);
        }
        return result;
    }

    private boolean isTouchInsideView(View view, MotionEvent event) {
        if (view == null) return false;
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        float rawX = event.getRawX();
        float rawY = event.getRawY();
        return rawX >= location[0] && rawX <= location[0] + view.getWidth()
                && rawY >= location[1] && rawY <= location[1] + view.getHeight();
    }

    private static class LimitedHeightScrollView extends ScrollView {
        private int maxHeight;

        public LimitedHeightScrollView(Context context, int maxHeight) {
            super(context);
            this.maxHeight = maxHeight;
        }

        public void setMaxHeight(int maxHeight) {
            this.maxHeight = Math.max(1, maxHeight);
            requestLayout();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int limitedHeightSpec = MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST);
            super.onMeasure(widthMeasureSpec, limitedHeightSpec);
        }
    }

    private ScrollView wrapInScrollView(View child) {
        ScrollView scrollView = new ScrollView(this);
        scrollView.addView(child);
        return scrollView;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}

