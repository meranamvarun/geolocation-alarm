package com.waybell.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Address;
import android.location.Geocoder;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Waybell's compact, native destination alarm screen. */
public class MainActivity extends Activity {
    private static final int REQ_LOCATION = 41;
    private static final int REQ_TONE = 42;
    private static final int REQ_AUDIO = 43;
    private static final int REQ_NOTIFICATIONS = 44;
    private static final int INK = Color.rgb(29, 43, 39);
    private static final int MUTED = Color.rgb(113, 128, 121);
    private static final int GREEN = Color.rgb(31, 104, 81);
    private static final int PALE = Color.rgb(239, 246, 241);

    private final ExecutorService searchThread = Executors.newSingleThreadExecutor();
    private final Handler searchHandler = new Handler(Looper.getMainLooper());
    private EditText placeInput, latInput, lonInput;
    private TextView selectedPlace, distanceText, soundText, stateTitle, stateDetail;
    private Button armButton;
    private LinearLayout content;
    private final List<View> setupViews = new ArrayList<>();
    private TextView headline, intro, live;
    private boolean active;
    private volatile int searchVersion;
    private int radius = 1000;
    private String sound = "";
    private String soundName = "Default alarm";
    private double chosenLat, chosenLon;
    private String chosenLabel = "";
    private boolean hasDestination = false;
    private final int[] presets = {250, 500, 1000, 2000, 5000};
    private LinearLayout presetRow;
    private LinearLayout suggestionBox;
    private Runnable pendingSearch;

    private boolean settingSuggestion;
    private boolean armInProgress;
    private boolean waitingForPermission;
    private boolean awaitingSettings;
    private boolean notificationRequestHandled;

    private final Runnable refreshTask = this::refreshTrip;

