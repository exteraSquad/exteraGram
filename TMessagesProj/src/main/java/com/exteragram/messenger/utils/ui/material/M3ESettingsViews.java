/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui.material;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;

/**
 * Building blocks of the Material 3 Expressive settings screens: the exteraGram hero card and a
 * grid of tonal tiles. Both draw their own rounded surfaces, so they are marked as not being part
 * of a list section.
 */
public final class M3ESettingsViews {

    private M3ESettingsViews() {
    }

    /** Tonal color roles for a tile's icon: container / on-container, light then dark. */
    public static final int TONE_PRIMARY = 0;
    public static final int TONE_TEAL = 1;
    public static final int TONE_GREEN = 2;
    public static final int TONE_ORANGE = 3;
    public static final int TONE_BLUE = 4;
    public static final int TONE_PURPLE = 5;
    public static final int TONE_PINK = 6;
    public static final int TONE_YELLOW = 7;
    public static final int TONE_LIME = 8;

    private static final int[][] TONES_LIGHT = {
            null,
            {0xFFB8EEE2, 0xFF00382D},
            {0xFFC4EFC0, 0xFF0B3D12},
            {0xFFFFDCC2, 0xFF6B3B00},
            {0xFFD3E3FF, 0xFF0B2E61},
            {0xFFEADDFF, 0xFF3A1E72},
            {0xFFFFD8E7, 0xFF5E1133},
            {0xFFF3E48A, 0xFF3A3000},
            {0xFFD9EEB0, 0xFF233600},
    };

    private static final int[][] TONES_DARK = {
            null,
            {0xFF005048, 0xFFA0F2E2},
            {0xFF1F5224, 0xFFB4F0AE},
            {0xFF6B3B00, 0xFFFFDCC2},
            {0xFF1D4378, 0xFFD3E3FF},
            {0xFF4F378A, 0xFFEADDFF},
            {0xFF7B2949, 0xFFFFD8E7},
            {0xFF534600, 0xFFF3E48A},
            {0xFF364E0B, 0xFFD2EEA4},
    };

    private static final float PRESSED_SCALE = 0.95f;

