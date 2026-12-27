/*
 * SPDX-License-Identifier: Apache-2.0
 */

package android.app;

import android.annotation.NonNull;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.util.Slog;

import com.android.internal.R;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Points this process's system and Material font families at the font chosen in the font picker
 * (config_bodyFontFamily), keeping each family's own weight and italic style.
 *
 * @hide
 */
final class FontPickerTypefaces {
    private static final String TAG = "FontPickerTypefaces";
    private static final String STOCK_FAMILY = "sans-serif";

    /** The font map as the process received it, kept so that a change can start from it. */
    private static Map<String, Typeface> sOriginal;
    private static String sApplied = STOCK_FAMILY;

    private FontPickerTypefaces() {}

    static synchronized void apply(@NonNull Resources resources) {
        try {
            String family = resources.getString(R.string.config_bodyFontFamily);
            if (family.isEmpty()) {
                family = STOCK_FAMILY;
            }
            if (Objects.equals(family, sApplied)) {
                return;
            }
            if (sOriginal == null) {
                // getSystemFontMap() returns the live map, so copy it.
                sOriginal = new HashMap<>(Typeface.getSystemFontMap());
            }
            final Map<String, Typeface> fonts = new HashMap<>(sOriginal);
            final Typeface selected = sOriginal.get(family);
            if (selected != null && !STOCK_FAMILY.equals(family)) {
                for (Map.Entry<String, Typeface> entry : fonts.entrySet()) {
                    if (isRemapped(entry.getKey())) {
                        final Typeface original = entry.getValue();
                        entry.setValue(Typeface.create(
                                selected, original.getWeight(), original.isItalic()));
                    }
                }
            }
            Typeface.setSystemFontMap(fonts);
            sApplied = family;
        } catch (RuntimeException e) {
            // A font must never stop an app from starting.
            Slog.w(TAG, "Could not apply the selected font", e);
        }
    }

    /** Condensed, serif and monospace families are left alone. */
    private static boolean isRemapped(String name) {
        switch (name) {
            case "sans-serif":
            case "sans-serif-thin":
            case "sans-serif-light":
            case "sans-serif-medium":
            case "sans-serif-black":
                return true;
            default:
                return name.startsWith("variable-") || name.startsWith("google-sans");
        }
    }
}
