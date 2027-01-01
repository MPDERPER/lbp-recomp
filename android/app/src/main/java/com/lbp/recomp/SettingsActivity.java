package com.lbp.recomp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.lbp.recomp.Settings.Key;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;

/** The resolution, and the touch controls' settings with the pad beside them as the game will draw it. Every change is saved at once: the game may be on the other screen. */
public class SettingsActivity extends Activity {
    private static final int DRIVER = 1;
    private static boolean unpacking;       // outlives this screen
    private Settings settings;
    private TouchPad pad;
    private int gap;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        settings = new Settings(getExternalFilesDir(null));
        gap = Math.round(16 * getResources().getDisplayMetrics().density);
        pad = new TouchPad(this, true);
        pad.setBackground(new Paper(this, Paper.BLUE));

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(gap, gap, gap, gap);
        heading(list, "Picture", Paper.BLUE);
        RadioGroup sizes = choices(list, Key.LBP_RESOLUTION, Paper.BLUE, new int[] { 50, 75, 100, 125, 150, 200 },
                "0.5x\n360", "0.75x\n540", "1x\n720", "1.25x\n900", "1.5x\n1080", "2x\n1440");
        text(list, "The small number is the picture's height. It is always 1280 wide, as the game draws it. "
                + "Higher is sharper, but warmer and maybe slower. Lower is cooler, but coarser. If the game is still open, close it first.", 28);
        choices(list, Key.LBP_STRETCH, Paper.BLUE, new int[] { 0, 1 }, "True shape", "Fill the screen");
        text(list, "The game is 16:9. Fill the screen stretches it over the black bars of a wider or squarer screen.", 28);
        heading(list, "Smoke", Paper.PINK);
        choices(list, Key.LBP_SMOKE, Paper.PINK, new int[] { 1, 0 }, "On", "Off");
        text(list, "Off is less work for the processor when things go up in smoke. Try it if the game is in slow motion and a lower picture does not help.", 28);
        driver(list);
        heading(list, "Game language", Paper.BLUE);
        language(list);
        heading(list, "Numbers on the screen", Paper.PINK);
        choices(list, Key.LBP_OVERLAY, Paper.PINK, new int[] { 0, 1, 2 }, "Off", "Simple", "Everything");
        text(list, "Simple shows the frame rate and how busy the processor and the graphics chip are. The game's full speed is 30 frames per second.", 28);
        heading(list, "Second screen", Paper.ORANGE);
        choices(list, Key.LBP_SECOND, Paper.ORANGE, new int[] { 0, 1 }, "Off", "On");
        text(list, "For devices with two screens: score, prizes, checkpoints, moods, arms and trophies on the other one. It changes when you go back to the game.", 28);
        heading(list, "Touch controls", Paper.GREEN);
        choices(list, Key.LBP_TOUCH, Paper.GREEN, new int[] { 1, 2, 0 }, "Automatic", "Always", "Off");
        text(list, "Automatic hides them while a controller is connected.", 28);
        slider(list, "Size", Key.LBP_TOUCH_SIZE, 5);
        slider(list, "Visibility", Key.LBP_TOUCH_OPACITY, 5);
        slider(list, "Toward the middle", Key.LBP_TOUCH_INSET, 1);
        Button done = Paper.button(this, "Done", Paper.PINK, 40);
        done.setOnClickListener(v -> finish());
        list.addView(done, -2, -2);

