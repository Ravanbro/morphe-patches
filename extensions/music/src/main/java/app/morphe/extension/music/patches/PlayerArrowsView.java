/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.extension.music.patches;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.Nullable;

import app.morphe.extension.music.settings.Settings;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;

/**
 * Hides the visual arrow indicators of the player while leaving the views and their touch
 * targets in place. Inflated from {@code watch_while_layout*.xml} by the Hide layout components
 * patch.
 */
@SuppressWarnings("unused")
public final class PlayerArrowsView extends View {

    private static final int COLLAPSE_BUTTON_ID =
            ResourceUtils.getIdentifier(ResourceType.ID, "player_collapse_button");
    private static final int PLAYER_PAGE_ID =
            ResourceUtils.getIdentifier(ResourceType.ID, "player_page");
    private static final int TITLE_ID =
            ResourceUtils.getIdentifier(ResourceType.ID, "title");

    public PlayerArrowsView(Context context) {
        super(context);
    }

    public PlayerArrowsView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        try {
            if (!Settings.HIDE_PLAYER_ARROWS.get()) {
                return;
            }

            View root = getRootView();
            View playerPage = root;
            View current = this;
            while (current.getParent() instanceof View parent) {
                if (parent.getId() == PLAYER_PAGE_ID) {
                    playerPage = parent;
                    break;
                }
                current = parent;
            }

            // The minimize arrow is a separate clickable view. Keep it and its touch area,
            // but make it invisible.
            if (COLLAPSE_BUTTON_ID != 0) {
                View collapseButton = playerPage.findViewById(COLLAPSE_BUTTON_ID);
                if (collapseButton != null) {
                    collapseButton.setAlpha(0f);
                }
            }

            // The arrow next to the song title is a compound drawable set by the app whenever
            // the title is bound. Clear it after every layout pass that sets it again.
            if (TITLE_ID != 0 && playerPage.findViewById(TITLE_ID) instanceof TextView title) {
                hideTitleArrow(title);
                title.addOnLayoutChangeListener((view, left, top, right, bottom,
                                                 oldLeft, oldTop, oldRight, oldBottom) ->
                        hideTitleArrow((TextView) view));
            }
        } catch (Exception ex) {
            Logger.printException(() -> "PlayerArrowsView attach failure", ex);
        }
    }

    private static void hideTitleArrow(TextView title) {
        Drawable[] drawables = title.getCompoundDrawablesRelative();
        if (drawables[0] == null && drawables[1] == null
                && drawables[2] == null && drawables[3] == null
                && title.getCompoundDrawablePadding() == 0) {
            return;
        }
        title.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0);
        title.setCompoundDrawablePadding(0);
    }
}
