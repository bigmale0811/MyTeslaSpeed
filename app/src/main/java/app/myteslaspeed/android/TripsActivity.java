package app.myteslaspeed.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.concurrent.Executors;

import app.myteslaspeed.core.Trip;

/** 行程紀錄：每趟一張卡片，點進去看經過每支測速時的車速和區間平均。 */
public class TripsActivity extends Activity {
    private static final int DIALOG_THEME = android.R.style.Theme_Material_Dialog_Alert;
    private TripStore store;
    private LinearLayout list;
    private TextView summary;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = new TripStore(this);
        int pad = Ui.dp(this, 16);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(pad, pad, pad, pad * 2);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.text(this, "‹ 返回", 16, Ui.TEXT, true);
        back.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        Ui.clickable(back, Ui.SURFACE_2, 14, v -> finish());
        TextView title = Ui.text(this, "行程紀錄", 22, Ui.TEXT, true);
        title.setPadding(Ui.dp(this, 14), 0, 0, 0);
        header.addView(back);
        header.addView(title);
        col.addView(header);

        summary = Ui.text(this, "", 14, Ui.MUTED, false);
        summary.setPadding(Ui.dp(this, 4), Ui.dp(this, 16), 0, 0);
        col.addView(summary);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list, Ui.fullWidth(this, 4));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(col);
        setContentView(scroll);
        Ui.setup(this, scroll);
        load();
    }

    private void load() {
        Executors.newSingleThreadExecutor().execute(() -> {
            List<Trip> loaded = store.list();
            runOnUiThread(() -> show(loaded));
        });
    }

    private void show(List<Trip> trips) {
        list.removeAllViews();
        if (trips.isEmpty()) {
            summary.setText("");
            LinearLayout empty = Ui.card(this);
            TextView t = Ui.text(this, "還沒有行程紀錄", 18, Ui.TEXT, true);
            TextView s = Ui.text(this, "開始提醒後開一趟車，停止時就會自動存下來。", 15, Ui.MUTED, false);
            s.setPadding(0, Ui.dp(this, 8), 0, 0);
            empty.addView(t);
            empty.addView(s);
            list.addView(empty, Ui.fullWidth(this, 12));
            return;
        }
        double total = 0;
        for (Trip t : trips) total += t.meters();
        summary.setText(trips.size() + " 趟，共 " + km(total) + " 公里");
        for (Trip t : trips) list.addView(row(t), Ui.fullWidth(this, 12));
    }

    private View row(Trip t) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);
        card.setPadding(p, p, p, p);
        Ui.clickable(card, Ui.SURFACE, 20, v -> showDetail(t));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView when = Ui.text(this, DateFormat.format("M/d  HH:mm", t.startMillis) + " – " + DateFormat.format("HH:mm", t.endMillis()), 15, Ui.MUTED, true);
        top.addView(when, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        int over = t.overCount();
        top.addView(over > 0 ? Ui.chip(this, "超速 " + over + " 次", Ui.RED, Ui.RED_BG) : Ui.chip(this, "無超速", Ui.GREEN, Ui.GREEN_BG));
        card.addView(top);

        LinearLayout mid = new LinearLayout(this);
        mid.setGravity(Gravity.BOTTOM);
        mid.setPadding(0, Ui.dp(this, 10), 0, 0);
        mid.addView(Ui.text(this, km(t.meters()), 34, Ui.TEXT, true));
        TextView unit = Ui.text(this, " 公里", 15, Ui.MUTED, true);
        unit.setPadding(0, 0, 0, Ui.dp(this, 6));
        mid.addView(unit);
        card.addView(mid);

        StringBuilder s = new StringBuilder();
        s.append("最高 ").append(t.maxKmh()).append(" km/h　平均 ").append(t.avgMovingKmh());
        s.append("　測速 ").append(t.passes.size()).append(" 支");
        if (!t.sections.isEmpty()) s.append("　區間 ").append(t.sections.size()).append(" 段");
        TextView info = Ui.text(this, s, 14, Ui.MUTED, false);
        info.setPadding(0, Ui.dp(this, 4), 0, 0);
        card.addView(info);
        return card;
    }

    private void showDetail(Trip t) {
        int pad = Ui.dp(this, 20);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, Ui.dp(this, 8), pad, Ui.dp(this, 8));
        box.addView(Ui.text(this, km(t.meters()) + " 公里　行駛 " + t.movingMillis() / 60_000 + " 分鐘", 16, Ui.TEXT, true));
        TextView sp = Ui.text(this, "平均 " + t.avgMovingKmh() + " km/h，最高 " + t.maxKmh() + " km/h", 14, Ui.MUTED, false);
        sp.setPadding(0, Ui.dp(this, 4), 0, 0);
        box.addView(sp);

        if (!t.passes.isEmpty()) {
            box.addView(Ui.sectionTitle(this, "經過的測速"));
            for (Trip.CameraPass c : t.passes)
                box.addView(item(DateFormat.format("HH:mm", c.timeMillis) + "　" + c.speedKmh + " km/h"
                        + (c.limit > 0 ? "（速限 " + c.limit + "）" : ""), c.address, c.over()));
        }
        if (!t.sections.isEmpty()) {
            box.addView(Ui.sectionTitle(this, "區間測速"));
            for (Trip.SectionRun r : t.sections)
                box.addView(item(DateFormat.format("HH:mm", r.startMillis) + "　平均 " + r.avgKmh + " km/h"
                        + (r.limit > 0 ? "（速限 " + r.limit + "）" : "") + "，" + km(r.meters) + " 公里", r.address, r.over()));
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(box);

        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle(DateFormat.format("yyyy/MM/dd HH:mm", t.startMillis))
                .setView(sv)
                .setPositiveButton("關閉", null)
                .setNegativeButton("刪除這趟", (d, w) -> new AlertDialog.Builder(this, DIALOG_THEME)
                        .setMessage("確定刪除這趟行程紀錄？")
                        .setPositiveButton("刪除", (d2, w2) -> { store.delete(t); load(); })
                        .setNegativeButton("取消", null)
                        .show())
                .show();
    }

    private View item(String main, String address, boolean over) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));
        l.addView(Ui.text(this, over ? main + "　超速" : main, 15, over ? Ui.RED : Ui.TEXT, true));
        l.addView(Ui.text(this, address, 13, Ui.MUTED, false));
        return l;
    }

    private static String km(double meters) {
        long t = Math.round(meters / 100.0);
        return (t / 10) + "." + (t % 10);
    }
}
