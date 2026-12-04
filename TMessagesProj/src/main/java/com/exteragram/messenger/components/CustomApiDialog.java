/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.exteragram.messenger.utils.CustomApiCredentials;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

/**
 * Lets the user enter their own api_id / api_hash on the login screen.
 * Saving restarts the app, because the network layer reads the api_id only when it starts.
 */
public final class CustomApiDialog {

    private CustomApiDialog() {
    }

    public static void show(BaseFragment fragment) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        final Activity activity = fragment.getParentActivity();
        final Context context = activity;
        final Theme.ResourcesProvider resourcesProvider = fragment.getResourceProvider();

        final LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);

        final TextView info = new TextView(context);
        info.setText(getString(R.string.CustomApiInfo));
        info.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        info.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider));
        layout.addView(info, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 4, 24, 8));

        final EditTextBoldCursor idField = createField(context, resourcesProvider, getString(R.string.CustomApiId));
        idField.setInputType(InputType.TYPE_CLASS_NUMBER);
        idField.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        layout.addView(idField, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 36, 24, 8, 24, 0));

        final EditTextBoldCursor hashField = createField(context, resourcesProvider, getString(R.string.CustomApiHash));
        hashField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        hashField.setImeOptions(EditorInfo.IME_ACTION_DONE);
        layout.addView(hashField, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 36, 24, 16, 24, 8));

        if (CustomApiCredentials.isSet()) {
            idField.setText(String.valueOf(CustomApiCredentials.getAppId()));
            hashField.setText(CustomApiCredentials.getAppHash());
        }

        final AlertDialog.Builder builder = new AlertDialog.Builder(context, resourcesProvider);
        builder.setTitle(getString(R.string.CustomApi));
        builder.setView(layout);
        builder.setPositiveButton(getString(R.string.CustomApiSave), null);
        builder.setNegativeButton(getString(R.string.Cancel), null);
        if (CustomApiCredentials.isSet()) {
            builder.setNeutralButton(getString(R.string.CustomApiReset), (dialog, which) -> {
                CustomApiCredentials.clear();
                CustomApiCredentials.restartApp(activity);
            });
        }
        final AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> {
            final View positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (positive != null) {
                positive.setOnClickListener(v -> save(dialog, activity, idField, hashField));
            }
            idField.requestFocus();
            AndroidUtilities.showKeyboard(idField);
        });
        hashField.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                save(dialog, activity, idField, hashField);
                return true;
            }
            return false;
        });
        fragment.showDialog(dialog);
    }

    private static void save(AlertDialog dialog, Activity activity, EditTextBoldCursor idField, EditTextBoldCursor hashField) {
        final int id = CustomApiCredentials.parseAppId(idField.getText().toString());
        final String hash = hashField.getText().toString().trim();
        if (id == 0) {
            idField.setError(getString(R.string.CustomApiInvalidId));
            AndroidUtilities.shakeViewSpring(idField);
            return;
        }
        if (!CustomApiCredentials.isValidAppHash(hash)) {
            hashField.setError(getString(R.string.CustomApiInvalidHash));
            AndroidUtilities.shakeViewSpring(hashField);
            return;
        }
        CustomApiCredentials.save(id, hash);
        dialog.dismiss();
        CustomApiCredentials.restartApp(activity);
    }

    private static EditTextBoldCursor createField(Context context, Theme.ResourcesProvider resourcesProvider, CharSequence hint) {
        final EditTextBoldCursor field = new EditTextBoldCursor(context);
        field.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        field.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider));
        field.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText, resourcesProvider));
        field.setHintText(hint);
        field.setHeaderHintColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader, resourcesProvider));
        field.setTransformHintToHeader(true);
        field.setSingleLine(true);
        field.setFocusable(true);
        field.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        field.setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        field.setCursorSize(dp(20));
        field.setCursorWidth(1.5f);
        field.setLineColors(
                Theme.getColor(Theme.key_windowBackgroundWhiteInputField, resourcesProvider),
                Theme.getColor(Theme.key_windowBackgroundWhiteInputFieldActivated, resourcesProvider),
                Theme.getColor(Theme.key_text_RedRegular, resourcesProvider)
        );
        field.setBackground(null);
        field.setPadding(0, 0, 0, 0);
        return field;
    }
}
