package app.myteslaspeed.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

import app.myteslaspeed.core.Trip;

/** 行程紀錄：每趟一行，點進去看經過每支測速時的車速和區間平均。 */
public class TripsActivity extends Activity {
    private final List<Trip> trips = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private TripStore store;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle("行程紀錄");
        store = new TripStore(this);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        ListView list = new ListView(this);
        TextView empty = new TextView(this);
        empty.setText("還沒有行程紀錄。開始提醒後開一趟車，停止時就會存下來。");
        empty.setPadding(pad, pad * 2, pad, pad);
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>());
        list.setAdapter(adapter);
        TextView header = new TextView(this);
        header.setText("行程紀錄");
        header.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 24);
        header.setPadding(pad, pad, pad, pad / 2);
        list.addHeaderView(header, null, false);
        list.setOnItemClickListener((p, v, pos, id) -> {
            int i = pos - list.getHeaderViewsCount();
            if (i >= 0 && i < trips.size()) showDetail(trips.get(i));
        });
        setContentView(list);
        ((android.view.ViewGroup) list.getParent()).addView(empty);
        list.setEmptyView(empty);
        load();
    }

    private void load() {
        Executors.newSingleThreadExecutor().execute(() -> {
            List<Trip> loaded = store.list();
            runOnUiThread(() -> {
                trips.clear();
                trips.addAll(loaded);
                adapter.clear();
                for (Trip t : trips) adapter.add(summary(t));
                adapter.notifyDataSetChanged();
            });
        });
    }

    private String summary(Trip t) {
        StringBuilder s = new StringBuilder();
        s.append(DateFormat.format("MM/dd HH:mm", t.startMillis)).append("–").append(DateFormat.format("HH:mm", t.endMillis()));
        s.append("　").append(km(t.meters())).append(" 公里，最高 ").append(t.maxKmh()).append(" km/h");
        s.append("\n經過測速 ").append(t.passes.size()).append(" 支");
        if (!t.sections.isEmpty()) s.append("、區間 ").append(t.sections.size()).append(" 段");
        int over = t.overCount();
        s.append(over > 0 ? "，超速 " + over + " 次" : "，沒有超速");
        return s.toString();
    }

    private void showDetail(Trip t) {
        StringBuilder s = new StringBuilder();
        s.append("里程 ").append(km(t.meters())).append(" 公里，行駛 ").append(t.movingMillis() / 60_000).append(" 分鐘\n");
        s.append("平均 ").append(t.avgMovingKmh()).append(" km/h，最高 ").append(t.maxKmh()).append(" km/h\n");
        if (!t.passes.isEmpty()) {
            s.append("\n經過的測速：\n");
            for (Trip.CameraPass p : t.passes) {
                s.append(DateFormat.format("HH:mm", p.timeMillis)).append("　");
                s.append(p.speedKmh).append(" km/h");
                if (p.limit > 0) s.append("（速限 ").append(p.limit).append("）");
                if (p.over()) s.append(" 超速");
                s.append("\n　").append(p.address).append("\n");
            }
        }
        if (!t.sections.isEmpty()) {
            s.append("\n區間測速：\n");
            for (Trip.SectionRun r : t.sections) {
                s.append(DateFormat.format("HH:mm", r.startMillis)).append("　平均 ").append(r.avgKmh).append(" km/h");
                if (r.limit > 0) s.append("（速限 ").append(r.limit).append("）");
                s.append("，").append(km(r.meters)).append(" 公里");
                if (r.over()) s.append(" 超速");
                s.append("\n　").append(r.address).append("\n");
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(DateFormat.format("yyyy/MM/dd HH:mm", t.startMillis))
                .setMessage(s.toString())
                .setPositiveButton("關閉", null)
                .setNegativeButton("刪除這趟", (d, w) -> new AlertDialog.Builder(this)
                        .setMessage("確定刪除這趟行程紀錄？")
                        .setPositiveButton("刪除", (d2, w2) -> { store.delete(t); load(); })
                        .setNegativeButton("取消", null)
                        .show())
                .show();
    }

    private static String km(double meters) {
        long t = Math.round(meters / 100.0);
        return (t / 10) + "." + (t % 10);
    }
}
