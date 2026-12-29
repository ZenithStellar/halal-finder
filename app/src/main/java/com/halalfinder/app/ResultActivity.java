package com.halalfinder.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

public class ResultActivity extends AppCompatActivity {

    private String code;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_result);

        code = getIntent().getStringExtra("code");
        if (code == null || code.isEmpty()) {
            finish();
            return;
        }

        Button btnAgain = findViewById(R.id.btnScanAgain);
        btnAgain.setOnClickListener(v -> finish());

        findViewById(R.id.btnAddProduct).setOnClickListener(v -> openUrl(
                "https://world.openfoodfacts.org/cgi/product.pl?type=edit&code=" + code));
        findViewById(R.id.btnJakim).setOnClickListener(v ->
                openUrl("https://www.halal.gov.my/"));

        showLoading();
        HalalApi.check(code, result -> runOnUiThread(() -> render(result)));
    }

    private void openUrl(String url) {
        try {
            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(url)));
        } catch (Exception ignored) {
        }
    }

    private void showLoading() {
        TextView status = findViewById(R.id.tvStatus);
        TextView summary = findViewById(R.id.tvSummary);
        status.setText(R.string.loading);
        status.setTextColor(getColor(R.color.unknown_text));
        summary.setText("");
        findViewById(R.id.cardStatus).setBackgroundResource(R.drawable.bg_status_unknown);
    }

    private void render(HalalApi.Result r) {
        HistoryStore.add(this, code, r.name, r.found ? r.status : "unknown");

        LinearLayout cardStatus = findViewById(R.id.cardStatus);
        TextView tvStatus = findViewById(R.id.tvStatus);
        TextView tvSummary = findViewById(R.id.tvSummary);
        TextView tvCertified = findViewById(R.id.tvCertified);
        ImageView ivIcon = findViewById(R.id.ivStatusIcon);

        int bgRes, colorRes, iconRes;
        String word;
        if (!r.found) {
            bgRes = R.drawable.bg_status_unknown;
            colorRes = R.color.unknown_text;
            iconRes = R.drawable.ic_status_unknown;
            word = "NOT FOUND";
            tvSummary.setText(R.string.not_found_hint);
        } else {
            switch (r.status) {
                case "halal":
                    bgRes = R.drawable.bg_status_halal;
                    colorRes = R.color.halal_text;
                    iconRes = R.drawable.ic_status_ok;
                    word = "HALAL";
                    break;
                case "haram":
                    bgRes = R.drawable.bg_status_haram;
                    colorRes = R.color.haram_text;
                    iconRes = R.drawable.ic_status_no;
                    word = "HARAM";
                    break;
                case "doubtful":
                    bgRes = R.drawable.bg_status_doubtful;
                    colorRes = R.color.doubtful_text;
                    iconRes = R.drawable.ic_status_q;
                    word = "DOUBTFUL";
                    break;
                default:
                    bgRes = R.drawable.bg_status_unknown;
                    colorRes = R.color.unknown_text;
                    iconRes = R.drawable.ic_status_unknown;
                    word = "NO STATUS";
                    break;
            }
            tvSummary.setText(HalalApi.summaryFor(r));
        }
        cardStatus.setBackgroundResource(bgRes);
        tvStatus.setText(word);
        tvStatus.setTextColor(getColor(colorRes));
        ivIcon.setImageResource(iconRes);
        // repaint the summary + certified line in the status colour family
        tvSummary.setTextColor(getColor(R.color.text_secondary));

        // Not-found / no-verdict actions
        android.view.View boxActions = findViewById(R.id.boxActions);
        android.widget.TextView tvMyNote = findViewById(R.id.tvMyNote);
        if (!r.found) {
            boxActions.setVisibility(View.VISIBLE);
            boolean isMy = code.startsWith("955");
            tvMyNote.setVisibility(isMy ? View.VISIBLE : View.GONE);
            if (isMy) tvMyNote.setText(R.string.my_note);
        } else {
            boxActions.setVisibility(View.GONE);
            tvMyNote.setVisibility(View.GONE);
        }

        if (r.found && r.certified) {
            tvCertified.setVisibility(View.VISIBLE);
            tvCertified.setText(R.string.certified);
            tvCertified.setTextColor(getColor(colorRes));
        } else {
            tvCertified.setVisibility(View.GONE);
        }

        // Findings list
        LinearLayout boxReasons = findViewById(R.id.boxReasons);
        TextView lblReasons = findViewById(R.id.lblReasons);
        boxReasons.removeAllViews();
        boolean hasFindings = !r.findings.isEmpty();
        lblReasons.setVisibility(hasFindings ? View.VISIBLE : View.GONE);
        boxReasons.setVisibility(hasFindings ? View.VISIBLE : View.GONE);
        if (hasFindings) {
            for (String f : r.findings) {
                TextView row = new TextView(this);
                row.setText("\u2022  " + f);
                row.setTextSize(14);
                row.setTextColor(getColor(R.color.text_secondary));
                row.setPadding(dp(14), dp(8), dp(14), dp(8));
                row.setBackgroundResource(R.drawable.bg_card);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.topMargin = dp(6);
                boxReasons.addView(row, lp);
            }
        }

        // Product card
        TextView tvName = findViewById(R.id.tvName);
        TextView tvBrand = findViewById(R.id.tvBrand);
        TextView tvQuantity = findViewById(R.id.tvQuantity);
        TextView tvBarcode = findViewById(R.id.tvBarcode);
        findViewById(R.id.cardProduct).setVisibility(r.found ? View.VISIBLE : View.GONE);
        if (r.found) {
            tvName.setText(r.name == null || r.name.isEmpty() ? "Barcode " + code : r.name);
            tvBrand.setText(r.brand == null || r.brand.isEmpty() ? "" : r.brand);
            tvBrand.setVisibility(r.brand == null || r.brand.isEmpty() ? View.GONE : View.VISIBLE);
            tvQuantity.setText(r.quantity == null || r.quantity.isEmpty() ? "" : r.quantity);
            tvQuantity.setVisibility(r.quantity == null || r.quantity.isEmpty() ? View.GONE : View.VISIBLE);
            tvBarcode.setText("Barcode " + code);
        }

        // Ingredients
        TextView lblIng = findViewById(R.id.lblIngredients);
        TextView tvIng = findViewById(R.id.tvIngredients);
        boolean hasIng = r.found && r.ingredients != null && !r.ingredients.isEmpty();
        lblIng.setVisibility(hasIng ? View.VISIBLE : View.GONE);
        tvIng.setVisibility(hasIng ? View.VISIBLE : View.GONE);
        if (hasIng) tvIng.setText(r.ingredients);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
