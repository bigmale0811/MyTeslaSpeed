package app.myteslaspeed.android;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;

import java.util.List;
import java.util.function.Consumer;

/** 問系統「選的那台車現在有沒有連著」（音樂或通話藍牙任一個連著就算）。 */
final class CarCheck {
    private CarCheck() {}

    @android.annotation.SuppressLint("MissingPermission")
    static void isCarConnected(Context context, Consumer<Boolean> result) {
        Context app = context.getApplicationContext();
        BluetoothManager bm = app.getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = bm == null ? null : bm.getAdapter();
        String car = CarSettings.address(app);
        try {
            if (adapter == null || !adapter.isEnabled() || car.isEmpty()) { result.accept(false); return; }
        } catch (SecurityException e) { result.accept(false); return; }
        int[] profiles = {BluetoothProfile.A2DP, BluetoothProfile.HEADSET};
        int[] left = {profiles.length};
        boolean[] found = {false};
        Runnable oneDone = () -> {
            synchronized (left) {
                if (--left[0] == 0) result.accept(found[0]);
            }
        };
        for (int p : profiles) {
            boolean asked = false;
            try {
                asked = adapter.getProfileProxy(app, new BluetoothProfile.ServiceListener() {
                    @Override public void onServiceConnected(int profile, BluetoothProfile proxy) {
                        try {
                            List<BluetoothDevice> list = proxy.getConnectedDevices();
                            for (BluetoothDevice d : list) if (car.equalsIgnoreCase(d.getAddress())) found[0] = true;
                        } catch (SecurityException ignored) {
                        } finally {
                            try { adapter.closeProfileProxy(profile, proxy); } catch (RuntimeException ignored) {}
                            oneDone.run();
                        }
                    }

                    @Override public void onServiceDisconnected(int profile) {}
                }, p);
            } catch (SecurityException ignored) {}
            if (!asked) oneDone.run();
        }
    }
}
