package local.glint;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

public final class SettingsActivity extends Activity {
    private static final String VERSION = "1.6.6";
    private static final String DISCONNECTED = "等待 Xposed 框架连接。请在管理器中启用模块并勾选系统界面、息屏与锁屏编辑。";
    private static final String SAVED_LIVE = "已保存 · 息屏光效与图标样式即时生效";
    private static final String SAVED_REBOOT = "改动已保存 · 桌面与锁屏开关需重启生效";

    private static volatile XposedService service;
    private static volatile WeakReference<SettingsActivity> visible = new WeakReference<>(null);
    private static boolean listening;

    private final Map<String, CheckBox> switches = new LinkedHashMap<>();
    private final Map<String, List<ChoiceChip>> chipGroups = new LinkedHashMap<>();
    private final Map<String, String> stringValues = new LinkedHashMap<>();
    private final Map<String, Boolean> boolValues = new LinkedHashMap<>();

    private TextView status;
    private PreviewView previewView;
    private SharedPreferences preferences;
    private boolean updating;
    private boolean dark;
    private int ink, muted, accent, cardBg, chipBg, chipBorder, chipSelectedBg, chipSelectedInk;

    private int activeCategory = 0;
    private final List<TextView> categoryTabs = new ArrayList<>();
    private final List<LinearLayout> categoryGrids = new ArrayList<>();
    private LinearLayout cutoutCalibBox;
    private TextView camYReadout, camRReadout;
    private int camYOffset = 0, camROffset = 0;

    private int previewAppIndex = 0;
    private int previewCount = 3;
    private final List<ChoiceChip> previewAppChips = new ArrayList<>();
    private final List<ChoiceChip> previewCountChips = new ArrayList<>();

    private static final class ChoiceChip {
        final String value;
        final TextView view;
        ChoiceChip(String value, TextView view) {
            this.value = value;
            this.view = view;
        }
    }

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        dark = (getResources().getConfiguration().uiMode & 48) == 32;
        ink = dark ? 0xffeff4ff : 0xff16283b;
        muted = dark ? 0xff9fb0c6 : 0xff5c6e82;
        accent = dark ? 0xff8ad8ec : 0xff00687a;
        cardBg = dark ? 0xff192230 : 0xffffffff;
        chipBg = dark ? 0xff222e40 : 0xfff1f5f9;
        chipBorder = dark ? 0xff314056 : 0xffd8e2ec;
        chipSelectedBg = dark ? 0xff176f84 : 0xff0c6b7e;
        chipSelectedInk = 0xffffffff;

