/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui.material;

import com.exteragram.messenger.ExteraConfig;

/**
 * Shape tokens of the Material 3 Expressive preset.
 * Every getter takes the value the component uses without the preset and returns it unchanged
 * while the preset is off, so call sites stay a one-line change.
 */
public final class Material3ExpressiveUi {

    private Material3ExpressiveUi() {
    }

    public static boolean isEnabled() {
        return ExteraConfig.getMaterial3Expressive();
    }

    /** Corner radius of dialogs: the extra-large M3 shape (28dp). */
    public static int getDialogRadiusDp(int fallbackDp) {
        return isEnabled() ? ExteraConfig.M3E_DIALOG_RADIUS_DP : fallbackDp;
    }
}