    static boolean isDark(Theme.ResourcesProvider resourcesProvider) {
        return ColorUtils.calculateLuminance(Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider)) < 0.5;
    }

    static int primary(Theme.ResourcesProvider resourcesProvider) {
        return Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider);
    }

    static int onPrimary(Theme.ResourcesProvider resourcesProvider) {
        return Theme.getColor(Theme.key_featuredStickers_buttonText, resourcesProvider);
    }

    /** Returns {container, onContainer} for a tone in the current theme. */
    static int[] toneColors(int tone, Theme.ResourcesProvider resourcesProvider) {
        final boolean dark = isDark(resourcesProvider);
        if (tone <= TONE_PRIMARY || tone >= TONES_LIGHT.length) {
            final int primary = primary(resourcesProvider);
            final int surface = Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider);
            return new int[]{ColorUtils.blendARGB(surface, primary, dark ? 0.32f : 0.2f), dark ? ColorUtils.blendARGB(primary, Color.WHITE, 0.45f) : primary};
        }
        return (dark ? TONES_DARK : TONES_LIGHT)[tone];
    }

    static GradientDrawable roundRect(int color, float radius) {
        final GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(radius);
        drawable.setColor(color);
        return drawable;
    }

    static Drawable ripple(int color, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(color), null, roundRect(Color.WHITE, radius));
    }

    /** Shrinks a view a little while it is pressed and lets it spring back. */
    static final class PressScale {
        private final SpringAnimation scaleX, scaleY;
        private boolean pressed;

        PressScale(View view) {
            scaleX = new SpringAnimation(view, DynamicAnimation.SCALE_X, 1f);
            scaleY = new SpringAnimation(view, DynamicAnimation.SCALE_Y, 1f);
            for (SpringAnimation spring : new SpringAnimation[]{scaleX, scaleY}) {
                spring.getSpring().setDampingRatio(0.55f).setStiffness(SpringForce.STIFFNESS_MEDIUM);
            }
        }

        void setPressed(boolean pressed) {
            if (this.pressed == pressed) {
                return;
            }
            this.pressed = pressed;
            final float target = pressed ? PRESSED_SCALE : 1f;
            scaleX.animateToFinalPosition(target);
            scaleY.animateToFinalPosition(target);
        }
    }

    static TextView text(Context context, float sizeDp, boolean bold) {
        final TextView textView = new TextView(context);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sizeDp);
        if (bold) {
            textView.setTypeface(AndroidUtilities.bold());
        }
        textView.setSingleLine(true);
        textView.setEllipsize(TextUtils.TruncateAt.END);
        return textView;
    }

    /**
     * The exteraGram card: logo, name, a subtitle and a row of quick chips, on the primary color,
     * with a soft scalloped shape in its corner.
     */
    @SuppressLint("ViewConstructor")
    public static class HeroCardView extends FrameLayout {

        private final Theme.ResourcesProvider resourcesProvider;
        private final FrameLayout card;
        private final ImageView logoView;
        private final TextView titleView;
        private final TextView subtitleView;
        private final ImageView arrowView;
        private final LinearLayout chipsLayout;
        private final ArrayList<TextView> chips = new ArrayList<>();
        private final ArrayList<Boolean> chipFilled = new ArrayList<>();
        private final Paint shapePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path shapePath = new Path();
        private final PressScale pressScale;
        private int shapeSize;

        public HeroCardView(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            setTag(RecyclerListView.TAG_NOT_SECTION);
            setClipChildren(false);
            setClipToPadding(false);
            setPadding(dp(12), dp(6), dp(12), dp(6));

            card = new FrameLayout(context) {
                @Override
                protected void dispatchDraw(@NonNull Canvas canvas) {
                    drawShape(canvas, this);
                    super.dispatchDraw(canvas);
                }

                @Override
                protected void drawableStateChanged() {
                    super.drawableStateChanged();
                    if (pressScaleReady()) {
                        HeroCardView.this.pressScale.setPressed(isPressed());
                    }
                }
            };
            card.setWillNotDraw(false);
            card.setClipToOutline(true);
            addView(card, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            pressScale = new PressScale(card);

            final LinearLayout content = new LinearLayout(context);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setPadding(dp(20), dp(20), dp(20), dp(20));
            card.addView(content, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            final LinearLayout top = new LinearLayout(context);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            content.addView(top, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            logoView = new ImageView(context);
            logoView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            logoView.setClipToOutline(true);
            top.addView(logoView, LayoutHelper.createLinear(56, 56));

            final LinearLayout texts = new LinearLayout(context);
            texts.setOrientation(LinearLayout.VERTICAL);
            top.addView(texts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 14, 0, 8, 0));

            titleView = text(context, 24, true);
            titleView.setText(R.string.exteraAppName);
            texts.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            subtitleView = text(context, 14, false);
            texts.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

            arrowView = new ImageView(context);
            arrowView.setScaleType(ImageView.ScaleType.CENTER);
            arrowView.setImageResource(R.drawable.msg_arrowright);
            top.addView(arrowView, LayoutHelper.createLinear(24, 24));

            chipsLayout = new LinearLayout(context);
            chipsLayout.setOrientation(LinearLayout.HORIZONTAL);
            content.addView(chipsLayout, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 16, 0, 0));

            updateColors();
        }

        private boolean pressScaleReady() {
            return pressScale != null;
        }

        public void setTitle(CharSequence title) {
            titleView.setText(title);
        }

        public void setSubtitle(CharSequence subtitle) {
            subtitleView.setText(subtitle);
        }

        public void setShowArrow(boolean show) {
            arrowView.setVisibility(show ? VISIBLE : GONE);
        }

        public void setOnCardClick(Runnable onClick) {
            card.setOnClickListener(onClick == null ? null : v -> onClick.run());
            card.setClickable(onClick != null);
        }

        public void setOnCardLongClick(Runnable onLongClick) {
            card.setOnLongClickListener(onLongClick == null ? null : v -> {
                onLongClick.run();
                return true;
            });
        }

        public void clearChips() {
            chips.clear();
            chipFilled.clear();
            chipsLayout.removeAllViews();
        }

        /** Adds a pill to the card's row of chips; a filled one stands out as the main action. */
        public void addChip(CharSequence text, boolean filled, Runnable onClick) {
            final TextView chip = text(getContext(), 14, true);
            chip.setText(text);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(14), 0, dp(14), 0);
            chip.setOnClickListener(v -> onClick.run());
            chipsLayout.addView(chip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 36, 0, 0, 8, 0));
            chips.add(chip);
            chipFilled.add(filled);
            updateChipColors();
        }

        public void updateColors() {
            final int primary = primary(resourcesProvider);
            final int onPrimary = onPrimary(resourcesProvider);
            final float radius = dp(32);
            card.setBackground(roundRect(primary, radius));
            card.setForeground(ripple(ColorUtils.setAlphaComponent(onPrimary, 40), radius));
            titleView.setTextColor(onPrimary);
            subtitleView.setTextColor(ColorUtils.setAlphaComponent(onPrimary, 0xCC));
            arrowView.setColorFilter(new PorterDuffColorFilter(onPrimary, PorterDuff.Mode.SRC_IN));

            logoView.setBackground(roundRect(onPrimary, dp(18)));
            logoView.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(18));
                }
            });
            final Drawable logo = ContextCompat.getDrawable(getContext(), R.drawable.ic_foreground_solid);
            if (logo != null) {
                final Drawable mutated = logo.mutate();
                mutated.setColorFilter(new PorterDuffColorFilter(primary, PorterDuff.Mode.SRC_IN));
                logoView.setImageDrawable(mutated);
            }
            shapePaint.setColor(ColorUtils.setAlphaComponent(onPrimary, 0x26));
            updateChipColors();
            card.invalidate();
        }

        private void updateChipColors() {
            final int primary = primary(resourcesProvider);
            final int onPrimary = onPrimary(resourcesProvider);
            for (int i = 0; i < chips.size(); i++) {
                final TextView chip = chips.get(i);
                final boolean filled = chipFilled.get(i);
                final int background = filled ? onPrimary : ColorUtils.setAlphaComponent(onPrimary, 0x2E);
                final int foreground = filled ? primary : onPrimary;
                chip.setBackground(roundRect(background, dp(18)));
                chip.setForeground(ripple(ColorUtils.setAlphaComponent(foreground, 40), dp(18)));
                chip.setTextColor(foreground);
            }
        }

        private void drawShape(Canvas canvas, View card) {
            final int size = dp(220);
            if (shapeSize != size) {
                shapeSize = size;
                buildScallop(shapePath, size / 2f, size / 2f, size / 2f, size / 2f * 0.86f, 12);
            }
            canvas.save();
            canvas.translate(card.getWidth() - size + dp(54), -dp(48));
            canvas.drawPath(shapePath, shapePaint);
            canvas.restore();
        }
    }

    /** A soft "cookie" outline of Material 3 Expressive: a circle with rounded scallops. */
    static void buildScallop(Path path, float cx, float cy, float outer, float inner, int lobes) {
        path.reset();
        final int steps = lobes * 12;
        for (int i = 0; i <= steps; i++) {
            final double angle = Math.PI * 2 * i / steps;
            final double wave = (Math.cos(angle * lobes) + 1) / 2;
            final float r = (float) (inner + (outer - inner) * wave);
            final float x = cx + (float) Math.cos(angle) * r;
            final float y = cy + (float) Math.sin(angle) * r;
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.close();
    }

    /** One entry of a {@link TileGridView}. */
    public static final class Tile {
        public final int id;
        @DrawableRes
        public final int icon;
        public final CharSequence title;
        public CharSequence subtitle;
        public final int tone;
        public final boolean wide;

        public Tile(int id, @DrawableRes int icon, CharSequence title, CharSequence subtitle, int tone, boolean wide) {
            this.id = id;
            this.icon = icon;
            this.title = title;
            this.subtitle = subtitle;
            this.tone = tone;
            this.wide = wide;
        }
    }

    @SuppressLint("ViewConstructor")
    static final class TileView extends LinearLayout {

        final Tile tile;
        private final Theme.ResourcesProvider resourcesProvider;
        private final ImageView iconView;
        private final TextView titleView;
        private final TextView subtitleView;
        private final ImageView arrowView;
        private final PressScale pressScale;

        TileView(Context context, Tile tile, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.tile = tile;
            this.resourcesProvider = resourcesProvider;
            setOrientation(tile.wide ? HORIZONTAL : VERTICAL);
            setGravity(tile.wide ? Gravity.CENTER_VERTICAL : Gravity.TOP | Gravity.LEFT);
            setPadding(dp(16), dp(16), dp(16), dp(16));
            setClickable(true);

            iconView = new ImageView(context);
            iconView.setScaleType(ImageView.ScaleType.CENTER);
            iconView.setImageResource(tile.icon);
            final int iconSize = tile.wide ? 48 : 44;
            addView(iconView, LayoutHelper.createLinear(iconSize, iconSize));

            final LinearLayout texts = new LinearLayout(context);
            texts.setOrientation(VERTICAL);
            if (tile.wide) {
                addView(texts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 16, 0, 8, 0));
            } else {
                addView(texts, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 14, 0, 0));
            }

            titleView = text(context, tile.wide ? 18 : 16, true);
            titleView.setText(tile.title);
            texts.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            subtitleView = text(context, tile.wide ? 14 : 13, false);
            subtitleView.setSingleLine(false);
            subtitleView.setMaxLines(2);
            texts.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
            setSubtitle(tile.subtitle);

            arrowView = new ImageView(context);
            arrowView.setScaleType(ImageView.ScaleType.CENTER);
            arrowView.setImageResource(R.drawable.msg_arrowright);
            if (tile.wide) {
                addView(arrowView, LayoutHelper.createLinear(24, 24));
            }

            pressScale = new PressScale(this);
            updateColors();
        }

        void setSubtitle(CharSequence subtitle) {
            tile.subtitle = subtitle;
            subtitleView.setText(subtitle);
            subtitleView.setVisibility(TextUtils.isEmpty(subtitle) ? GONE : VISIBLE);
        }

        void updateColors() {
            final int surface = Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider);
            final int text = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
            final int gray = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resourcesProvider);
            final float radius = dp(tile.wide ? 28 : 24);
            setBackground(roundRect(surface, radius));
            setForeground(ripple(ColorUtils.setAlphaComponent(text, 26), radius));
            final int[] tone = toneColors(tile.tone, resourcesProvider);
            iconView.setBackground(roundRect(tone[0], dp(tile.wide ? 24 : 22)));
            iconView.setColorFilter(new PorterDuffColorFilter(tone[1], PorterDuff.Mode.SRC_IN));
            titleView.setTextColor(text);
            subtitleView.setTextColor(gray);
            arrowView.setColorFilter(new PorterDuffColorFilter(gray, PorterDuff.Mode.SRC_IN));
        }

        @Override
        protected void drawableStateChanged() {
            super.drawableStateChanged();
            if (pressScale != null) {
                pressScale.setPressed(isPressed());
            }
        }
    }

    /**
     * A grid of tonal tiles, two to a row; a wide tile takes a whole row. It lays itself out, so
     * it fits a single list row.
     */
    @SuppressLint("ViewConstructor")
    public static class TileGridView extends ViewGroup {

        private static final int GAP_DP = 8;
        private static final int TILE_HEIGHT_DP = 124;
        private static final int WIDE_TILE_HEIGHT_DP = 84;

        private final Theme.ResourcesProvider resourcesProvider;
        private final ArrayList<TileView> tiles = new ArrayList<>();
        private Utilities.Callback<Tile> onTileClick;
        private Utilities.Callback<Tile> onTileLongClick;

        public TileGridView(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            setTag(RecyclerListView.TAG_NOT_SECTION);
            setClipChildren(false);
            setClipToPadding(false);
            setPadding(dp(12), dp(4), dp(12), dp(4));
        }

        public void setOnTileClick(Utilities.Callback<Tile> onTileClick) {
            this.onTileClick = onTileClick;
        }

        public void setOnTileLongClick(Utilities.Callback<Tile> onTileLongClick) {
            this.onTileLongClick = onTileLongClick;
        }

        /** Replaces the tiles; does nothing if they are the same ones in the same order. */
        public void setTiles(ArrayList<Tile> newTiles) {
            boolean same = newTiles.size() == tiles.size();
            for (int i = 0; same && i < newTiles.size(); i++) {
                final Tile a = newTiles.get(i), b = tiles.get(i).tile;
                same = a.id == b.id && a.wide == b.wide && a.icon == b.icon && TextUtils.equals(a.title, b.title);
                if (same && !TextUtils.equals(a.subtitle, b.subtitle)) {
                    tiles.get(i).setSubtitle(a.subtitle);
                }
            }
            if (same) {
                return;
            }
            removeAllViews();
            tiles.clear();
            for (Tile tile : newTiles) {
                final TileView view = new TileView(getContext(), tile, resourcesProvider);
                view.setOnClickListener(v -> {
                    if (onTileClick != null) onTileClick.run(tile);
                });
                view.setOnLongClickListener(v -> {
                    if (onTileLongClick == null) return false;
                    onTileLongClick.run(tile);
                    return true;
                });
                tiles.add(view);
                addView(view);
            }
            requestLayout();
        }

        public void updateColors() {
            for (TileView tile : tiles) {
                tile.updateColors();
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            final int width = MeasureSpec.getSize(widthMeasureSpec);
            final int inner = width - getPaddingLeft() - getPaddingRight();
            final int gap = dp(GAP_DP);
            final int half = (inner - gap) / 2;
            // every tile takes the height its text needs, at least the design height;
            // the two tiles of a row get the taller of the two heights
            int height = getPaddingTop() + getPaddingBottom();
            final int unspecified = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            int i = 0;
            boolean firstRow = true;
            while (i < tiles.size()) {
                final TileView first = tiles.get(i);
                final TileView second = !isWide(i) && i + 1 < tiles.size() && !isWide(i + 1) ? tiles.get(i + 1) : null;
                final boolean full = second == null;
                final int tileWidth = full && (isWide(i) || i == tiles.size() - 1) ? inner : half;
                final int minHeight = dp(first.tile.wide ? WIDE_TILE_HEIGHT_DP : TILE_HEIGHT_DP);
                first.measure(MeasureSpec.makeMeasureSpec(tileWidth, MeasureSpec.EXACTLY), unspecified);
                int rowHeight = Math.max(minHeight, first.getMeasuredHeight());
                if (second != null) {
                    second.measure(MeasureSpec.makeMeasureSpec(half, MeasureSpec.EXACTLY), unspecified);
                    rowHeight = Math.max(rowHeight, second.getMeasuredHeight());
                    second.measure(MeasureSpec.makeMeasureSpec(half, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(rowHeight, MeasureSpec.EXACTLY));
                }
                first.measure(MeasureSpec.makeMeasureSpec(tileWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(rowHeight, MeasureSpec.EXACTLY));
                height += (firstRow ? 0 : gap) + rowHeight;
                firstRow = false;
                i += second != null ? 2 : 1;
            }
            setMeasuredDimension(width, height);
        }

        /** A tile that asks for a whole row; a lone tile left at the end also gets the whole row. */
        private boolean isWide(int index) {
            return tiles.get(index).tile.wide;
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            final int gap = dp(GAP_DP);
            int y = getPaddingTop();
            int i = 0;
            while (i < tiles.size()) {
                final TileView first = tiles.get(i);
                final TileView second = !isWide(i) && i + 1 < tiles.size() && !isWide(i + 1) ? tiles.get(i + 1) : null;
                final int x = getPaddingLeft();
                first.layout(x, y, x + first.getMeasuredWidth(), y + first.getMeasuredHeight());
                if (second != null) {
                    final int x2 = x + first.getMeasuredWidth() + gap;
                    second.layout(x2, y, x2 + second.getMeasuredWidth(), y + second.getMeasuredHeight());
                }
                y += first.getMeasuredHeight() + gap;
                i += second != null ? 2 : 1;
            }
        }
    }
}
