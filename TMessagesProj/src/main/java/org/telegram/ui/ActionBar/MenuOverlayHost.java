package org.telegram.ui.ActionBar;

import android.graphics.RectF;
import android.view.View;

import androidx.annotation.Nullable;

import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;

public interface MenuOverlayHost {
    @Nullable
    BlurredBackgroundDrawable createMenuGlass(View owner);

    @Nullable
    BlurredBackgroundColorProvider getMenuGlassColorProvider();

    int getButtonsGlassBackgroundColor();

    @Nullable
    default BlurredBackgroundColorProvider getButtonsGlassColorProvider() {
        return null;
    }

    boolean hasMenuGlassStroke();

    void setMenuGlassFrostedProgress(float progress);

    boolean getMenuItemGlassRect(ActionBarMenuItem item, RectF out);

    @Nullable
    View getMenuView();

    @Nullable
    default View getMenuLiftedView() {
        return null;
    }

    default float getMenuLiftedShape(RectF out) {
        final View view = getMenuLiftedView();
        out.set(0, 0, view.getWidth(), view.getHeight());
        return 0;
    }

    default int getMenuLiftedClipTop() {
        return 0;
    }

    void setMenuOverlay(@Nullable SimpleActionBarMenuOverlay overlay, @Nullable ActionBarMenuItem item);

    @Nullable
    SimpleActionBarMenuOverlay getOpenMenuOverlay();

    @Nullable
    Theme.ResourcesProvider getMenuResourcesProvider();

    default View getMenuHostView() {
        return (View) this;
    }

    default boolean isMenuFromPillBelow() {
        return false;
    }

    default boolean isMenuAlignedStart() {
        return false;
    }

    default boolean isMenuCentered() {
        return false;
    }

    default boolean hasButtonGlass() {
        return true;
    }

    default int getMenuExtraBelow() {
        return 0;
    }

    default int getMenuMaxHeight() {
        return 0;
    }

    default int getMenuAnchorTint() {
        return 0;
    }

    default int getMenuDimAlpha() {
        return -1;
    }

    default int getMenuRise() {
        return 0;
    }

    default int getMenuShiftX() {
        return 0;
    }

    default int getMenuShiftY() {
        return 0;
    }

    default boolean isMenuContentFadeByShape() {
        return false;
    }
    default boolean keepsButtonGlassUnderMenu() {
        return false;
    }

    default boolean isMenuCentered(@Nullable ActionBarMenuItem item) {
        return false;
    }

    default boolean hasGlassUnderMenu(@Nullable ActionBarMenuItem item) {
        return true;
    }
}
