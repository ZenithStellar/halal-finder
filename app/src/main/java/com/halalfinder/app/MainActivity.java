package com.halalfinder.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;

import java.util.List;

public class MainActivity extends AppCompatActivity {

    private ListView listHistory;
    private TextView tvEmpty;
    private EditText etBarcode;
    private HistoryAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        listHistory = findViewById(R.id.listHistory);
        tvEmpty = findViewById(R.id.tvEmpty);
        etBarcode = findViewById(R.id.etBarcode);
        Button btnScan = findViewById(R.id.btnScan);
        Button btnCheck = findViewById(R.id.btnCheck);

        btnScan.setOnClickListener(v -> launchScanner());
        btnCheck.setOnClickListener(v -> checkManual());

        adapter = new HistoryAdapter();
        listHistory.setAdapter(adapter);
        listHistory.setOnItemClickListener((parent, view, position, id) -> {
            HistoryStore.Entry e = adapter.getItem(position);
            openResult(e.code);
        });

        Button btnUpdate = findViewById(R.id.btnUpdate);
        btnUpdate.setOnClickListener(v -> checkForUpdates());

        Updater.silentCheck(this);
    }

    private void checkForUpdates() {
        Toast.makeText(this, R.string.checking_updates, Toast.LENGTH_SHORT).show();
        Updater.checkInfo(this, (remoteCode, remoteName, notes, error) -> runOnUiThread(() -> {
            if (error || remoteCode <= 0) {
                Toast.makeText(this, R.string.error_network, Toast.LENGTH_LONG).show();
            } else if (remoteCode > Updater.installedCode(this)) {
                Updater.showUpdateDialog(this, remoteCode, remoteName, notes);
            } else {
                Toast.makeText(this, getString(R.string.up_to_date, "v" + Updater.installedName(this)),
                        Toast.LENGTH_LONG).show();
            }
        }));
    }

    private void launchScanner() {
        IntentIntegrator integrator = new IntentIntegrator(this);
        integrator.setDesiredBarcodeFormats(IntentIntegrator.PRODUCT_CODE_TYPES);
        integrator.setPrompt(getString(R.string.scan_prompt));
        integrator.setBeepEnabled(false);
        integrator.setOrientationLocked(true);
        integrator.initiateScan();
    }

    private void checkManual() {
        String code = etBarcode.getText().toString().trim();
        if (code.length() < 8 || code.length() > 14) {
            Toast.makeText(this, R.string.invalid_barcode, Toast.LENGTH_SHORT).show();
            return;
        }
        openResult(code);
    }

    private void openResult(String code) {
        Intent i = new Intent(this, ResultActivity.class);
        i.putExtra("code", code);
        startActivity(i);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        IntentResult result = IntentIntegrator.parseActivityResult(requestCode, resultCode, data);
        if (result != null && result.getContents() != null) {
            openResult(result.getContents().replaceAll("\\D", ""));
        } else {
            super.onActivityResult(requestCode, resultCode, data);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshHistory();
    }

    private void refreshHistory() {
        List<HistoryStore.Entry> items = HistoryStore.list(this);
        adapter.setItems(items);
        tvEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        listHistory.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private static int statusIcon(String status) {
        switch (status) {
            case "halal": return R.drawable.ic_status_ok;
            case "haram": return R.drawable.ic_status_no;
            case "doubtful": return R.drawable.ic_status_q;
            default: return R.drawable.ic_status_unknown;
        }
    }

    private static int statusColor(String status) {
        switch (status) {
            case "halal": return R.color.halal_text;
            case "haram": return R.color.haram_text;
            case "doubtful": return R.color.doubtful_text;
            default: return R.color.unknown_text;
        }
    }

    private class HistoryAdapter extends BaseAdapter {
        private List<HistoryStore.Entry> items = HistoryStore.list(MainActivity.this);

        void setItems(List<HistoryStore.Entry> items) {
            this.items = items;
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public HistoryStore.Entry getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View row = convertView;
            if (row == null) {
                row = LayoutInflater.from(MainActivity.this)
                        .inflate(R.layout.item_history, parent, false);
            }
            HistoryStore.Entry e = getItem(position);
            TextView name = row.findViewById(R.id.tvName);
            TextView code = row.findViewById(R.id.tvBarcode);
            ImageView icon = row.findViewById(R.id.ivStatusIcon);
            name.setText(e.name);
            code.setText(e.code);
            icon.setImageResource(statusIcon(e.status));
            return row;
        }
    }
}
