package app.myteslaspeed.android;

import android.Manifest;
import android.app.Activity;
import android.app.PictureInPictureParams;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.util.Rational;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

/**
 * 主畫面：開車時看的儀表。大字車速、速限標誌、前方測速、區間平均。
 * 直放時上下排，橫放（手機架）時左右排。
 */
public class MainActivity extends Activity implements AppState.Listener, AppUpdater.Listener,
        MusicLink.Listener, VoiceInput.Listener {
    static final String EXTRA_START = "start";
    private static final int REQ_PERMISSIONS = 1;
    private static final int REQ_MIC = 3;

    private TextView status, speed, speedUnit, camChip, camBig, camSub, secAvg, secSub, spoken, startStop;
    private SpeedLimitSign sign;
    private LinearLayout camCard, secCard;
    private ProgressBar secProgress;
    private LinearLayout updCard;
    private TextView updTitle, updNotes, updStatus, updButton;
    private TextView musicChip, musicTitle, musicArtist, musicPlay, micButton, voiceStatus;
    private MusicLink music;
    private VoiceInput voice;
    private String voiceText = "";
    private boolean voiceListening;
    private View content;
    private boolean builtLand, inPip;
    private LinearLayout pipView;
    private TextView pipSpeed, pipCam;
    private SpeedLimitSign pipSign;
    private final View.OnClickListener toggle = v -> {
        if (AppState.running) {
            SpeedCamService.stop(this);
            CarSettings.setStoppedInCar(this, true);
        } else if (ensurePermissions()) SpeedCamService.start(this);
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        boolean land = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        builtLand = land;
        int pad = Ui.dp(this, 16);

        // 標題列
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(this, "MyTeslaSpeed", 20, Ui.TEXT, true);
        status = Ui.chip(this, "", Ui.MUTED, Ui.SURFACE_2);
        TextView settings = Ui.text(this, "設定", 15, Ui.TEXT, true);
        settings.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        Ui.clickable(settings, Ui.SURFACE_2, 14, v -> startActivity(new Intent(this, SettingsActivity.class)));
        header.addView(title);
        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipLp.leftMargin = Ui.dp(this, 10);
        header.addView(status, chipLp);
        header.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        header.addView(settings);

        // 新版本提示（沒在提醒時才顯示，不打擾開車）
        updCard = Ui.card(this);
        updCard.setBackground(Ui.rounded(this, 0xFF15233D, 20));
        updTitle = Ui.text(this, "", 18, Ui.TEXT, true);
        updNotes = Ui.text(this, "", 14, Ui.MUTED, false);
        updNotes.setPadding(0, Ui.dp(this, 6), 0, 0);
        updStatus = Ui.text(this, "", 13, Ui.BLUE, false);
        updStatus.setPadding(0, Ui.dp(this, 6), 0, 0);
        updButton = Ui.bigButton(this, "下載並更新", Ui.BLUE, v -> AppUpdater.downloadAndInstall(this));
        updButton.setTextSize(17);
        updButton.setMinHeight(Ui.dp(this, 52));
        updCard.addView(updTitle);
        updCard.addView(updNotes);
        updCard.addView(updStatus);
        updCard.addView(updButton, Ui.fullWidth(this, 12));
        updCard.setVisibility(View.GONE);

        // 車速＋速限
        LinearLayout hero = Ui.card(this);
        hero.setOrientation(LinearLayout.HORIZONTAL);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        hero.setPadding(Ui.dp(this, 24), Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20));
        LinearLayout speedBox = new LinearLayout(this);
        speedBox.setOrientation(LinearLayout.VERTICAL);
        speed = Ui.text(this, "--", land ? 120 : 96, Ui.TEXT, true);
        speed.setTypeface(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD));
        speedUnit = Ui.text(this, "km/h", 16, Ui.MUTED, true);
        speedUnit.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), 0, 0);
        speedBox.addView(speed);
        speedBox.addView(speedUnit);
        hero.addView(speedBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        sign = new SpeedLimitSign(this);
        int signSize = Ui.dp(this, land ? 120 : 100);
        hero.addView(sign, new LinearLayout.LayoutParams(signSize, signSize));

        // 前方測速
        camCard = Ui.card(this);
        camChip = Ui.chip(this, "", Ui.TEXT, Ui.SURFACE_2);
        camBig = Ui.text(this, "", 40, Ui.TEXT, true);
        camBig.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 6));
        camSub = Ui.text(this, "", 15, Ui.MUTED, false);
        camSub.setMaxLines(3);
        camSub.setEllipsize(TextUtils.TruncateAt.END);
        camSub.setLineSpacing(0, 1.2f);
        camCard.addView(wrap(camChip));
        camCard.addView(camBig);
        camCard.addView(camSub);

        // 區間測速
        secCard = Ui.card(this);
        TextView secChip = Ui.chip(this, "區間測速", Ui.BLUE, 0xFF15233D);
        secAvg = Ui.text(this, "", 40, Ui.TEXT, true);
        secAvg.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 6));
        secSub = Ui.text(this, "", 15, Ui.MUTED, false);
        secProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        secProgress.setMax(1000);
        secProgress.setProgressBackgroundTintList(ColorStateList.valueOf(Ui.LINE));
        secCard.addView(wrap(secChip));
        secCard.addView(secAvg);
        secCard.addView(secSub);
        LinearLayout.LayoutParams plp = Ui.fullWidth(this, 12);
        plp.height = Ui.dp(this, 8);
        secCard.addView(secProgress, plp);

        LinearLayout musicCard = buildMusicCard();

        startStop = Ui.bigButton(this, "", Ui.GREEN, toggle);
        TextView trips = Ui.softButton(this, "行程紀錄", v -> startActivity(new Intent(this, TripsActivity.class)));
        spoken = Ui.text(this, "", 13, Ui.MUTED, false);
        spoken.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4), 0);

        View content;
        if (land) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(pad, pad, pad, pad);
            LinearLayout left = new LinearLayout(this);
            left.setOrientation(LinearLayout.VERTICAL);
            left.addView(header);
            left.addView(updCard, Ui.fullWidth(this, 12));
            LinearLayout.LayoutParams heroLp = Ui.fullWidth(this, 12);
            heroLp.height = 0;
            heroLp.weight = 1;
            left.addView(hero, heroLp);
            left.addView(startStop, Ui.fullWidth(this, 12));
            LinearLayout right = new LinearLayout(this);
            right.setOrientation(LinearLayout.VERTICAL);
            right.addView(camCard, Ui.fullWidth(this, 0));
            right.addView(secCard, Ui.fullWidth(this, 12));
            right.addView(musicCard, Ui.fullWidth(this, 12));
            right.addView(trips, Ui.fullWidth(this, 12));
            right.addView(spoken);
            ScrollView rs = new ScrollView(this);
            rs.addView(right);
            row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            rlp.leftMargin = pad;
            row.addView(rs, rlp);
            content = row;
        } else {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(pad, pad, pad, pad * 2);
            col.addView(header);
            col.addView(updCard, Ui.fullWidth(this, 12));
            col.addView(hero, Ui.fullWidth(this, 16));
            col.addView(camCard, Ui.fullWidth(this, 12));
            col.addView(secCard, Ui.fullWidth(this, 12));
            col.addView(musicCard, Ui.fullWidth(this, 12));
            col.addView(startStop, Ui.fullWidth(this, 16));
            col.addView(trips, Ui.fullWidth(this, 10));
            col.addView(spoken);
            ScrollView scroll = new ScrollView(this);
            scroll.addView(col);
            content = scroll;
        }
        this.content = content;
        setContentView(content);
        Ui.setup(this, content);
        handleStartExtra(getIntent());
    }

    /** 音樂卡：正在播的歌、上一首／播放／下一首，和一顆大的「按一下說話」。 */
    private LinearLayout buildMusicCard() {
        music = MusicLink.get(this);
        voice = new VoiceInput(this, music, this);
        LinearLayout card = Ui.card(this);
        musicChip = Ui.chip(this, "音樂", Ui.TEXT, Ui.SURFACE_2);
        musicTitle = Ui.text(this, "", 20, Ui.TEXT, true);
        musicTitle.setSingleLine(true);
        musicTitle.setEllipsize(TextUtils.TruncateAt.END);
        musicTitle.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 2));
        musicArtist = Ui.text(this, "", 14, Ui.MUTED, false);
        musicArtist.setSingleLine(true);
        musicArtist.setEllipsize(TextUtils.TruncateAt.END);

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        TextView prev = Ui.softButton(this, "上一首", v -> music.previous());
        musicPlay = Ui.softButton(this, "播放", v -> music.playPause());
        TextView next = Ui.softButton(this, "下一首", v -> music.next());
        int gap = Ui.dp(this, 8);
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, Ui.dp(this, 56), 1);
        LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(0, Ui.dp(this, 56), 1);
        b.leftMargin = gap;
        LinearLayout.LayoutParams c = new LinearLayout.LayoutParams(0, Ui.dp(this, 56), 1);
        c.leftMargin = gap;
        controls.addView(prev, a);
        controls.addView(musicPlay, b);
        controls.addView(next, c);

        micButton = Ui.bigButton(this, "按一下說話", Ui.BLUE, v -> onMic());
        voiceStatus = Ui.text(this, "", 14, Ui.MUTED, false);
        voiceStatus.setPadding(Ui.dp(this, 2), Ui.dp(this, 8), 0, 0);

        card.addView(wrap(musicChip));
        card.addView(musicTitle);
        card.addView(musicArtist);
        card.addView(controls, Ui.fullWidth(this, 14));
        card.addView(micButton, Ui.fullWidth(this, 10));
        card.addView(voiceStatus);
        return card;
    }

    private void onMic() {
        if (!voice.listening() && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        if (!voice.listening()) WakeWord.hold(true);
        voice.toggle();
    }

    @Override public void onMusicChanged() { runOnUiThread(this::renderMusic); }

    @Override public void onVoiceStatus(String text, boolean listening) {
        voiceText = text == null ? "" : text;
        voiceListening = listening;
        if (!listening) WakeWord.hold(false);
        runOnUiThread(this::renderMusic);
    }

    private void renderMusic() {
        if (music == null) return;
        boolean installed = music.installed();
        if (music.connected()) {
            Ui.setChip(musicChip, music.playing ? "MyMusic 播放中" : "MyMusic", music.playing ? Ui.GREEN : Ui.TEXT,
                    music.playing ? Ui.GREEN_BG : Ui.SURFACE_2);
            musicTitle.setText(music.title.isEmpty() ? "按播放開始聽" : music.title);
            musicArtist.setText(music.title.isEmpty() ? "會接著播上次的歌，沒有的話播我的最愛" : music.artist);
        } else {
            Ui.setChip(musicChip, "音樂", Ui.TEXT, Ui.SURFACE_2);
            musicTitle.setText(!installed ? "沒有安裝 MyMusic" : music.failed() ? "MyMusic 需要更新" : "連線 MyMusic…");
            musicArtist.setText(!installed ? "按鍵會控制手機上正在播放的音樂 App"
                    : music.failed() ? "更新到 0.9.6 以上才能連動和語音點歌，現在按鍵會控制正在播放的 App"
                    : "");
        }
        musicArtist.setVisibility(musicArtist.getText().length() == 0 ? View.GONE : View.VISIBLE);
        musicPlay.setText(music.connected() && music.playing ? "暫停" : "播放");
        micButton.setText(voiceListening ? "聆聽中，按一下取消" : "按一下說話");
        Ui.clickable(micButton, voiceListening ? Ui.RED : Ui.BLUE, 18, v -> onMic());
        String hint = !voiceText.isEmpty() ? voiceText
                : WakeWord.listening() ? "也可以直接說「你好小特」，嗶一聲後說：下一首、暫停、播放周杰倫晴天"
                : "可以說：下一首、暫停、播放、播放周杰倫晴天、播放開車歌單";
        voiceStatus.setText(hint);
    }

    private View wrap(View chip) {
        LinearLayout l = new LinearLayout(this);
        l.addView(chip);
        return l;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleStartExtra(intent);
    }

    /** 從「已連上車子，點一下開始」的通知打開時，直接開始提醒。 */
    private void handleStartExtra(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(EXTRA_START, false)) return;
        intent.removeExtra(EXTRA_START);
        Notifications.cancelTapToStart(this);
        if (!AppState.running && ensurePermissions()) SpeedCamService.start(this);
    }

    @Override protected void onStart() {
        super.onStart();
        AppState.screenStarted();
        AppState.setListener(this);
        // 連上車子時從背景開始的話還沒拿到麥克風；現在畫面在前景，補拿給喚醒詞用。
        if (AppState.running && !AppState.micReady && WakeWord.canRun(this)) SpeedCamService.refreshMic(this);
        render();
    }

    @Override protected void onStop() {
        AppState.clearListener(this);
        AppState.screenStopped();
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        AppUpdater.setListener(this);
        if (AppState.cameraCount < 0) preloadCount();
        AppUpdater.checkIfDue(this);
        AppUpdater.resumeInstallIfAllowed(this);
        music.setListener(this);
        music.use("screen");
        render();
        renderMusic();
        startIfInCar();
    }

    /** 打開 App 時如果車子藍牙已經連著（例如上車時系統沒通知到），直接開始提醒。 */
    private void startIfInCar() {
        if (AppState.running || !CarSettings.autoStart(this) || CarSettings.stoppedInCar(this)) return;
        if (CarSettings.address(this).isEmpty() || !AutoStart.hasBluetooth(this) || !AutoStart.hasFineLocation(this)) return;
        CarCheck.isCarConnected(this, yes -> runOnUiThread(() -> {
            if (!yes || AppState.running || isFinishing()) return;
            CarSettings.log(this, "打開 App 時車子已連著，已開始提醒（上車時沒收到系統通知）");
            Notifications.cancelTapToStart(this);
            SpeedCamService.start(this);
        }));
    }

    @Override protected void onPause() {
        AppUpdater.setListener(null);
        if (voice.listening()) voice.cancel();
        music.setListener(null);
        music.release("screen");
        super.onPause();
    }

    @Override protected void onDestroy() {
        voice.destroy();
        super.onDestroy();
    }

    @Override public void onStateChanged() { runOnUiThread(this::render); }

    @Override public void onUpdateChanged() { runOnUiThread(this::render); }

    private void renderUpdate() {
        AppUpdater.Release r = AppUpdater.available;
        if (r == null || AppState.running) { updCard.setVisibility(View.GONE); return; }
        updCard.setVisibility(View.VISIBLE);
        updTitle.setText("有新版本 " + r.versionName + "（目前 " + AppUpdater.installedName(this) + "）");
        updNotes.setText(r.notes);
        updNotes.setVisibility(r.notes.isEmpty() ? View.GONE : View.VISIBLE);
        String st = AppUpdater.status;
        boolean showStatus = st != null && !st.isEmpty() && !st.startsWith("有新版本");
        updStatus.setText(showStatus ? st : "");
        updStatus.setVisibility(showStatus ? View.VISIBLE : View.GONE);
        int p = AppUpdater.progress;
        updButton.setText(p >= 0 ? "下載中 " + p + "%" : AppUpdater.busy ? "請稍候…" : "下載並更新");
        updButton.setEnabled(!AppUpdater.busy);
        updButton.setAlpha(AppUpdater.busy ? 0.6f : 1f);
    }

    private void render() {
        boolean running = AppState.running;
        updatePipParams(running);
        if (inPip) { renderPip(); return; }
        renderUpdate();
        // 提醒中時畫面保持亮著，放在手機架上當儀表用。
        if (running) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        if (running) Ui.setChip(status, "提醒中", Ui.GREEN, Ui.GREEN_BG);
        else Ui.setChip(status, "未啟動", Ui.MUTED, Ui.SURFACE_2);

        int kmh = AppState.speedKmh;
        int dist = AppState.nextDistance, limit = AppState.nextLimit;
        boolean nearOver = running && dist >= 0 && dist <= 300 && limit > 0 && kmh > limit;
        boolean secOver = running && AppState.sectionActive && AppState.sectionLimit > 0 && AppState.sectionAvg > AppState.sectionLimit;
        speed.setText(running && kmh >= 0 ? String.valueOf(kmh) : "--");
        speed.setTextColor(nearOver || secOver ? Ui.RED : Ui.TEXT);
        int signLimit = running && dist >= 0 ? limit : (running && AppState.sectionActive ? AppState.sectionLimit : 0);
        sign.setLimit(signLimit);
        sign.setVisibility(signLimit > 0 ? View.VISIBLE : View.INVISIBLE);

        // 前方測速卡片
        if (!running) {
            Ui.setChip(camChip, "準備好了", Ui.TEXT, Ui.SURFACE_2);
            camBig.setText("按下開始提醒");
            camBig.setTextSize(28);
            camSub.setText(dataLine() + "\n螢幕關掉也會持續提醒" + (CarSettings.autoStart(this) ? "；連上車子藍牙也會自動開始" : ""));
            camCard.setBackground(Ui.rounded(this, Ui.SURFACE, 20));
        } else if (dist < 0) {
            Ui.setChip(camChip, "前方", Ui.TEXT, Ui.SURFACE_2);
            camBig.setText("沒有測速");
            camBig.setTextSize(32);
            camSub.setText("附近 1.2 公里內沒有拍你這個方向的測速");
            camCard.setBackground(Ui.rounded(this, Ui.SURFACE, 20));
        } else {
            boolean section = AppState.nextSection;
            int bg = nearOver ? Ui.RED_BG : dist <= 500 ? Ui.AMBER_BG : Ui.SURFACE;
            int chipFg = nearOver ? Ui.RED : dist <= 500 ? Ui.AMBER : Ui.TEXT;
            Ui.setChip(camChip, nearOver ? "請減速" : section ? "區間測速" : "測速照相", chipFg, nearOver ? 0x55E82127 : Ui.SURFACE_2);
            camBig.setText(distance(dist));
            camBig.setTextSize(44);
            camSub.setText(AppState.nextAddress);
            camCard.setBackground(Ui.rounded(this, bg, 20));
        }

        // 區間測速卡片
        if (running && AppState.sectionActive) {
            secCard.setVisibility(View.VISIBLE);
            int lim = AppState.sectionLimit, avg = AppState.sectionAvg;
            secAvg.setText("平均 " + avg + " km/h");
            secAvg.setTextColor(lim > 0 && avg > lim ? Ui.RED : Ui.TEXT);
            int len = AppState.sectionLength, done = AppState.sectionTraveled;
            StringBuilder s = new StringBuilder();
            if (lim > 0) s.append("速限 ").append(lim);
            if (len > 0) s.append(s.length() > 0 ? "　" : "").append("剩 ").append(km(Math.max(0, len - done))).append(" 公里");
            else s.append(s.length() > 0 ? "　" : "").append("已走 ").append(km(done)).append(" 公里");
            secSub.setText(s);
            secProgress.setVisibility(len > 0 ? View.VISIBLE : View.GONE);
            if (len > 0) secProgress.setProgress((int) Math.min(1000, done * 1000L / len));
            secProgress.setProgressTintList(ColorStateList.valueOf(lim > 0 && avg > lim ? Ui.RED : Ui.BLUE));
        } else secCard.setVisibility(View.GONE);

        startStop.setText(running ? "停止提醒" : "開始提醒");
        Ui.clickable(startStop, running ? Ui.RED : Ui.GREEN, 18, toggle);

        renderMusic();
        String last = AppState.lastSpoken;
        spoken.setText(last == null || last.isEmpty() ? "" : "最近播報：" + last);
    }

    // ---- 子母畫面：提醒中離開 App 時縮成小視窗，車速和前方測速浮在地圖或音樂 App 上 ----

    private boolean pipWanted() {
        return AppState.running && AlertSettings.pip(this) && getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
    }

    private PictureInPictureParams pipParams(boolean auto) {
        PictureInPictureParams.Builder b = new PictureInPictureParams.Builder().setAspectRatio(new Rational(3, 2));
        if (Build.VERSION.SDK_INT >= 31) b.setAutoEnterEnabled(auto).setSeamlessResizeEnabled(false);
        return b.build();
    }

    private Boolean lastAuto;

    /** Android 12 以上交給系統在離開時自動縮小，動畫比較順。 */
    private void updatePipParams(boolean running) {
        if (Build.VERSION.SDK_INT < 31) return;
        boolean auto = running && pipWanted();
        if (lastAuto != null && lastAuto == auto) return;
        lastAuto = auto;
        try { setPictureInPictureParams(pipParams(auto)); } catch (RuntimeException ignored) {}
    }

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Build.VERSION.SDK_INT >= 31 || inPip || !pipWanted()) return;
        try { enterPictureInPictureMode(pipParams(false)); } catch (RuntimeException ignored) {
            // 使用者在系統設定關掉本 App 的子母畫面時會失敗，就照一般方式到背景。
        }
    }

    @Override public void onPictureInPictureModeChanged(boolean pip, Configuration config) {
        super.onPictureInPictureModeChanged(pip, config);
        inPip = pip;
        if (pip) {
            if (voice.listening()) voice.cancel();
            if (pipView == null) buildPipView();
            setContentView(pipView);
        } else {
            boolean land = config.orientation == Configuration.ORIENTATION_LANDSCAPE;
            if (land != builtLand) { recreate(); return; }
            setContentView(content);
        }
        render();
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (inPip) return;
        boolean land = config.orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (land != builtLand) recreate();
    }

    private void buildPipView() {
        pipView = new LinearLayout(this);
        pipView.setOrientation(LinearLayout.VERTICAL);
        pipView.setGravity(Gravity.CENTER);
        pipView.setBackgroundColor(Ui.BG);
        int p = Ui.dp(this, 6);
        pipView.setPadding(p, p, p, p);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER);
        pipSpeed = Ui.text(this, "--", 40, Ui.TEXT, true);
        pipSign = new SpeedLimitSign(this);
        int s = Ui.dp(this, 40);
        LinearLayout.LayoutParams signLp = new LinearLayout.LayoutParams(s, s);
        signLp.leftMargin = Ui.dp(this, 8);
        top.addView(pipSpeed);
        top.addView(pipSign, signLp);
        pipCam = Ui.text(this, "", 14, Ui.TEXT, true);
        pipCam.setGravity(Gravity.CENTER);
        pipCam.setMaxLines(1);
        pipView.addView(top);
        pipView.addView(pipCam);
    }

    private void renderPip() {
        if (pipView == null) return;
        boolean running = AppState.running;
        int kmh = AppState.speedKmh, dist = AppState.nextDistance, limit = AppState.nextLimit;
        boolean nearOver = running && dist >= 0 && dist <= 300 && limit > 0 && kmh > limit;
        boolean secOver = running && AppState.sectionActive && AppState.sectionLimit > 0 && AppState.sectionAvg > AppState.sectionLimit;
        pipSpeed.setText(running && kmh >= 0 ? String.valueOf(kmh) : "--");
        pipSpeed.setTextColor(nearOver || secOver ? Ui.RED : Ui.TEXT);
        int signLimit = running && dist >= 0 ? limit : (running && AppState.sectionActive ? AppState.sectionLimit : 0);
        pipSign.setLimit(signLimit);
        pipSign.setVisibility(signLimit > 0 ? View.VISIBLE : View.GONE);
        String line;
        int bg;
        if (!running) { line = "未啟動"; bg = Ui.BG; }
        else if (nearOver) { line = "請減速　" + distance(dist); bg = Ui.RED_BG; }
        else if (dist >= 0) {
            line = (AppState.nextSection ? "區間 " : "測速 ") + distance(dist);
            bg = dist <= 500 ? Ui.AMBER_BG : Ui.BG;
        } else if (AppState.sectionActive) {
            line = "區間平均 " + AppState.sectionAvg;
            bg = secOver ? Ui.RED_BG : Ui.BG;
        } else { line = "前方沒有測速"; bg = Ui.BG; }
        pipCam.setText(line);
        pipCam.setTextColor(nearOver ? Ui.RED : dist >= 0 && dist <= 500 ? Ui.AMBER : Ui.MUTED);
        pipView.setBackgroundColor(bg);
    }

    private static String distance(int m) {
        if (m < 1000) return (Math.max(10, (m + 5) / 10 * 10)) + " 公尺";
        return km(m) + " 公里";
    }

    private static String km(int meters) {
        long t = Math.round(meters / 100.0);
        return (t / 10) + "." + (t % 10);
    }

    private String dataLine() {
        if (AppState.cameraCount > 0) return "測速資料 " + AppState.cameraCount + " 筆";
        String msg = AppState.dataMessage;
        return msg == null || msg.isEmpty() ? "第一次開始時會下載測速資料" : msg;
    }

    private void preloadCount() {
        CameraRepository repo = new CameraRepository(this);
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                AppState.cameraCount = repo.loadCached().size();
                AppState.dataUpdatedAt = repo.updatedAt();
            } catch (Exception e) {
                AppState.dataMessage = e.getMessage();
            }
            AppState.changed();
        });
    }

    private boolean ensurePermissions() {
        List<String> need = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.ACCESS_FINE_LOCATION);
            need.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        if (need.isEmpty()) return true;
        requestPermissions(need.toArray(new String[0]), REQ_PERMISSIONS);
        return false;
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == REQ_MIC) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                WakeWord.hold(true);
                voice.toggle();
            }
            else onVoiceStatus("需要麥克風權限才能聲控", false);
            return;
        }
        if (code != REQ_PERMISSIONS) return;
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
            SpeedCamService.start(this);
        else Toast.makeText(this, "需要「精確位置」權限才能提醒測速", Toast.LENGTH_LONG).show();
    }
}