    @Override
    public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().setStatusBarColor(Color.rgb(247, 249, 246));
        getWindow().setNavigationBarColor(Color.rgb(247, 249, 246));
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        getWindow()
                .getDecorView()
                .setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                                | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        if (!AlarmService.isRunning()) TripStore.clear(this);
        buildScreen();
        if (saved != null) {
            radius = saved.getInt("radius", 1000);
            notificationRequestHandled = saved.getBoolean("notificationRequestHandled", false);
            sound = saved.getString("sound", "");
            soundName = saved.getString("name", "Default alarm");
            soundText.setText(soundName);
            buildPresets();
            distanceText.setText(radiusLabel(radius) + " from destination");
            if (saved.containsKey("lat"))
                setDestination(
                        saved.getDouble("lat"), saved.getDouble("lon"), saved.getString("label"));
        } else readIncomingLocation(getIntent());
        refreshTrip();
        if (saved != null && saved.getBoolean("armInProgress", false)) {
            armInProgress = true;
            awaitingSettings = saved.getBoolean("awaitingSettings");
            waitingForPermission = saved.getBoolean("waitingForPermission");
            if (!waitingForPermission && !awaitingSettings) continueArmFlow();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("radius", radius);
        out.putString("sound", sound);
        out.putString("name", soundName);
        out.putBoolean("armInProgress", armInProgress);
        out.putBoolean("awaitingSettings", awaitingSettings);
        out.putBoolean("waitingForPermission", waitingForPermission);
        out.putBoolean("notificationRequestHandled", notificationRequestHandled);
        if (hasDestination) {
            out.putDouble("lat", chosenLat);
            out.putDouble("lon", chosenLon);
            out.putString("label", chosenLabel);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        readIncomingLocation(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        TripStore.observer = refreshTask;
        refreshTrip();
        releaseUnusedSounds();
        if (awaitingSettings) {
            awaitingSettings = false;
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED) continueArmFlow();
            else armInProgress = false;
        }
    }

    @Override
    protected void onPause() {
        if (TripStore.observer == refreshTask) TripStore.observer = null;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        searchVersion++;
        searchHandler.removeCallbacksAndMessages(null);
        searchThread.shutdownNow();
        super.onDestroy();
    }

    private void buildScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(247, 249, 246));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(16), dp(22), dp(28));
        scroll.addView(root);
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
                    root.setPadding(dp(22), dp(16) + top, dp(22), dp(28) + bottom);
                    return insets;
                });

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView mark = text("W", 17, Color.WHITE, true);
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(shape(GREEN, 14));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(dp(38), dp(38));
        top.addView(mark, mp);
        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);
        brand.setPadding(dp(11), 0, 0, 0);
        brand.addView(text("WAYBELL", 13, INK, true));
        brand.addView(text("Your stop, right on time", 12, MUTED, false));
        top.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        TextView privacy = text("Privacy", 12, GREEN, true);
        privacy.setPadding(dp(8), dp(10), dp(8), dp(10));
        privacy.setClickable(true);
        privacy.setMinHeight(dp(48));
        privacy.setGravity(Gravity.CENTER);
        privacy.setFocusable(true);
        privacy.setOnClickListener(v -> startActivity(new Intent(this, PrivacyActivity.class)));
        top.addView(privacy);
        live = text("ONE TRIP", 10, GREEN, true);
        live.setPadding(dp(10), dp(8), dp(10), dp(8));
        live.setBackground(shape(PALE, 20));
        top.addView(live);
        root.addView(top);

        content = root;
        headline = text("Wake up\nwhere you want.", 31, INK, true);
        headline.setLineSpacing(dp(1), 1f);
        LinearLayout.LayoutParams hp = params(-1, -2);
        hp.topMargin = dp(28);
        root.addView(headline, hp);
        intro =
                text(
                        "Choose how far before your stop to ring. Distance is measured in a"
                                + " straight line.",
                        14,
                        MUTED,
                        false);
        intro.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams ip = params(-1, -2);
        ip.topMargin = dp(8);
        root.addView(intro, ip);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(17), dp(17), dp(17), dp(18));
        card.setBackground(shape(Color.WHITE, 23));
        LinearLayout.LayoutParams cp = params(-1, -2);
        cp.topMargin = dp(24);
        addSetupView(root, card, cp);
        sectionLabel(card, "DESTINATION");
        LinearLayout searchLine = new LinearLayout(this);
        searchLine.setGravity(Gravity.CENTER_VERTICAL);
        placeInput = edit("Search a place or address", false);
        placeInput.setSingleLine(true);
        placeInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        placeInput.setOnEditorActionListener(
                (v, a, e) -> {
                    if (a == EditorInfo.IME_ACTION_SEARCH) {
                        searchPlace();
                        return true;
                    }
                    return false;
                });
        searchLine.addView(placeInput, new LinearLayout.LayoutParams(0, dp(50), 1));
        Button search = smallButton("Find");
        search.setOnClickListener(v -> searchPlace());
        searchLine.addView(search, params(dp(68), dp(42)));
        LinearLayout.LayoutParams slp = params(-1, -2);
        slp.topMargin = dp(10);
        card.addView(searchLine, slp);
        TextView searchNotice =
                text(
                        "Android's place search may process typed queries online, including partial"
                            + " queries. You can enter coordinates instead.",
                        11,
                        MUTED,
                        false);
        searchNotice.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams snp = params(-1, -2);
        snp.topMargin = dp(6);
        card.addView(searchNotice, snp);
        suggestionBox = new LinearLayout(this);
        suggestionBox.setOrientation(LinearLayout.VERTICAL);
        card.addView(suggestionBox, params(-1, -2));
        placeInput.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    @Override
                    public void afterTextChanged(Editable s) {
                        if (settingSuggestion || active) return;
                        hasDestination = false;
                        latInput.setText("");
                        lonInput.setText("");
                        selectedPlace.setText("No destination selected");
                        refreshTrip();
                        scheduleSearch(false);
                    }
                });
        TextView or = text("OR SET COORDINATES", 10, MUTED, true);
        LinearLayout.LayoutParams op = params(-1, -2);
        op.topMargin = dp(17);
        card.addView(or, op);
        LinearLayout coords = new LinearLayout(this);
        coords.setOrientation(LinearLayout.HORIZONTAL);
        latInput = edit("Latitude", true);
        lonInput = edit("Longitude", true);
        latInput.setInputType(8194 | 4096);
        lonInput.setInputType(8194 | 4096);
        LinearLayout.LayoutParams coordp = new LinearLayout.LayoutParams(0, dp(48), 1);
        coordp.rightMargin = dp(7);
        coords.addView(latInput, coordp);
        LinearLayout.LayoutParams coordp2 = new LinearLayout.LayoutParams(0, dp(48), 1);
        coordp2.leftMargin = dp(7);
        coords.addView(lonInput, coordp2);
        LinearLayout.LayoutParams ccp = params(-1, -2);
        ccp.topMargin = dp(9);
        card.addView(coords, ccp);
        Button useCoords = smallButton("Use coordinates");
        useCoords.setOnClickListener(v -> applyCoordinates());
        LinearLayout.LayoutParams ucp = params(-1, dp(44));
        ucp.topMargin = dp(9);
        card.addView(useCoords, ucp);
        selectedPlace = text("No destination selected", 12, MUTED, false);
        LinearLayout.LayoutParams spp = params(-1, -2);
        spp.topMargin = dp(11);
        card.addView(selectedPlace, spp);
        Button share = linkButton("↗  Check destination on map");
        share.setOnClickListener(v -> openMap());
        LinearLayout.LayoutParams sh = params(-1, dp(40));
        sh.topMargin = dp(2);
        card.addView(share, sh);

        TextView radiusHead = text("RING WHEN WITHIN", 11, INK, true);
        LinearLayout.LayoutParams rh = params(-1, -2);
        rh.topMargin = dp(21);
        addSetupView(root, radiusHead, rh);
        presetRow = new LinearLayout(this);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams pr = params(-1, dp(43));
        pr.topMargin = dp(10);
        addSetupView(root, presetRow, pr);
        buildPresets();
        distanceText = text("1 km from destination", 12, MUTED, false);
        LinearLayout.LayoutParams dt = params(-1, -2);
        dt.topMargin = dp(6);
        addSetupView(root, distanceText, dt);
        Button customRadius = linkButton("＋  Set a custom radius");
        customRadius.setOnClickListener(v -> chooseRadius());
        LinearLayout.LayoutParams crp = params(-1, dp(38));
        addSetupView(root, customRadius, crp);

        LinearLayout soundCard = new LinearLayout(this);
        soundCard.setGravity(Gravity.CENTER_VERTICAL);
        soundCard.setPadding(dp(15), dp(12), dp(13), dp(12));
        soundCard.setBackground(shape(Color.WHITE, 18));
        LinearLayout.LayoutParams scp = params(-1, -2);
        scp.topMargin = dp(19);
        addSetupView(root, soundCard, scp);
        TextView soundIcon = text("♫", 22, GREEN, true);
        soundCard.addView(soundIcon, params(dp(34), -2));
        LinearLayout snd = new LinearLayout(this);
        snd.setOrientation(LinearLayout.VERTICAL);
        snd.setPadding(dp(8), 0, 0, 0);
        snd.addView(text("ALARM SOUND", 10, MUTED, true));
        soundText = text(soundName, 14, INK, true);
        LinearLayout.LayoutParams stp = params(-1, -2);
        stp.topMargin = dp(3);
        snd.addView(soundText, stp);
        soundCard.addView(snd, new LinearLayout.LayoutParams(0, -2, 1));
        Button pick = smallButton("Change");
        pick.setOnClickListener(v -> chooseSound());
        soundCard.addView(pick, params(dp(76), dp(38)));

        LinearLayout state = new LinearLayout(this);
        state.setOrientation(LinearLayout.VERTICAL);
        state.setPadding(dp(16), dp(13), dp(16), dp(13));
        state.setBackground(shape(PALE, 17));
        LinearLayout.LayoutParams st = params(-1, -2);
        st.topMargin = dp(16);
        root.addView(state, st);
        stateTitle = text("Ready when you are", 14, GREEN, true);
        state.addView(stateTitle);
        stateDetail = text("Choose your destination to set an arrival alarm.", 12, MUTED, false);
        LinearLayout.LayoutParams sd = params(-1, -2);
        sd.topMargin = dp(4);
        state.addView(stateDetail, sd);
        armButton = new Button(this);
        armButton.setText("Set destination alarm  →");
        armButton.setTextColor(Color.WHITE);
        armButton.setTextSize(15);
        armButton.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        armButton.setAllCaps(false);
        armButton.setBackground(shape(GREEN, 17));
        armButton.setOnClickListener(v -> toggleAlarm());
        LinearLayout.LayoutParams ab = params(-1, dp(56));
        ab.topMargin = dp(13);
        root.addView(armButton, ab);
        TextView footer =
                text(
                        "GPS gaps, tunnels and power restrictions can delay an alarm. Check your"
                            + " alarm volume before travelling.",
                        11,
                        MUTED,
                        false);
        footer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams fp = params(-1, -2);
        fp.topMargin = dp(13);
        addSetupView(root, footer, fp);
        setContentView(scroll);
    }

    private void addSetupView(LinearLayout parent, View view, LinearLayout.LayoutParams params) {
        setupViews.add(view);
        parent.addView(view, params);
    }

    private void buildPresets() {
        presetRow.removeAllViews();
        String[] labels = {"250 m", "500 m", "1 km", "2 km", "5 km"};
        for (int i = 0; i < presets.length; i++) {
            final int value = presets[i];
            Button b = new Button(this);
            b.setText(labels[i]);
            b.setTextSize(11);
            b.setAllCaps(false);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setPadding(0, 0, 0, 0);
            boolean selected = radius == value;
            b.setTextColor(selected ? Color.WHITE : INK);
            b.setBackground(shape(selected ? GREEN : Color.WHITE, 12));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, dp(40), 1);
            if (i > 0) bp.leftMargin = dp(5);
            presetRow.addView(b, bp);
            b.setOnClickListener(
                    v -> {
                        radius = value;
                        buildPresets();
                        distanceText.setText(radiusLabel(radius) + " from destination");
                    });
        }
    }

    private void searchPlace() {
        hideKeyboard();
        scheduleSearch(true);
    }

    private void cancelSuggestions() {
        searchVersion++;
        if (pendingSearch != null) searchHandler.removeCallbacks(pendingSearch);
        suggestionBox.removeAllViews();
    }

    private void scheduleSearch(boolean immediate) {
        cancelSuggestions();
        String query = placeInput.getText().toString().trim();
        if (query.isEmpty() || (!immediate && query.length() < 2)) {
            if (immediate) placeInput.setError("Enter a place or address");
            return;
        }
        int version = searchVersion;
        pendingSearch =
                () -> {
                    if (version != searchVersion || active) return;
                    suggestionBox.addView(text("Searching…", 13, MUTED, false));
                    searchThread.execute(
                            () -> {
                                if (version != searchVersion) return;
                                try {
                                    if (!Geocoder.isPresent()) throw new IOException();
                                    List<Address> matches =
                                            new Geocoder(
                                                            getApplicationContext(),
                                                            Locale.getDefault())
                                                    .getFromLocationName(query, 5);
                                    runOnUiThread(() -> showSuggestions(version, matches, false));
                                } catch (IOException | RuntimeException e) {
                                    runOnUiThread(() -> showSuggestions(version, null, true));
                                }
                            });
                };
        searchHandler.postDelayed(pendingSearch, immediate ? 0 : 300);
    }

    private void showSuggestions(int version, List<Address> results, boolean unavailable) {
        if (version != searchVersion || active || isDestroyed() || isFinishing()) return;
        suggestionBox.removeAllViews();
        java.util.Set<String> seen = new java.util.HashSet<>();
        if (results != null)
            for (Address a : results) {
                if (a == null || !a.hasLatitude() || !a.hasLongitude()) continue;
                String address = a.getAddressLine(0);
                if (address == null || address.trim().isEmpty()) address = a.getFeatureName();
                if (address == null || address.trim().isEmpty() || !seen.add(address)) continue;
                String label = address;
                TextView row = text(label, 14, INK, false);
                row.setMinHeight(dp(52));
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12), dp(10), dp(12), dp(10));
                row.setBackground(shape(PALE, 10));
                row.setFocusable(true);
                row.setOnClickListener(
                        v -> {
                            if (version != searchVersion) return;
                            hideKeyboard();
                            setDestination(a.getLatitude(), a.getLongitude(), label);
                            placeInput.clearFocus();
                        });
                LinearLayout.LayoutParams layout = params(-1, -2);
                layout.topMargin = dp(4);
                suggestionBox.addView(row, layout);
                if (seen.size() == 5) break;
            }
        if (seen.isEmpty()) {
            suggestionBox.addView(
                    text(
                            unavailable
                                    ? "Place search unavailable. Try coordinates."
                                    : "No matches yet. Try a longer name or add the city.",
                            13,
                            MUTED,
                            false));
        }
    }

    private void applyCoordinates() {
        try {
            double lat = Double.parseDouble(latInput.getText().toString().trim());
            double lon = Double.parseDouble(lonInput.getText().toString().trim());
            if (!Double.isFinite(lat)
                    || !Double.isFinite(lon)
                    || lat < -90
                    || lat > 90
                    || lon < -180
                    || lon > 180) throw new NumberFormatException();
            setDestination(lat, lon, "Pinned destination");
        } catch (Exception e) {
            Toast.makeText(
                            this,
                            "Enter a valid latitude (−90 to 90) and longitude (−180 to 180).",
                            Toast.LENGTH_LONG)
                    .show();
        }
    }

    private void setDestination(double lat, double lon, String label) {
        if (active || !Double.isFinite(lat) || !Double.isFinite(lon)) return;
        cancelSuggestions();
        settingSuggestion = true;
        placeInput.setText(label.equals("Pinned destination") ? "" : label);
        settingSuggestion = false;
        chosenLat = lat;
        chosenLon = lon;
        chosenLabel = label;
        hasDestination = true;
        latInput.setText(String.format(Locale.US, "%.6f", lat));
        lonInput.setText(String.format(Locale.US, "%.6f", lon));
        selectedPlace.setText(
                "✓  " + label + "  ·  " + String.format(Locale.US, "%.5f, %.5f", lat, lon));
        selectedPlace.setTextColor(GREEN);
        refreshTrip();
    }

    private void toggleAlarm() {
        TripStore.Trip trip = TripStore.read(this);
        if (trip != null) {
            armInProgress = false;
            AlarmService.stop(this);
            refreshTrip();
            return;
        }
        if (armInProgress) return;
        if (!hasDestination
                || !latInput.getText()
                        .toString()
                        .equals(String.format(Locale.US, "%.6f", chosenLat))
                || !lonInput.getText()
                        .toString()
                        .equals(String.format(Locale.US, "%.6f", chosenLon))) {
            hasDestination = false;
            applyCoordinates();
            if (!hasDestination) return;
        }
        armInProgress = true;
        notificationRequestHandled = false;
        continueArmFlow();
    }

    private boolean hasDisclosureConsent() {
        return getPreferences(MODE_PRIVATE).getBoolean("screen_off_tracking_consent", false);
    }

    private void continueArmFlow() {
        if (!armInProgress || isFinishing()) return;
        boolean fine =
                checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED;
        boolean notificationsRequired = Build.VERSION.SDK_INT >= 33;
        boolean notificationsGranted =
                !notificationsRequired
                        || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                                == PackageManager.PERMISSION_GRANTED;
        PermissionFlow.Step step =
                PermissionFlow.next(
                        hasDisclosureConsent(),
                        fine,
                        notificationsRequired && !notificationRequestHandled,
                        notificationsGranted);
        if (step == PermissionFlow.Step.SHOW_DISCLOSURE) {
            showTrackingDisclosure();
        } else if (step == PermissionFlow.Step.REQUEST_LOCATION) {
            waitingForPermission = true;
            requestPermissions(
                    new String[] {
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    },
                    REQ_LOCATION);
        } else if (step == PermissionFlow.Step.REQUEST_NOTIFICATIONS
                && Build.VERSION.SDK_INT >= 33) {
            waitingForPermission = true;
            requestPermissions(
                    new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
        } else {
            startAlarmAfterPermissions();
        }
    }

    private void showTrackingDisclosure() {
        new AlertDialog.Builder(this)
                .setTitle("Location during an active trip")
                .setMessage(
                        "Waybell uses your precise location to check your distance from your"
                            + " destination while an alarm is active, including when the screen is"
                            + " locked or you switch apps. It calculates distance and triggers the"
                            + " alarm. Tracking stops when the alarm rings or you cancel the trip.")
                .setNegativeButton("Cancel", (d, w) -> armInProgress = false)
                .setPositiveButton(
                        "Continue",
                        (d, w) -> {
                            getPreferences(MODE_PRIVATE)
                                    .edit()
                                    .putBoolean("screen_off_tracking_consent", true)
                                    .apply();
                            continueArmFlow();
                        })
                .setOnCancelListener(d -> armInProgress = false)
                .show();
    }

    private void startAlarmAfterPermissions() {
        armInProgress = false;
        if (!getSystemService(android.location.LocationManager.class)
                .isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)) {
            new AlertDialog.Builder(this)
                    .setTitle("Turn on location")
                    .setMessage(
                            "Enable device location, then return to Waybell and set the alarm"
                                + " again.")
                    .setPositiveButton(
                            "Location settings",
                            (d, w) ->
                                    startActivity(
                                            new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)))
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        AlarmService.start(this, chosenLat, chosenLon, radius, chosenLabel, sound);
        refreshTrip();
    }

    private void chooseRadius() {
        EditText input = edit("Distance in meters", true);
        input.setInputType(8194 | 4096);
        input.setText(String.valueOf(radius));
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(dp(22), dp(8), dp(22), 0);
        wrap.addView(input, new LinearLayout.LayoutParams(-1, dp(50)));
        new AlertDialog.Builder(this)
                .setTitle("Custom alarm radius")
                .setMessage("Choose a distance from 50 m to 50 km.")
                .setView(wrap)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(
                        "Save",
                        (d, w) -> {
                            try {
                                int value =
                                        (int)
                                                Math.round(
                                                        Double.parseDouble(
                                                                input.getText().toString().trim()));
                                if (value < 50 || value > 50000) throw new NumberFormatException();
                                radius = value;
                                buildPresets();
                                distanceText.setText(radiusLabel(radius) + " from destination");
                            } catch (Exception e) {
                                Toast.makeText(
                                                this,
                                                "Enter a distance between 50 and 50,000 meters.",
                                                Toast.LENGTH_LONG)
                                        .show();
                            }
                        })
                .show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        waitingForPermission = false;
        if (!armInProgress) return;
        if (requestCode == REQ_LOCATION) {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED) {
                continueArmFlow();
            } else {
                new AlertDialog.Builder(this)
                        .setTitle("Precise location is needed")
                        .setMessage(
                                "Waybell needs precise location during an active trip to measure"
                                    + " distance and ring near your destination. You can enable it"
                                    + " in app settings.")
                        .setNegativeButton("Cancel", (d, w) -> armInProgress = false)
                        .setPositiveButton(
                                "Open app settings",
                                (d, w) -> {
                                    awaitingSettings = true;
                                    Intent settings =
                                            new Intent(
                                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                                    settings.setData(
                                            Uri.fromParts("package", getPackageName(), null));
                                    startActivity(settings);
                                })
                        .setOnCancelListener(d -> armInProgress = false)
                        .show();
            }
        }
        if (requestCode == REQ_NOTIFICATIONS) {
            notificationRequestHandled = true;
            if (results.length == 0 || results[0] != PackageManager.PERMISSION_GRANTED)
                Toast.makeText(
                                this,
                                "Notifications are off. You can still cancel the active trip in"
                                    + " Waybell, but its ongoing notification may not appear in the"
                                    + " notification drawer.",
                                Toast.LENGTH_LONG)
                        .show();
            continueArmFlow();
        }
    }

    private void refreshTrip() {
        if (stateTitle == null) return;
        TripStore.Trip trip = TripStore.read(this);
        if (active != (trip != null)) {
            active = trip != null;
            for (View view : setupViews) view.setVisibility(active ? View.GONE : View.VISIBLE);
            if (active) {
                searchVersion++;
                chosenLat = trip.lat;
                chosenLon = trip.lon;
                radius = trip.radius;
                chosenLabel = trip.label;
                sound = trip.sound;
                hasDestination = true;
                buildPresets();
                distanceText.setText(radiusLabel(radius) + " from destination");
                soundText.setText(
                        sound.isEmpty() ? "Default alarm" : displayName(Uri.parse(sound)));
                selectedPlace.setText(chosenLabel);
                latInput.setText(String.format(Locale.US, "%.6f", chosenLat));
                lonInput.setText(String.format(Locale.US, "%.6f", chosenLon));
            } else {
                headline.setText("Wake up\nwhere you want.");
                intro.setText(
                        "Choose how far before your stop to ring. Distance is measured in a"
                                + " straight line.");
                live.setText("ONE TRIP");
            }
        }
        if (trip == null) {
            stateTitle.setText("Ready when you are");
            stateTitle.setTextColor(GREEN);
            stateDetail.setText(
                    hasDestination
                            ? chosenLabel + " · " + radiusLabel(radius) + " radius"
                            : "Choose your destination to set an arrival alarm.");
            armButton.setText("Set destination alarm  →");
            armButton.setBackground(shape(GREEN, 17));
            return;
        }
        headline.setText(trip.label);
        intro.setText("Alert within " + radiusLabel(trip.radius) + " · " + soundText.getText());
        live.setText(trip.ringing ? "RINGING" : trip.distance < 0 ? "WAITING" : "GPS ON");
        if (trip.ringing) {
            stateTitle.setText("Time to get ready");
            stateTitle.setTextColor(Color.rgb(173, 76, 49));
            stateDetail.setText("Your alarm is ringing. Tap below to stop it.");
            armButton.setText("Stop alarm");
            armButton.setBackground(shape(Color.rgb(173, 76, 49), 17));
        } else {
            stateTitle.setText("Destination alarm is on");
            stateTitle.setTextColor(GREEN);
            stateDetail.setText(
                    trip.distance >= 0
                            ? distanceLabel(trip.distance)
                                    + " away · rings within "
                                    + radiusLabel(trip.radius)
                            : "Waiting for an accurate GPS fix");
            armButton.setText("Cancel destination alarm");
            armButton.setBackground(shape(Color.rgb(61, 79, 71), 17));
        }
    }

    private void launchPicker(Intent intent, int request) {
        try {
            startActivityForResult(intent, request);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(
                            this,
                            "This picker is unavailable. Try another sound option.",
                            Toast.LENGTH_LONG)
                    .show();
        }
    }

    private void releaseUnusedSounds() {
        TripStore.Trip trip = TripStore.read(this);
        AudioGrants.retainOnly(this, sound, trip == null ? null : trip.sound);
    }

    private void chooseSound() {
        new AlertDialog.Builder(this)
                .setTitle("Choose alarm sound")
                .setItems(
                        new String[] {
                            "System ringtone picker", "Choose an audio file", "Use default sound"
                        },
                        (d, which) -> {
                            if (which == 0) {
                                Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
                                i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
                                i.putExtra(
                                        RingtoneManager.EXTRA_RINGTONE_TYPE,
                                        RingtoneManager.TYPE_ALARM);
                                i.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Waybell alarm");
                                if (!sound.isEmpty())
                                    i.putExtra(
                                            RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                                            Uri.parse(sound));
                                launchPicker(i, REQ_TONE);
                            } else if (which == 1) {
                                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                                i.addCategory(Intent.CATEGORY_OPENABLE);
                                i.setType("audio/*");
                                launchPicker(i, REQ_AUDIO);
                            } else {
                                sound = "";
                                soundName = "Default alarm";
                                releaseUnusedSounds();
                                soundText.setText(soundName);
                            }
                        })
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        if (requestCode == REQ_TONE) {
            Uri uri = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            sound = uri == null ? "" : uri.toString();
            soundName = uri == null ? "Default alarm" : displayName(uri);
            soundText.setText(soundName);
        }
        if (requestCode == REQ_AUDIO) {
            Uri uri = data.getData();
            if (uri != null) {
                try {
                    getContentResolver()
                            .takePersistableUriPermission(
                                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignored) {
                }
                sound = uri.toString();
                soundName = displayName(uri);
                soundText.setText(soundName);
            }
        }
    }

    private void openMap() {
        try {
            if (!hasDestination) {
                Toast.makeText(this, "Choose a destination first.", Toast.LENGTH_SHORT).show();
                return;
            }
            Uri uri =
                    hasDestination
                            ? Uri.parse(
                                    "geo:"
                                            + chosenLat
                                            + ","
                                            + chosenLon
                                            + "?q="
                                            + chosenLat
                                            + ","
                                            + chosenLon
                                            + "("
                                            + Uri.encode(chosenLabel)
                                            + ")")
                            : Uri.parse("geo:0,0?q=");
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (Exception e) {
            Toast.makeText(this, "No maps app is available.", Toast.LENGTH_SHORT).show();
        }
    }

    private void readIncomingLocation(Intent i) {
        if (i == null) return;
        Uri u = i.getData();
        if (u == null) return;
        try {
            String s = u.getSchemeSpecificPart();
            if (s == null) return;
            if (s.startsWith("//")) s = s.substring(2);
            String location = s;
            String query = "";
            int q = s.indexOf('?');
            if (q >= 0) {
                location = s.substring(0, q);
                query = s.substring(q + 1);
            }
            String[] pair = location.split(",");
            if (pair.length < 2
                    || (Double.parseDouble(pair[0]) == 0 && Double.parseDouble(pair[1]) == 0)) {
                for (String part : query.split("&"))
                    if (part.startsWith("q=")) {
                        String value = Uri.decode(part.substring(2));
                        int paren = value.indexOf('(');
                        if (paren >= 0) value = value.substring(0, paren);
                        pair = value.split(",");
                        break;
                    }
            }
            if (pair.length >= 2) {
                double la = Double.parseDouble(pair[0].trim()),
                        lo = Double.parseDouble(pair[1].trim());
                if (la >= -90 && la <= 90 && lo >= -180 && lo <= 180)
                    setDestination(la, lo, "Shared location");
            }
        } catch (Exception ignored) {
        }
    }

    private String displayName(Uri uri) {
        String value = "Selected audio";
        try (android.database.Cursor c =
                getContentResolver()
                        .query(
                                uri,
                                new String[] {OpenableColumns.DISPLAY_NAME},
                                null,
                                null,
                                null)) {
            if (c != null && c.moveToFirst()) value = c.getString(0);
        } catch (Exception ignored) {
        }
        return value;
    }

    private void hideKeyboard() {
        try {
            ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(placeInput.getWindowToken(), 0);
        } catch (Exception ignored) {
        }
    }

    private String radiusLabel(int m) {
        return m >= 1000 && m % 1000 == 0 ? (m / 1000) + " km" : m + " m";
    }

    private String distanceLabel(double m) {
        return m >= 1000
                ? String.format(Locale.getDefault(), "%.1f km", m / 1000)
                : Math.max(0, Math.round(m)) + " m";
    }

    private EditText edit(String hint, boolean numeric) {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setTextSize(14);
        e.setHint(hint);
        e.setTextColor(INK);
        e.setHintTextColor(MUTED);
        e.setPadding(dp(12), 0, dp(10), 0);
        e.setBackground(shape(Color.rgb(246, 248, 246), 12));
        if (numeric) e.setInputType(8194);
        return e;
    }

    private Button smallButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setTextColor(GREEN);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackground(shape(PALE, 12));
        b.setPadding(dp(7), 0, dp(7), 0);
        return b;
    }

    private Button linkButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(GREEN);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setPadding(0, 0, 0, 0);
        return b;
    }

    private void sectionLabel(LinearLayout parent, String label) {
        TextView t = text(label, 10, MUTED, true);
        parent.addView(t);
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private GradientDrawable shape(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    // Call sites pass pixel dimensions through this helper; use dp() for conversions.
    private LinearLayout.LayoutParams params(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