        getWindow().getDecorView().setSystemUiVisibility(dark ? 0 :
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        // Initialize local defaults so live preview works even before XposedService binds
        stringValues.put(Settings.LIGHT_STYLE, Settings.LIGHT_POND);
        stringValues.put(Settings.COLOR_MODE, Settings.COLOR_TINTED);
        stringValues.put(Settings.ICON_STYLE, Settings.ICON_CRYSTAL);
        stringValues.put(Settings.ICON_POS, Settings.POS_GOLDEN);
        boolValues.put(Settings.PULSE, true);
        boolValues.put(Settings.ICON, true);
        boolValues.put(Settings.MULTI_ICON, true);
        boolValues.put(Settings.AOD_BOOST, true);

        var scroll = new ScrollView(this);
        scroll.setBackgroundColor(dark ? 0xff0f141d : 0xfff1f5f9);
        scroll.setDescendantFocusability(android.view.ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        scroll.setFocusableInTouchMode(true);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            var bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        var content = column();
        content.setPadding(dp(16), dp(18), dp(16), dp(28));
        scroll.addView(content);

        // Header
        var header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        var logo = new ImageView(this);
        logo.setImageResource(R.drawable.icon);
        logo.setBackground(round(0xff14243d, 14));
        logo.setClipToOutline(true);
        header.addView(logo, dp(46), dp(46));
        var title = text("微光", 28, ink);
        title.setPadding(dp(12), 0, 0, 0);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(text(VERSION, 13, muted));
        content.addView(header);

        status = text(DISCONNECTED, 13, accent);
        status.setPadding(dp(4), dp(12), 0, 0);
        content.addView(status);

        // === Section 1: AOD Notification Pulse & Live Preview ===
        var pulseCard = group(content, "息屏通知与微光动效");
        addLivePreviewStage(pulseCard);
        addDivider(pulseCard);

        addCategorizedLightSection(pulseCard);
        addCutoutCalibrationBox(pulseCard);
        addChipSection(pulseCard, "光效色彩模式", Settings.COLOR_MODE,
                Settings.COLOR_IDS, Settings.COLOR_NAMES, 3);
        addChipSection(pulseCard, "App 图标风格", Settings.ICON_STYLE,
                Settings.ICON_IDS, Settings.ICON_NAMES, 2);
        addChipSection(pulseCard, "图标落位", Settings.ICON_POS,
                Settings.POS_IDS, Settings.POS_NAMES, 3);

        addDivider(pulseCard);
        row(pulseCard, "息屏微光动画", "启用定制光效（选定样式即时生效）", Settings.PULSE, true);
        row(pulseCard, "通知应用图标", "动画期间同步淡入淡出显示来源图标", Settings.ICON, true);
        row(pulseCard, "多通知自适应聚合", "1 条单显，2–5 条微弧托盘，6+ 条收敛 +N", Settings.MULTI_ICON, true);
        row(pulseCard, "息屏动画提亮", "播放通知动画时临时切到高档息屏亮度", Settings.AOD_BOOST, true);

        var sysPreview = text("打开系统息屏光效选择页  ›", 14, accent);
        sysPreview.setPadding(dp(16), dp(8), dp(16), dp(16));
        sysPreview.setOnClickListener(v -> {
            try {
                startActivity(new android.content.Intent("com.miui.aod.notification_animation")
                        .setPackage("com.miui.aod"));
            } catch (RuntimeException e) {
                status.setText("请在系统个性化中打开息屏通知");
            }
        });
        pulseCard.addView(sysPreview);

        var relay=group(content,"通知接力与未读角标");
        control(relay,"主动画","period",30,90,80);
        control(relay,"同应用额外等待","extra",0,60,4);
        intervalLabel=text("",13,muted);
        intervalLabel.setPadding(dp(16),0,dp(16),dp(8));
        relay.addView(intervalLabel);updateInterval();
        choice(relay,"息屏角标 · 无消息数时显示有效通知条数","badges","number main dot off","全部数字 仅主图标 红点 关闭",2);
        choice(relay,"副图标排布","layout","sat arc flat","卫星弧 浅弧 水平",3);
        var ringCard=group(content,"前摄呼吸灯 · 实验功能");
        choice(ringCard,"保留通知显示，长时间使用会增加耗电","ring","white follow off","柔白 跟随应用 关闭",3);
        ringCard.addView(new View(this){
            final Halo sample=new Halo();
            int lastColor;
            { setBackgroundColor(Color.BLACK); }
            @Override protected void onDraw(Canvas c){
                String type=stringValues.getOrDefault("ring","white");
                if(!"off".equals(type)){
                    int color="follow".equals(type)?previewView.samplePool[previewAppIndex].accentColor:0xffe4eeff;
                    int x=getWidth()/2,y=getHeight()/2;
                    if(x!=sample.getBounds().centerX()||lastColor!=color){
                        lastColor=color;
                        sample.setBounds(0,0,x*2,y*2);
                        sample.configure(dp(25),color);
                    }
                    long length=bars.get("breath").getProgress()*100L;
                    long period=length+bars.get("gap").getProgress()*500L;
                    double f=(SystemClock.elapsedRealtime()%period)/(double)length;
                    sample.setAlpha(Halo.brightness(f,false));sample.draw(c);
                }
                postInvalidateDelayed(50);
            }
        },new LinearLayout.LayoutParams(-1,dp(132)));
        control(ringCard,"呼吸时长","breath",10,80,40);
        control(ringCard,"两次呼吸间隔","gap",0,120,0);
        control(ringCard,"提醒上限","limit",0,1800,0);

        var nightCard=group(content,"夜间策略");
        choice(nightCard,"起止相同则不启用","night","normal dim ring off","正常 减亮 仅呼吸灯 完全关闭",2);
        control(nightCard,"从","from",0,1439,1380);
        control(nightCard,"到","to",0,1439,420);
        // === Section 2: Desktop & Lockscreen ===
        var colors = group(content, "桌面与锁屏");
        row(colors, "固定白色状态栏", "桌面和锁屏使用白色图标与文字", Settings.STATUS, false);
        row(colors, "白玻璃防反色", "保持锁屏时钟与快捷图标的浅色效果", Settings.GLASS, false);
        row(colors, "保留壁纸组", "超过 20 组后也保留旧壁纸，占用更多存储", Settings.HISTORY, false);

        // === Section 3: Lockscreen Layout ===
        var lock = group(content, "锁屏布局");
        row(lock, "隐藏指纹图标", "隐藏指纹圆环，保留按压解锁", Settings.HIDE_ICON, false);
        row(lock, "堆叠通知下沉", "允许通知向下延伸至指纹区域", Settings.STACK_SINK, false);

        var note = text("息屏光效、色彩与图标样式保存后即时生效；桌面与锁屏相关开关更改后请重启生效。", 12, muted);
        note.setPadding(dp(5), dp(16), dp(5), 0);
        content.addView(note);

        setContentView(scroll);
        syncPreviewControls();
        syncChoiceChips();
        refresh();
    }

    private void addLivePreviewStage(LinearLayout card) {
        var stage = new LinearLayout(this);
        stage.setOrientation(LinearLayout.HORIZONTAL);
        stage.setGravity(Gravity.CENTER_VERTICAL);
        stage.setPadding(dp(14), dp(16), dp(14), dp(14));

        // Miniature OLED Phone Frame
        var frame = new LinearLayout(this);
        frame.setPadding(dp(4), dp(4), dp(4), dp(4));
        var frameBg = round(0xff0b0c10, 22);
        frameBg.setStroke(dp(1), dark ? 0x33ffffff : 0x33000000);
        frame.setBackground(frameBg);
        previewView = new PreviewView(this);
        frame.addView(previewView, dp(104), dp(226));
        stage.addView(frame);

        // Right-side simulation controls
        var side = column();
        side.setPadding(dp(14), 0, 0, 0);

        var heading = text("实时效果预览", 15, ink);
        heading.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        side.addView(heading);

        var sub = text("与息屏实机共用同一渲染引擎", 12, muted);
        sub.setPadding(0, dp(2), 0, dp(10));
        side.addView(sub);

        var appLabel = text("模拟通知来源", 12, muted);
        appLabel.setPadding(0, 0, 0, dp(5));
        side.addView(appLabel);

        String[] appNames = {"微信", "信息", "音乐", "邮件"};
        var appGrid = createMiniGrid(appNames, previewAppChips, idx -> {
            previewAppIndex = idx;
            syncPreviewControls();
            previewView.restart();
        });
        side.addView(appGrid);

        var countLabel = text("模拟应用数量", 12, muted);
        countLabel.setPadding(0, dp(10), 0, dp(5));
        side.addView(countLabel);

        String[] countNames = {"1", "3", "5", "6+"};
        int[] countValues = {1, 3, 5, 7};
        var countGrid = createMiniGrid(countNames, previewCountChips, idx -> {
            previewCount = countValues[idx];
            syncPreviewControls();
            previewView.restart();
        });
        side.addView(countGrid);

        var replay = text("重播动效", 12, accent);
        replay.setGravity(Gravity.CENTER);
        replay.setPadding(dp(10), dp(7), dp(10), dp(7));
        var replayBg = round(chipBg, 10);
        replayBg.setStroke(dp(1), chipBorder);
        replay.setBackground(replayBg);
        var replayLp = new LinearLayout.LayoutParams(-1, -2);
        replayLp.topMargin = dp(10);
        replay.setOnClickListener(v -> previewView.restart());
        side.addView(replay, replayLp);

        stage.addView(side, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(stage);
    }

    private LinearLayout createMiniGrid(String[] labels, List<ChoiceChip> store, java.util.function.IntConsumer onPick) {
        var row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            var chip = makeChipView(labels[i], 12);
            chip.setOnClickListener(v -> onPick.accept(idx));
            var lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (i > 0) lp.leftMargin = dp(5);
            row.addView(chip, lp);
            store.add(new ChoiceChip(String.valueOf(i), chip));
        }
        return row;
    }

    private void addCategorizedLightSection(LinearLayout card) {
        var title = text("提醒光效（20 款 · 全部支持色彩跟随）", 13, muted);
        title.setPadding(dp(16), dp(12), dp(16), dp(7));
        card.addView(title);

        // 3 category tabs: 涟漪 / 柔光 / 月晕
        var tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setPadding(dp(14), 0, dp(14), dp(8));
        for (int c = 0; c < Settings.CAT_NAMES.length; c++) {
            final int catIdx = c;
            var tab = makeChipView(Settings.CAT_NAMES[c], 12);
            tab.setOnClickListener(v -> {
                activeCategory = catIdx;
                syncCategoryTabs();
            });
            var lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (c > 0) lp.leftMargin = dp(6);
            tabBar.addView(tab, lp);
            categoryTabs.add(tab);
        }
        card.addView(tabBar);

        // One 3-column grid per category (only active category is VISIBLE)
        List<ChoiceChip> allLightChips = new ArrayList<>();
        for (int c = 0; c < Settings.CAT_LIGHT_IDS.length; c++) {
            var container = column();
            container.setPadding(dp(14), 0, dp(14), dp(4));
            String[] ids = Settings.CAT_LIGHT_IDS[c];
            String[] names = Settings.CAT_LIGHT_NAMES[c];
            for (int i = 0; i < ids.length; i += 3) {
                var row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                var rowLp = new LinearLayout.LayoutParams(-1, -2);
                if (i > 0) rowLp.topMargin = dp(6);
                for (int col = 0; col < 3; col++) {
                    int idx = i + col;
                    var lp = new LinearLayout.LayoutParams(0, -2, 1);
                    if (col > 0) lp.leftMargin = dp(6);
                    if (idx < ids.length) {
                        String id = ids[idx];
                        var chip = makeChipView(names[idx], 13);
                        chip.setOnClickListener(v -> {
                            stringValues.put(Settings.LIGHT_STYLE, id);
                            syncChoiceChips();
                            previewView.restart();
                            saveString(Settings.LIGHT_STYLE, id);
                        });
                        allLightChips.add(new ChoiceChip(id, chip));
                        row.addView(chip, lp);
                    } else {
                        row.addView(new View(this), lp);
                    }
                }
                container.addView(row, rowLp);
            }
            categoryGrids.add(container);
            card.addView(container);
        }
        chipGroups.put(Settings.LIGHT_STYLE, allLightChips);
    }

    private void addCutoutCalibrationBox(LinearLayout card) {
        cutoutCalibBox = column();
        cutoutCalibBox.setPadding(dp(14), dp(8), dp(14), dp(4));

        var inner = column();
        var boxBg = round(chipBg, 12);
        boxBg.setStroke(dp(1), chipBorder);
        inner.setBackground(boxBg);
        inner.setPadding(dp(12), dp(9), dp(12), dp(9));

        var headRow = new LinearLayout(this);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        var lbl = text("顶孔位置微调（自动适配澎湃挖孔屏）", 12, muted);
        headRow.addView(lbl, new LinearLayout.LayoutParams(0, -2, 1));
        var resetBtn = text("重置", 12, accent);
        resetBtn.setPadding(dp(8), dp(2), dp(2), dp(2));
        resetBtn.setOnClickListener(v -> {
            camYOffset = 0;
            camROffset = 0;
            syncCutoutCalibration();
            saveInt(Settings.CAM_Y_OFFSET, 0);
            saveInt(Settings.CAM_R_OFFSET, 0);
            previewView.invalidate();
        });
        headRow.addView(resetBtn);
        inner.addView(headRow);

        camYReadout = text("上下 0px", 12, ink);
        inner.addView(nudgeRow("上下位置", camYReadout, -2, 2, delta -> {
            camYOffset = Math.max(-40, Math.min(40, camYOffset + delta));
            syncCutoutCalibration();
            saveInt(Settings.CAM_Y_OFFSET, camYOffset);
            previewView.invalidate();
        }));

        camRReadout = text("半径 0px", 12, ink);
        inner.addView(nudgeRow("孔位半径", camRReadout, -1, 1, delta -> {
            camROffset = Math.max(-20, Math.min(20, camROffset + delta));
            syncCutoutCalibration();
            saveInt(Settings.CAM_R_OFFSET, camROffset);
            previewView.invalidate();
        }));

        cutoutCalibBox.addView(inner);
        card.addView(cutoutCalibBox);
    }

    private LinearLayout nudgeRow(String label, TextView readout, int minusDelta, int plusDelta,
                                  java.util.function.IntConsumer onStep) {
        var row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, 0);
        row.addView(text(label, 12, muted), new LinearLayout.LayoutParams(0, -2, 1));
        var minus = makeChipView("−", 14);
        styleChip(minus, false);
        minus.setPadding(dp(12), dp(3), dp(12), dp(3));
        minus.setOnClickListener(v -> onStep.accept(minusDelta));
        row.addView(minus);

        readout.setGravity(Gravity.CENTER);
        readout.setPadding(dp(10), 0, dp(10), 0);
        row.addView(readout, new LinearLayout.LayoutParams(dp(72), -2));

        var plus = makeChipView("+", 14);
        styleChip(plus, false);
        plus.setPadding(dp(12), dp(3), dp(12), dp(3));
        plus.setOnClickListener(v -> onStep.accept(plusDelta));
        row.addView(plus);
        return row;
    }