        ScrollView left = new ScrollView(this);
        left.addView(list);
        LinearLayout page = new LinearLayout(this);
        page.setGravity(Gravity.CENTER_VERTICAL);
        page.setFitsSystemWindows(true);
        page.setBackground(new Paper(this, 0));
        page.addView(left, new LinearLayout.LayoutParams(0, -1, 1.3f));
        page.addView(new Screen(), new LinearLayout.LayoutParams(0, -1, 1));
        setContentView(page);
        sizes.requestFocus();
    }

    private void language(LinearLayout list) {
        Language[] all = Language.values();
        String[] names = new String[all.length + 1];
        names[0] = "This device's language";
        int now = 0;
        for (int i = 0; i < all.length; i++) {
            names[i + 1] = all[i].name;
            if (all[i].id == settings.get(Key.LBP_LANGUAGE)) now = i + 1;
        }
        int chosen = now;
        Button b = Paper.button(this, names[now], Paper.BLUE, 34);
        b.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Game language").setSingleChoiceItems(names, chosen, (d, i) -> {
            change(Key.LBP_LANGUAGE, i == 0 ? -1 : all[i - 1].id);
            d.dismiss();
            recreate();
        }).show());
        list.addView(b, -2, -2);
        text(list, "The game's words and its story teller. It changes the next time the game starts. This launcher stays in English.", 28);
    }

    private void driver(LinearLayout list) {
        heading(list, "Graphics driver", Paper.ORANGE);
        boolean adreno = new File("/dev/kgsl-3d0").exists();
        if (!adreno && !new File("/dev/mali0").exists()) {
            text(list, "This device's graphics chip cannot use another driver. Its own is updated with the system.", 28);
            return;
        }
        String name = new Driver(getFilesDir()).name();
        if (name != null) choices(list, Key.LBP_DRIVER, Paper.ORANGE, new int[] { 0, 1 }, "This device's own", name);
        Button file = Paper.button(this, name == null ? "Choose a driver file" : "Choose another file", Paper.ORANGE, 34);
        file.setOnClickListener(v -> {
            if (SaveCopies.gameRuns(this)) {
                say("Close the game first.");
                return;
            }
            try {
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), DRIVER);
            } catch (ActivityNotFoundException e) {
                say("This device has no file picker.");
            }
        });
        list.addView(file, -2, -2);
        text(list, (adreno ? "For Snapdragon (Adreno): a zip with a Turnip driver. It can cure a wrong picture or be faster, or slower. "
                : "For Mali this is an experiment: a bad driver can freeze or restart the device. ")
                + "A driver is a program that runs inside this app: only use one from people you trust.", 28);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (request != DRIVER || result != RESULT_OK || data == null || data.getData() == null) return;
        if (unpacking || SaveCopies.gameRuns(this)) {
            say(unpacking ? "The driver is being unpacked." : "Close the game first.");
            return;
        }
        unpacking = true;
        new Thread(() -> {      // a file from a cloud drive takes a while
            String wrong = null;
            try (InputStream in = getContentResolver().openInputStream(data.getData())) {
                if (in == null) throw new IOException("This file cannot be read.");
                new Driver(getFilesDir()).install(in, Build.VERSION.SDK_INT);
            } catch (IOException | RuntimeException e) {
                wrong = "No driver was added: " + e.getMessage();
            }
            String end = wrong;
            runOnUiThread(() -> {
                unpacking = false;
                if (end != null) {      // not a toast: players have to read it, and show it to us
                    if (isDestroyed()) say(end); else new AlertDialog.Builder(this).setMessage(end).setPositiveButton("OK", null).show();
                    return;
                }
                change(Key.LBP_DRIVER, 1);
                if (!isDestroyed()) recreate();
            });
        }, "driver").start();
    }

    private void say(String words) { Toast.makeText(this, words, Toast.LENGTH_LONG).show(); }

    private void heading(LinearLayout list, String words, int color) {
        TextView t = Paper.text(this, new TextView(this), words, 40, Color.WHITE);
        t.setBackground(new Paper(this, color));
        t.setPadding(2 * gap, gap * 3 / 4, 2 * gap, gap * 3 / 4);
        list.addView(t, -2, -2);
    }

    private TextView text(LinearLayout list, String words, int size) {
        TextView t = Paper.text(this, new TextView(this), words, size, Paper.PALE);
        list.addView(t);
        return t;
    }

    /** Pieces of paper side by side: the chosen one is coloured, the others are cream. A name's second line is small. */
    private RadioGroup choices(LinearLayout list, Key key, int color, int[] values, String... names) {
        RadioGroup group = new RadioGroup(this);
        group.setOrientation(LinearLayout.HORIZONTAL);
        int[] chosen = { android.R.attr.state_checked };
        int side = Math.round(16 * Paper.unit(this)), top = Math.round(26 * Paper.unit(this));
        for (int i = 0; i < values.length; i++) {
            RadioButton b = Paper.text(this, new RadioButton(this), names[i], 34, Color.WHITE);
            String[] parts = names[i].split("\n");
            if (parts.length > 1) b.setText(Paper.lines(b, parts[0], parts[1]));
            b.setTextColor(new ColorStateList(new int[][] { chosen, { } }, new int[] { Color.WHITE, Paper.INK }));
            StateListDrawable paper = new StateListDrawable();
            paper.addState(chosen, new Paper(this, color));
            paper.addState(new int[0], new Paper(this, Paper.CREAM));
            b.setButtonDrawable(null);
            b.setBackground(paper);
            b.setDefaultFocusHighlightEnabled(false);
            b.setGravity(Gravity.CENTER);
            b.setPadding(side, top, side, top);
            b.setId(values[i] + 1);
            b.setSaveEnabled(false);        // other groups use the same ids: Android would put their choice back here      // 0 is not an id
            group.addView(b, new RadioGroup.LayoutParams(0, -2, 1));
        }
        group.check(settings.get(key) + 1);
        group.setOnCheckedChangeListener((g, id) -> change(key, id - 1));
        list.addView(group, -1, -2);
        return group;
    }

    private void slider(LinearLayout list, String name, Key key, int step) {
        TextView label = text(list, "", 32);
        label.setPadding(0, gap, 0, 0);
        SeekBar bar = new SeekBar(this);
        bar.setMax((key.max - key.min) / step);
        bar.setKeyProgressIncrement(1);
        bar.setContentDescription(name);
        int size = Math.round(88 * Paper.unit(this));
        LayerDrawable thumb = new LayerDrawable(new Drawable[] { new Paper(this, Paper.PINK) });
        thumb.setLayerSize(0, size, size);
        bar.setThumb(thumb);
        bar.setSplitTrack(false);
        bar.setProgressDrawable(new Paper(this, Paper.CREAM));
        bar.setMaxHeight(size * 2 / 3);
        bar.setBackground(null);
        bar.setDefaultFocusHighlightEnabled(false);
        bar.setPadding(size / 2, 0, size / 2, 0);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int progress, boolean byPlayer) {
                if (byPlayer) change(key, key.min + progress * step);
                label.setText(name + ": " + settings.get(key) + "%");
            }

            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { }
        });
        label.setText(name + ": " + settings.get(key) + "%");
        bar.setProgress((settings.get(key) - key.min) / step);
        list.addView(bar, -1, -2);
    }

    private void change(Key key, int value) {
        settings.set(key, value);
        pad.apply(settings);
        try {
            settings.save();
        } catch (IOException e) {
            say("The settings could not be saved: " + e.getMessage());
        }
    }

    /** Holds the pad in the shape of this device's screen, so sizes and distances are true. */
    private final class Screen extends ViewGroup {
        Screen() { super(SettingsActivity.this); addView(pad); }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            View all = getRootView();
            int w = r - l - gap, h = Math.min(b - t, w * all.getHeight() / Math.max(1, all.getWidth()));
            pad.layout(0, (b - t - h) / 2, w, (b - t + h) / 2);
        }
    }
}
