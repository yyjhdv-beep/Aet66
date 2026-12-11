package io.aet66.android;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Insets;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

public final class MainActivity extends Activity {
    private static final int REQUEST_VPN = 1;
    private static final String PREFS = "aet66";
    private static final String STATUS_KEY = "status";

    private TextView statusView;
    private Button toggleButton;
    private Spinner protocolSpinner;
    private boolean active;

    private final BroadcastReceiver statusReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateStatus(intent.getStringExtra(AetherVpnService.EXTRA_STATUS));
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildLayout();
        updateStatus(getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(STATUS_KEY, "آماده اتصال"));
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(AetherVpnService.ACTION_STATUS);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(statusReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(statusReceiver, filter);
        }
        updateStatus(getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(STATUS_KEY, "آماده اتصال"));
    }

    @Override
    protected void onStop() {
        unregisterReceiver(statusReceiver);
        super.onStop();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_VPN) {
            if (resultCode == RESULT_OK) {
                startVpn();
            } else {
                updateStatus("اجازهٔ VPN داده نشد");
            }
        }
    }

    private void buildLayout() {
        int padding = (int) (24 * getResources().getDisplayMetrics().density);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER_HORIZONTAL);
        layout.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        layout.setPadding(padding, padding * 2, padding, padding);
        if (Build.VERSION.SDK_INT >= 35) {
            getWindow().setDecorFitsSystemWindows(false);
            layout.setOnApplyWindowInsetsListener((view, insets) -> {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
                view.setPadding(
                        padding + bars.left,
                        padding * 2 + bars.top,
                        padding + bars.right,
                        padding + bars.bottom);
                return insets;
            });
        }

        TextView title = new TextView(this);
        title.setText("Aet66");
        title.setTextSize(28);
        title.setGravity(Gravity.CENTER);
        layout.addView(title, matchWrap());

        TextView subtitle = new TextView(this);
        subtitle.setText("اتصال امن برای همهٔ برنامه‌های دستگاه");
        subtitle.setTextSize(16);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, padding / 2, 0, padding);
        layout.addView(subtitle, matchWrap());

        statusView = new TextView(this);
        statusView.setTextSize(16);
        statusView.setGravity(Gravity.CENTER);
        statusView.setPadding(0, padding, 0, padding);
        layout.addView(statusView, matchWrap());

        protocolSpinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item,
                new String[]{"MASQUE", "WireGuard"});
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        protocolSpinner.setAdapter(adapter);
        layout.addView(protocolSpinner, matchWrap());

        toggleButton = new Button(this);
        toggleButton.setOnClickListener(view -> {
            if (active) {
                stopVpn();
            } else {
                Intent prepare = VpnService.prepare(this);
                if (prepare == null) {
                    startVpn();
                } else {
                    startActivityForResult(prepare, REQUEST_VPN);
                }
            }
        });
        layout.addView(toggleButton, matchWrap());

        TextView note = new TextView(this);
        note.setText("برای جلوگیری از حلقهٔ اتصال، ترافیک خود Aet66 از VPN عبور نمی‌کند.");
        note.setTextSize(12);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, padding, 0, 0);
        layout.addView(note, matchWrap());

        setContentView(layout);
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private void startVpn() {
        String protocol = protocolSpinner.getSelectedItemPosition() == 1 ? "wg" : "masque";
        Intent intent = new Intent(this, AetherVpnService.class)
                .setAction(AetherVpnService.ACTION_START)
                .putExtra(AetherVpnService.EXTRA_PROTOCOL, protocol);
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
        updateStatus("در حال اتصال...");
    }

    private void stopVpn() {
        Intent intent = new Intent(this, AetherVpnService.class)
                .setAction(AetherVpnService.ACTION_STOP);
        startService(intent);
        updateStatus("در حال قطع اتصال...");
    }

    private void updateStatus(String status) {
        if (status == null || status.isEmpty()) {
            status = "آماده اتصال";
        }
        active = status.equals("متصل") || status.equals("در حال اتصال...");
        if (statusView != null) {
            statusView.setText(status);
        }
        if (toggleButton != null) {
            toggleButton.setText(active ? "قطع اتصال" : "اتصال");
        }
    }
}
