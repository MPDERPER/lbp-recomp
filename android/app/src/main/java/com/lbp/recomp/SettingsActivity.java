package com.lbp.recomp;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.lbp.recomp.Settings.Key;

import java.io.IOException;

/** The resolution, and the touch controls' settings with the pad beside them as the game will draw it. Every change is saved at once: the game may be on the other screen. */
public class SettingsActivity extends Activity {
    private static final String[] MODES = { "Off", "Automatic", "Always" };     // by the value of LBP_TOUCH

    private Settings settings;
    private TouchPad pad;
    private int gap;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        settings = new Settings(getExternalFilesDir(null));
        gap = Math.round(16 * getResources().getDisplayMetrics().density);
        pad = new TouchPad(this, true);
        pad.setBackgroundColor(0xFF6B7F8C);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(gap, gap, gap, gap);
        heading(list, "Picture", Paper.BLUE);
        CheckBox twice = new CheckBox(this);
        twice.setText("Double resolution (1280 x 1440)");
        twice.setTextSize(16);
        twice.setChecked(settings.get(Key.LBP_RESOLUTION) == 2);
        twice.setOnCheckedChangeListener((box, on) -> change(Key.LBP_RESOLUTION, on ? 2 : 1));
        list.addView(twice);
        text(list, "Sharper from top to bottom, not from side to side. Warmer and maybe slower. If the game is still open, close it first.", 14, 0xFFE8DCC8);
        heading(list, "Touch controls", Paper.GREEN);
        RadioGroup modes = new RadioGroup(this);
        modes.setOrientation(LinearLayout.HORIZONTAL);
        for (int mode : new int[] { 1, 2, 0 }) {
            RadioButton b = new RadioButton(this);
            b.setId(mode + 1);      // 0 is not an id
            b.setText(MODES[mode]);
            b.setTextSize(16);
            b.setPadding(b.getPaddingLeft(), 0, gap, 0);
            modes.addView(b);
        }
        modes.check(settings.get(Key.LBP_TOUCH) + 1);
        modes.setOnCheckedChangeListener((group, id) -> {
            change(Key.LBP_TOUCH, id - 1);
        });
        list.addView(modes);
        text(list, "Automatic hides them while a controller is connected.", 14, 0xFFE8DCC8);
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
        page.addView(left, new LinearLayout.LayoutParams(0, -1, 1));
        page.addView(new Screen(), new LinearLayout.LayoutParams(0, -1, 1));
        setContentView(page);
        twice.requestFocus();
    }

    private void say(String words) { Toast.makeText(this, words, Toast.LENGTH_LONG).show(); }

    private void heading(LinearLayout list, String words, int color) {
        TextView t = Paper.text(this, new TextView(this), words, 40, Color.WHITE);
        t.setBackground(new Paper(this, color));
        t.setPadding(2 * gap, gap * 3 / 4, 2 * gap, gap * 3 / 4);
        list.addView(t, -2, -2);
    }

    private TextView text(LinearLayout list, String words, int size, int color) {
        TextView t = new TextView(this);
        t.setText(words);
        t.setTextSize(size);
        t.setTextColor(color);
        list.addView(t);
        return t;
    }

    private void slider(LinearLayout list, String name, Key key, int step) {
        TextView label = text(list, "", 16, Color.WHITE);
        label.setPadding(0, gap, 0, 0);
        SeekBar bar = new SeekBar(this);
        bar.setMax((key.max - key.min) / step);
        bar.setKeyProgressIncrement(1);
        bar.setContentDescription(name);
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
