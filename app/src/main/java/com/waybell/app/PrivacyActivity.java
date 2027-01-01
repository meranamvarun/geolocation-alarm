package com.waybell.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Readable, offline privacy and license information for Waybell. */
public class PrivacyActivity extends Activity {
    private static final int INK = Color.rgb(29, 43, 39);
    private static final int MUTED = Color.rgb(93, 111, 102);
    private static final int GREEN = Color.rgb(31, 104, 81);
    private static final int BG = Color.rgb(247, 249, 246);

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow()
                .getDecorView()
                .setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                                | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        build();
    }

    private void build() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(22), dp(12), dp(22), dp(28));
        scroll.addView(page);
        scroll.setOnApplyWindowInsetsListener(
                (v, insets) -> {
                    int top, bottom;
                    if (Build.VERSION.SDK_INT >= 30) {
                        android.graphics.Insets bars =
                                insets.getInsets(WindowInsets.Type.systemBars());
                        top = bars.top;
                        bottom = bars.bottom;
                    } else {
                        top = insets.getSystemWindowInsetTop();
                        bottom = insets.getSystemWindowInsetBottom();
                    }
                    page.setPadding(dp(22), dp(12) + top, dp(22), dp(28) + bottom);
                    return insets;
                });

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        Button back = new Button(this);
        back.setText("‹  Back");
        back.setTextSize(14);
        back.setTextColor(GREEN);
        back.setAllCaps(false);
        back.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        back.setBackgroundColor(Color.TRANSPARENT);
        back.setContentDescription("Navigate back");
        back.setOnClickListener(v -> finish());
        toolbar.addView(back, new LinearLayout.LayoutParams(dp(92), dp(48)));
        TextView brand = label("WAYBELL", 12, MUTED, true);
        brand.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        toolbar.addView(brand, new LinearLayout.LayoutParams(0, dp(48), 1));
        page.addView(toolbar);

        TextView title = label("Privacy &\nlicense", 32, INK, true);
        title.setLineSpacing(dp(1), 1f);
        LinearLayout.LayoutParams tp = params(-1, -2);
        tp.topMargin = dp(18);
        page.addView(title, tp);
        TextView subtitle =
                label("Clear information about how Waybell handles your data.", 15, MUTED, false);
        subtitle.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams sp = params(-1, -2);
        sp.topMargin = dp(8);
        page.addView(subtitle, sp);

        addCard(page, "PRIVACY POLICY", read(R.raw.privacy_policy), true);
        TextView licenseTitle = label("Open-source license", 20, INK, true);
        LinearLayout.LayoutParams lp = params(-1, -2);
        lp.topMargin = dp(25);
        page.addView(licenseTitle, lp);
        TextView licenseIntro =
                label("Waybell is distributed under the MIT License.", 14, MUTED, false);
        LinearLayout.LayoutParams lip = params(-1, -2);
        lip.topMargin = dp(6);
        page.addView(licenseIntro, lip);
        addCard(page, "MIT LICENSE", read(R.raw.mit_license), false);
        setContentView(scroll);
    }

    private void addCard(LinearLayout page, String eyebrow, String source, boolean policy) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(17), dp(17), dp(17), dp(18));
        card.setBackground(shape(Color.WHITE, 20));
        LinearLayout.LayoutParams cp = params(-1, -2);
        cp.topMargin = dp(19);
        page.addView(card, cp);
        card.addView(label(eyebrow, 10, GREEN, true));
        String[] blocks = source.split("\\n\\s*\\n");
        boolean first = true;
        for (String block : blocks) {
            String value = block.trim();
            if (value.isEmpty()) continue;
            boolean heading = value.startsWith("## ");
            if (heading) value = value.substring(3).trim();
            TextView text = label(value, heading ? 16 : 14, heading ? INK : MUTED, heading);
            text.setTextIsSelectable(true);
            text.setLineSpacing(dp(4), 1f);
            LinearLayout.LayoutParams p = params(-1, -2);
            p.topMargin = dp(first ? 14 : (heading ? 19 : 10));
            card.addView(text, p);
            first = false;
        }
        if (policy) {
            Button contact = new Button(this);
            contact.setText("Email developer support  →");
            contact.setTextSize(13);
            contact.setTextColor(GREEN);
            contact.setAllCaps(false);
            contact.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            contact.setBackground(shape(Color.rgb(239, 246, 241), 13));
            contact.setContentDescription("Email Waybell developer support");
            contact.setOnClickListener(
                    v -> {
                        Intent intent =
                                new Intent(
                                        Intent.ACTION_SENDTO,
                                        Uri.parse(
                                                "mailto:varun.cse.nitap@gmail.com?subject=Waybell%20privacy%20request"));
                        try {
                            startActivity(intent);
                        } catch (android.content.ActivityNotFoundException unavailable) {
                            android.widget.Toast.makeText(
                                            this,
                                            "No email app available. Copy the address above.",
                                            android.widget.Toast.LENGTH_LONG)
                                    .show();
                        }
                    });
            LinearLayout.LayoutParams p = params(-1, dp(48));
            p.topMargin = dp(16);
            card.addView(contact, p);
            Button online = new Button(this);
            online.setText("View policy online");
            online.setAllCaps(false);
            online.setTextColor(GREEN);
            online.setBackgroundColor(Color.TRANSPARENT);
            online.setOnClickListener(
                    v -> {
                        try {
                            startActivity(
                                    new Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse(
                                                    "https://meranamvarun.github.io/geolocation-alarm/")));
                        } catch (android.content.ActivityNotFoundException unavailable) {
                            android.widget.Toast.makeText(
                                            this,
                                            "No browser available. The full policy is above.",
                                            android.widget.Toast.LENGTH_LONG)
                                    .show();
                        }
                    });
            card.addView(online, params(-1, -2));
        }
    }

    private String read(int id) {
        try (InputStream in = getResources().openRawResource(id);
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[2048];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "This information is temporarily unavailable.";
        }
    }

    private TextView label(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private LinearLayout.LayoutParams params(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