    private void syncCategoryTabs() {
        for (int i = 0; i < categoryTabs.size(); i++) {
            boolean on = (i == activeCategory);
            var tv = categoryTabs.get(i);
            var bg = round(on ? (dark ? 0xff26384d : 0xffe0f2f7) : chipBg, 9);
            bg.setStroke(dp(1), on ? accent : chipBorder);
            tv.setBackground(bg);
            tv.setTextColor(on ? accent : muted);
            tv.setTypeface(on ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
            categoryGrids.get(i).setVisibility(on ? View.VISIBLE : View.GONE);
        }
    }

    private void syncCutoutCalibration() {
        if (cutoutCalibBox == null) return;
        String cur = stringValues.get(Settings.LIGHT_STYLE);
        boolean show = Settings.usesCutout(cur);
        cutoutCalibBox.setVisibility(show ? View.VISIBLE : View.GONE);
        if (camYReadout != null) camYReadout.setText((camYOffset > 0 ? "+" : "") + camYOffset + " px");
        if (camRReadout != null) camRReadout.setText((camROffset > 0 ? "+" : "") + camROffset + " px");
    }

    private void addChipSection(LinearLayout card, String label, String key,
                                String[] ids, String[] names, int cols) {
        var title = text(label, 13, muted);
        title.setPadding(dp(16), dp(12), dp(16), dp(7));
        card.addView(title);

        var container = column();
        container.setPadding(dp(14), 0, dp(14), dp(4));
        List<ChoiceChip> group = new ArrayList<>();
        for (int i = 0; i < ids.length; i += cols) {
            var row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            var rowLp = new LinearLayout.LayoutParams(-1, -2);
            if (i > 0) rowLp.topMargin = dp(6);
            for (int c = 0; c < cols; c++) {
                int idx = i + c;
                var lp = new LinearLayout.LayoutParams(0, -2, 1);
                if (c > 0) lp.leftMargin = dp(6);
                if (idx < ids.length) {
                    String id = ids[idx];
                    var chip = makeChipView(names[idx], 13);
                    chip.setOnClickListener(v -> {
                        stringValues.put(key, id);
                        syncChoiceChips();
                        previewView.restart();
                        saveString(key, id);
                    });
                    group.add(new ChoiceChip(id, chip));
                    row.addView(chip, lp);
                } else {
                    row.addView(new View(this), lp);
                }
            }
            container.addView(row, rowLp);
        }
        chipGroups.put(key, group);
        card.addView(container);
    }

    private TextView makeChipView(String label, int textSizeSp) {
        var tv = text(label, textSizeSp, ink);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(dp(6), dp(8), dp(6), dp(8));
        return tv;
    }

    private void styleChip(TextView tv, boolean selected) {
        var bg = round(selected ? chipSelectedBg : chipBg, 10);
        bg.setStroke(dp(1), selected ? chipSelectedBg : chipBorder);
        tv.setBackground(bg);
        tv.setTextColor(selected ? chipSelectedInk : ink);
        tv.setTypeface(selected ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
    }

    private void syncChoiceChips() {
        for (var entry : chipGroups.entrySet()) {
            String cur = stringValues.get(entry.getKey());
            for (ChoiceChip chip : entry.getValue()) {
                styleChip(chip.view, chip.value.equals(cur));
            }
        }
        syncCategoryTabs();
        syncCutoutCalibration();
    }

    private void syncPreviewControls() {
        for (int i = 0; i < previewAppChips.size(); i++) {
            styleChip(previewAppChips.get(i).view, i == previewAppIndex);
        }
        int[] countValues = {1, 3, 5, 7};
        for (int i = 0; i < previewCountChips.size(); i++) {
            styleChip(previewCountChips.get(i).view, countValues[i] == previewCount);
        }
    }

    private void addDivider(LinearLayout card) {
        var line = new View(this);
        line.setBackgroundColor(dark ? 0x18ffffff : 0x14000000);
        var lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
        lp.leftMargin = dp(16);
        lp.rightMargin = dp(16);
        lp.topMargin = dp(6);
        lp.bottomMargin = dp(4);
        card.addView(line, lp);
    }

    private LinearLayout column() {
        var layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private GradientDrawable round(int color, int radius) {
        var drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private TextView text(String value, int size, int color) {
        var label = new TextView(this);
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        return label;
    }

    private LinearLayout group(LinearLayout content, String name) {
        var label = text(name, 14, accent);
        label.setPadding(dp(5), dp(18), 0, dp(7));
        content.addView(label);
        var card = column();
        card.setBackground(round(cardBg, 19));
        content.addView(card);
        return card;
    }

    private Drawable slider(boolean on) {
        var track = round(on ? 0xff147b90 : 0xff94a3b5, 13);
        var thumb = round(0xffffffff, 10);
        var layers = new LayerDrawable(new Drawable[]{track, thumb});
        layers.setLayerInset(1, dp(on ? 23 : 3), dp(3), dp(on ? 3 : 23), dp(3));
        return layers;
    }

    private void row(LinearLayout card, String name, String detail, String key, boolean liveEffect) {
        var line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(16), dp(12), dp(12), dp(12));
        var labels = column();
        labels.addView(text(name, 16, ink));
        var helper = text(detail, 12, muted);
        helper.setPadding(0, dp(3), dp(8), 0);
        labels.addView(helper);
        line.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        var toggle = new CheckBox(this);
        toggle.setContentDescription(name);
        toggle.setButtonDrawable(null);
        toggle.setButtonTintList(null);
        var states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_checked}, slider(true));
        states.addState(new int[]{}, slider(false));
        toggle.setBackground(states);
        toggle.setMinWidth(0);
        toggle.setMinHeight(0);
        toggle.setOnCheckedChangeListener((button, value) -> {
            boolValues.put(key, value);
            if (liveEffect && previewView != null) previewView.invalidate();
            saveBool(button, key, value, liveEffect);
        });
        switches.put(key, toggle);
        line.addView(toggle, dp(46), dp(26));
        line.setOnClickListener(v -> {
            if (toggle.isEnabled()) toggle.toggle();
        });
        card.addView(line);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = new WeakReference<>(this);
        if (!listening) {
            listening = true;
            XposedServiceHelper.registerListener(new XposedServiceHelper.OnServiceListener() {
                @Override
                public void onServiceBind(XposedService bound) {
                    service = bound;
                    updateVisible();
                }

                @Override
                public void onServiceDied(XposedService lost) {
                    if (service == lost) {
                        service = null;
                        updateVisible();
                    }
                }
            });
        }
        refresh();
    }

    @Override
    protected void onStop() {
        if (visible.get() == this) visible.clear();
        super.onStop();
    }

    private static void updateVisible() {
        SettingsActivity activity = visible.get();
        if (activity != null) activity.runOnUiThread(activity::refresh);
    }

    private final Map<String,android.widget.SeekBar> bars=new LinkedHashMap<>();
    private final Map<String,Integer> defaultNumbers=new LinkedHashMap<>();
    private final Map<String,String> defaultChoices=new LinkedHashMap<>();
    private void choice(LinearLayout card,String title,String key,String ids,String labels,int cols){
        String[] values=ids.split(" ");
        defaultChoices.put(key,values[0]);
        addChipSection(card,title,key,values,labels.split(" "),cols);
    }
    private TextView intervalLabel;
    private void updateInterval(){
        if(intervalLabel!=null&&bars.containsKey("extra")&&bars.containsKey("period")){
            float seconds=bars.get("period").getProgress()/10f;
            intervalLabel.setText("同应用间隔 "+(seconds+bars.get("extra").getProgress())+" 秒 · 推荐额外 4 秒，其他应用无额外等待");
        }
    }
    private void control(LinearLayout card,String label,String key,int min,int max,int value){
        var title=text("",13,muted);
        title.setPadding(dp(16),dp(12),dp(16),0);
        card.addView(title);
        var bar=new android.widget.SeekBar(this);
        bars.put(key,bar);defaultNumbers.put(key,value);
        bar.setMin(min);bar.setMax(max);
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(android.widget.SeekBar b,int v,boolean user){
                String str=switch(key){
                    case "period" -> v/10f+" 秒";
                    case "extra" -> v+" 秒";
                    case "gap" -> v/2f+" 秒";
                    case "breath" -> v/10f+" 秒";
                    case "from","to" -> String.format(java.util.Locale.ROOT,"%02d:%02d",v/60,v%60);
                    default -> v==0?"直至清除":Math.max(5,v)+" 秒";
                };
                title.setText(label+"    "+str);updateInterval();
                if(user&&!b.isPressed())saveInt(key,v);
            }
            public void onStartTrackingTouch(android.widget.SeekBar b){}
            public void onStopTrackingTouch(android.widget.SeekBar b){saveInt(key,b.getProgress());previewView.restart();}
        });
        bar.setProgress(value);if(title.length()==0)title.setText(label+("limit".equals(key)?"    直至清除":"    0 秒"));
        card.addView(bar,new LinearLayout.LayoutParams(-1,dp(40)));
    }
    private void refresh() {
        XposedService current = service;
        preferences = null;
        switches.values().forEach(button -> button.setEnabled(false));
        status.setText(DISCONNECTED);
        if (current == null) return;
        updating = true;
        try {
            if (current.getApiVersion() < 102) {
                status.setText("需要支持 Xposed API 102 的框架。");
                return;
            }
            SharedPreferences remote = current.getRemotePreferences(Settings.GROUP);
            for (var entry : switches.entrySet()) {
                boolean val = remote.getBoolean(entry.getKey(), true);
                boolValues.put(entry.getKey(), val);
                entry.getValue().setChecked(val);
                entry.getValue().setEnabled(true);
            }
            String light = Settings.normalizeLight(remote.getString(Settings.LIGHT_STYLE, Settings.LIGHT_POND));
            stringValues.put(Settings.LIGHT_STYLE, light);
            stringValues.put(Settings.COLOR_MODE, remote.getString(Settings.COLOR_MODE, Settings.COLOR_TINTED));
            stringValues.put(Settings.ICON_STYLE, remote.getString(Settings.ICON_STYLE, Settings.ICON_CRYSTAL));
            stringValues.put(Settings.ICON_POS, remote.getString(Settings.ICON_POS, Settings.POS_GOLDEN));
            camYOffset = remote.getInt(Settings.CAM_Y_OFFSET, 0);
            camROffset = remote.getInt(Settings.CAM_R_OFFSET, 0);
            for(var e:bars.entrySet())e.getValue().setProgress(remote.getInt(e.getKey(),defaultNumbers.get(e.getKey())));
            for(var e:defaultChoices.entrySet())stringValues.put(e.getKey(),remote.getString(e.getKey(),e.getValue()));
            activeCategory = Settings.categoryOf(light);
            syncChoiceChips();

            preferences = remote;
            var scope = current.getScope();
            status.setText(scope.contains("com.android.systemui") && scope.contains("com.miui.aod")
                    ? "LSPosed 已连接  ·  息屏光效样式即时生效"
                    : "请勾选系统界面、息屏与锁屏编辑");
        } catch (RuntimeException error) {
            status.setText("读取设置失败。请检查 Xposed 框架连接。");
        } finally {
            updating = false;
        }
    }

    private void saveInt(String key, int value) {
        if (updating || preferences == null) return;
        try {
            if (preferences.edit().putInt(key, value).commit()) {
                status.setText(SAVED_LIVE);
                return;
            }
        } catch (RuntimeException error) {
            android.util.Log.w("Glint", "Unable to save " + key, error);
        }
        status.setText("保存失败，请检查 Xposed 框架连接。");
    }

    private void saveString(String key, String value) {
        if (updating || preferences == null) return;
        try {
            if (preferences.edit().putString(key, value).commit()) {
                status.setText(SAVED_LIVE);
                return;
            }
        } catch (RuntimeException error) {
            android.util.Log.w("Glint", "Unable to save " + key, error);
        }
        status.setText("保存失败，请检查 Xposed 框架连接。");
    }

    private void saveBool(CompoundButton toggle, String key, boolean checked, boolean liveEffect) {
        if (updating || preferences == null) return;
        try {
            if (preferences.edit().putBoolean(key, checked).commit()) {
                status.setText(liveEffect ? SAVED_LIVE : SAVED_REBOOT);
                return;
            }
        } catch (RuntimeException error) {
            android.util.Log.w("Glint", "Unable to save " + key, error);
        }
        updating = true;
        toggle.setChecked(!checked);
        updating = false;
        status.setText("保存失败，请重新连接 Xposed 框架后再试。");
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    // === Built-in Live OLED Preview View powered by PulseRenderer ===
    private final class PreviewView extends View {
        private final int[] previewBadges={11,2,3,1,5};
        private final PulseRenderer renderer = new PulseRenderer();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path screenClip = new Path();
        private final RectF screenRect = new RectF();
        private final SampleIconDrawable[] samplePool = {
            new SampleIconDrawable(0xFF07C160, 0), // WeChat green
            new SampleIconDrawable(0xFF3B82F6, 1), // Messages blue
            new SampleIconDrawable(0xFFF43F5E, 2), // Music crimson
            new SampleIconDrawable(0xFFF59E0B, 3), // Mail amber
            new SampleIconDrawable(0xFF8B5CF6, 4), // Calendar violet
            new SampleIconDrawable(0xFF0EA5E9, 5), // Pay sky
            new SampleIconDrawable(0xFFEC4899, 6)  // Note pink
        };
        private long startMs = SystemClock.uptimeMillis() - 1200L;

        PreviewView(Context context) {
            super(context);
        }

        void restart() {
            startMs = SystemClock.uptimeMillis();
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            PulseRenderer.Metrics m = PulseRenderer.resolveMetrics(null, w, h, camYOffset, camROffset);

            canvas.save();
            screenRect.set(0, 0, w, h);
            screenClip.reset();
            screenClip.addRoundRect(screenRect, m.cornerR, m.cornerR, Path.Direction.CW);
            canvas.clipPath(screenClip);

            // Pure OLED black
            canvas.drawColor(Color.BLACK);

            long period=bars.containsKey("period")?bars.get("period").getProgress()*100L:8000L;
            long elapsed = (SystemClock.uptimeMillis() - startMs) % period;
            double progress = elapsed / (double)period;

            String lightStyle = stringValues.getOrDefault(Settings.LIGHT_STYLE, Settings.LIGHT_POND);
            String colorMode = stringValues.getOrDefault(Settings.COLOR_MODE, Settings.COLOR_TINTED);
            String iconStyle = stringValues.getOrDefault(Settings.ICON_STYLE, Settings.ICON_CRYSTAL);
            String iconPos = stringValues.getOrDefault(Settings.ICON_POS, Settings.POS_GOLDEN);
            boolean showLight = Boolean.TRUE.equals(boolValues.getOrDefault(Settings.PULSE, true));
            boolean showIcon = Boolean.TRUE.equals(boolValues.getOrDefault(Settings.ICON, true));
            boolean multi = Boolean.TRUE.equals(boolValues.getOrDefault(Settings.MULTI_ICON, true));

            SampleIconDrawable primary = samplePool[previewAppIndex % samplePool.length];
            int accentColor = primary.accentColor;

            if (showLight) {
                renderer.drawLight(canvas, m, lightStyle, colorMode, accentColor, iconPos, progress);
            }

            if (showIcon) {
                List<Drawable> cluster = new ArrayList<>(previewCount);
                cluster.add(primary);
                for (int i = 0; i < samplePool.length && cluster.size() < previewCount; i++) {
                    if (i != previewAppIndex) cluster.add(samplePool[i]);
                }
                renderer.counts=previewBadges;
                renderer.layout=stringValues.getOrDefault("layout","sat");
                renderer.badges=stringValues.getOrDefault("badges","number");
                renderer.drawIconCluster(canvas, m, cluster, accentColor, multi,
                        iconStyle, lightStyle, iconPos, progress);
            }

            // Punch-hole camera dot
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF040406);
            canvas.drawCircle(m.camX, m.camY, m.camR, paint);
            if (!Settings.usesCutout(lightStyle)) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1f);
                paint.setColor(0x22FFFFFF);
                canvas.drawCircle(m.camX, m.camY, m.camR, paint);
            }
            canvas.restore();

            postInvalidateOnAnimation();
        }
    }

    /** Crisp vector sample icon for the built-in SettingsActivity live preview. */
    private static final class SampleIconDrawable extends Drawable {
        final int accentColor;
        private final int kind;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rf = new RectF();
        private int alpha = 255;

        SampleIconDrawable(int accentColor, int kind) {
            this.accentColor = accentColor;
            this.kind = kind;
        }

        @Override
        public void draw(Canvas canvas) {
            var b = getBounds();
            if (b.isEmpty()) return;
            float cx = b.exactCenterX(), cy = b.exactCenterY();
            float s = Math.min(b.width(), b.height());
            int r = Color.red(accentColor), g = Color.green(accentColor), bl = Color.blue(accentColor);
            int topC = Color.argb(alpha, Math.min(255, r + 26), Math.min(255, g + 26), Math.min(255, bl + 26));
            int botC = Color.argb(alpha, Math.max(0, r - 22), Math.max(0, g - 22), Math.max(0, bl - 22));

            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, topC, botC, Shader.TileMode.CLAMP));
            rf.set(b);
            canvas.drawRoundRect(rf, s * 0.24f, s * 0.24f, paint);
            paint.setShader(null);

            int fg = Color.argb(Math.round(alpha * 0.96f), 255, 255, 255);
            paint.setColor(fg);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);

            if (kind == 0) { // chat bubbles
                rf.set(cx - s * 0.36f, cy - s * 0.24f, cx + s * 0.08f, cy + s * 0.12f);
                canvas.drawOval(rf, paint);
                rf.set(cx - s * 0.02f, cy - s * 0.04f, cx + s * 0.34f, cy + s * 0.25f);
                canvas.drawOval(rf, paint);
            } else if (kind == 1) { // single bubble
                rf.set(cx - s * 0.28f, cy - s * 0.24f, cx + s * 0.28f, cy + s * 0.18f);
                canvas.drawOval(rf, paint);
                canvas.drawCircle(cx - s * 0.14f, cy + s * 0.22f, s * 0.07f, paint);
            } else if (kind == 2) { // music note
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1.5f, s * 0.10f));
                canvas.drawLine(cx - s * 0.08f, cy + s * 0.16f, cx - s * 0.08f, cy - s * 0.22f, paint);
                canvas.drawLine(cx - s * 0.08f, cy - s * 0.22f, cx + s * 0.20f, cy - s * 0.27f, paint);
                canvas.drawLine(cx + s * 0.20f, cy - s * 0.27f, cx + s * 0.20f, cy + s * 0.08f, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx - s * 0.15f, cy + s * 0.18f, s * 0.10f, paint);
                canvas.drawCircle(cx + s * 0.13f, cy + s * 0.10f, s * 0.10f, paint);
            } else if (kind == 3) { // mail
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1.4f, s * 0.085f));
                rf.set(cx - s * 0.27f, cy - s * 0.18f, cx + s * 0.27f, cy + s * 0.18f);
                canvas.drawRoundRect(rf, s * 0.06f, s * 0.06f, paint);
                canvas.drawLine(rf.left + s * 0.04f, rf.top + s * 0.04f, cx, cy + s * 0.04f, paint);
                canvas.drawLine(cx, cy + s * 0.04f, rf.right - s * 0.04f, rf.top + s * 0.04f, paint);
            } else { // geometric dot / badge
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1.4f, s * 0.09f));
                canvas.drawCircle(cx, cy, s * 0.22f, paint);
            }
        }

        @Override public void setAlpha(int alpha) { this.alpha = alpha; }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
