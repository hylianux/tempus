package com.eddyizm.tempus.tv;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.app.UiModeManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;

import java.util.ArrayList;
import java.util.List;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import androidx.media3.common.util.UnstableApi;

import com.eddyizm.tempus.R;
import com.eddyizm.tempus.ui.activity.MainActivity;
import com.eddyizm.tempus.ui.fragment.PlayerBottomSheetFragment;
import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.color.MaterialColors;

/** Remote-control support. Does nothing on phones and tablets. */
@OptIn(markerClass = UnstableApi.class)
public final class TvSupport {

    private TvSupport() {
    }

    private static Boolean tv;

    public static boolean isTv(Context context) {
        if (tv == null) tv = detectTv(context.getApplicationContext() != null ? context.getApplicationContext() : context);
        return tv;
    }

    private static boolean detectTv(Context context) {
        UiModeManager ui = (UiModeManager) context.getSystemService(Context.UI_MODE_SERVICE);
        PackageManager pm = context.getPackageManager();
        return (ui != null && ui.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION)
                || pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
                || pm.hasSystemFeature("amazon.hardware.fire_tv");
    }

    /** Takes a view out of D-pad focus on a TV, for a button that only repeats its row's long press. */
    public static void skipFocusOnTv(View view) {
        if (view != null && isTv(view.getContext())) view.setFocusable(false);
    }

    /** Text is scaled up this much on a TV, on top of the user's own font size setting. */
    private static final float TV_FONT_SCALE = 1.2f;

    /**
     * Wraps an activity's base context so that text is larger on a TV, read from across
     * the room. Call from attachBaseContext. Returns the context unchanged elsewhere.
     */
    public static Context wrap(Context base) {
        if (base == null || !isTv(base)) return base;
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.fontScale = config.fontScale * TV_FONT_SCALE;
        return base.createConfigurationContext(config);
    }

    public static void install(Application app) {
        if (!isTv(app)) return;

        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {
                if (activity instanceof FragmentActivity) {
                    ((FragmentActivity) activity).getSupportFragmentManager()
                            .registerFragmentLifecycleCallbacks(fragments, true);
                }
            }

            @Override
            public void onActivityPostCreated(@NonNull Activity activity, @Nullable Bundle state) {
                highlightFocus(activity.getWindow());
            }

            @Override
            public void onActivityStarted(@NonNull Activity activity) {
                // onActivityPostCreated only exists from API 29
                highlightFocus(activity.getWindow());
            }

            @Override public void onActivityResumed(@NonNull Activity activity) { }
            @Override public void onActivityPaused(@NonNull Activity activity) { }
            @Override public void onActivityStopped(@NonNull Activity activity) { }
            @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle out) { }
            @Override public void onActivityDestroyed(@NonNull Activity activity) { }
        });
    }

    private static final FragmentManager.FragmentLifecycleCallbacks fragments =
            new FragmentManager.FragmentLifecycleCallbacks() {
                @Override
                public void onFragmentStarted(@NonNull FragmentManager fm, @NonNull Fragment f) {
                    // Dialogs and popup sheets live in their own window
                    if (f instanceof DialogFragment) {
                        Dialog dialog = ((DialogFragment) f).getDialog();
                        if (dialog != null) highlightFocus(dialog.getWindow());
                    }
                }

                @Override
                public void onFragmentResumed(@NonNull FragmentManager fm, @NonNull Fragment f) {
                    // A new page: leave the mini player (or nothing) for the page itself
                    View view = f.getView();
                    if (view == null || f instanceof DialogFragment) return;
                    Activity activity = f.getActivity();
                    View host = activity != null ? activity.findViewById(R.id.nav_host_fragment) : null;
                    if (host == null || !isInside(host, view)) return;
                    view.postDelayed(() -> {
                        if (!view.isAttachedToWindow() || activity.isFinishing()) return;
                        if (activity instanceof MainActivity && ((MainActivity) activity).isBottomSheetExpanded()) return;
                        View focused = activity.getCurrentFocus();
                        View sheet = activity.findViewById(R.id.player_bottom_sheet);
                        boolean elsewhere = focused == null || isContainer(focused)
                                || (sheet != null && isInside(sheet, focused));
                        if (elsewhere) focusFirstVisible(view);
                    }, 400);
                }

                @Override
                public void onFragmentViewCreated(@NonNull FragmentManager fm, @NonNull Fragment f,
                                                  @NonNull View view, @Nullable Bundle state) {
                    if (f instanceof PlayerBottomSheetFragment && f.getActivity() instanceof MainActivity) {
                        setUpPlayer((MainActivity) f.getActivity(), view);
                    }
                }
            };

    // ---- Focus ring ----

    private static void highlightFocus(@Nullable Window window) {
        if (window == null) return;
        View decor = window.getDecorView();
        if (decor.getTag(R.id.tv_focus_installed) != null) return;
        decor.setTag(R.id.tv_focus_installed, Boolean.TRUE);

        final View[] marked = new View[1];
        final Drawable[] original = new Drawable[1];
        decor.getViewTreeObserver().addOnGlobalFocusChangeListener((oldFocus, newFocus) -> {
            if (marked[0] != null) {
                marked[0].setForeground(original[0]);
                marked[0] = null;
            }
            if (newFocus == null) return;
            if (oldFocus != null && !oldFocus.isAttachedToWindow()) {
                // The focused view went away (a new page opened) and the system handed the
                // focus to the mini player: give it to the new page once it is laid out
                View sheet = newFocus.getRootView().findViewById(R.id.player_bottom_sheet);
                View host = newFocus.getRootView().findViewById(R.id.nav_host_fragment);
                if (sheet != null && host != null && isInside(sheet, newFocus)) {
                    for (int delay : new int[]{300, 800}) {
                        host.postDelayed(() -> {
                            if (newFocus.isFocused() && sheet.getHeight() > 0
                                    && !(newFocus.getContext() instanceof MainActivity
                                    && ((MainActivity) newFocus.getContext()).isBottomSheetExpanded())) {
                                focusFirstVisible(host);
                            }
                        }, delay);
                    }
                }
            }
            if (oldFocus != null && inHiddenPage(newFocus)) {
                // Focus slipped into a ViewPager2 page that is off screen (the Podcast tab
                // beside Music, say). Stay put; going up reaches the tabs instead.
                newFocus.post(() -> {
                    if (!oldFocus.isAttachedToWindow()) return;
                    oldFocus.requestFocus();
                });
                return;
            }
            if (isContainer(newFocus)) {
                // A list or scroll view draws no ring of its own: pass the focus on to
                // something the user can see, or the remote seems to do nothing.
                newFocus.post(() -> forwardFocus(newFocus, oldFocus));
                return;
            }
            marked[0] = newFocus;
            original[0] = newFocus.getForeground();
            newFocus.setForeground(ring(newFocus));
            if (lastDirection == View.FOCUS_DOWN) collapseAppBarAbove(newFocus);
            // After the scroll that focus itself triggers has run
            newFocus.post(() -> keepClearOfMiniPlayer(newFocus));
            newFocus.postDelayed(() -> keepClearOfMiniPlayer(newFocus), 400);
        });
    }

    /**
     * Touch scrolling folds a page's big header (the artist picture, say) away, but moving
     * focus with the D-pad does not, which leaves the page a thin strip on a TV. Fold it
     * when the focus goes down into the page; Up at the top brings it back.
     */
    private static void collapseAppBarAbove(View focused) {
        if (insideAppBar(focused)) return;
        List<AppBarLayout> bars = new ArrayList<>();
        collect(focused.getRootView(), AppBarLayout.class, bars);
        for (AppBarLayout bar : bars) {
            if (bar.isShown() && bar.getTotalScrollRange() > 0 && !inHiddenPage(bar)
                    && bar.getParent() instanceof View && isInside((View) bar.getParent(), focused)) {
                bar.setExpanded(false, true);
            }
        }
    }

    /**
     * Scrolling brings a focused view onto the screen, but the mini player lies over the
     * bottom of the page: scroll on until the view sits above it.
     */
    private static void keepClearOfMiniPlayer(View focused) {
        if (!focused.isAttachedToWindow() || !focused.isFocused()) return;
        View sheet = focused.getRootView().findViewById(R.id.player_bottom_sheet);
        if (sheet == null || !sheet.isShown() || isInside(sheet, focused)) return;

        int[] at = new int[2];
        sheet.getLocationOnScreen(at);
        int sheetTop = at[1];
        focused.getLocationOnScreen(at);
        int bottom = at[1] + focused.getHeight();
        float dp = focused.getResources().getDisplayMetrics().density;
        int overlap = bottom - sheetTop + Math.round(8 * dp);
        if (overlap <= 0 || at[1] >= sheetTop + Math.round(8 * dp) && focused.getHeight() == 0) return;

        for (ViewParent p = focused.getParent(); p instanceof View; p = p.getParent()) {
            View v = (View) p;
            if ((v instanceof androidx.core.widget.NestedScrollView || v instanceof android.widget.ScrollView
                    || (v instanceof androidx.recyclerview.widget.RecyclerView && v.canScrollVertically(1)))
                    && v.canScrollVertically(1)) {
                if (v instanceof androidx.recyclerview.widget.RecyclerView) {
                    ((androidx.recyclerview.widget.RecyclerView) v).smoothScrollBy(0, overlap);
                } else {
                    v.scrollBy(0, overlap);
                }
                return;
            }
        }
    }

    private static boolean isContainer(View v) {
        String name = v.getClass().getName();
        return v instanceof androidx.recyclerview.widget.RecyclerView
                || v instanceof android.widget.ScrollView
                || v instanceof androidx.core.widget.NestedScrollView
                || name.contains("ComposeView");
    }

    private static Drawable ring(View v) {
        float dp = v.getResources().getDisplayMetrics().density;
        int color = MaterialColors.getColor(v, androidx.appcompat.R.attr.colorPrimary, Color.WHITE);
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(8 * dp);
        d.setStroke(Math.round(3 * dp), color);
        d.setColor(ColorUtils.setAlphaComponent(color, 48));
        return d;
    }

    // ---- Player sheet: keep focus on what is actually visible ----

    private static void setUpPlayer(MainActivity activity, View player) {
        // The cover is the way into the full player; a focusable bar around buttons confuses D-pad search
        player.findViewById(R.id.player_header_layout).setFocusable(false);
        View cover = player.findViewById(R.id.player_header_media_cover_image);
        cover.setFocusable(true);
        cover.setOnClickListener(v -> activity.expandBottomSheet());
        // The title sits right beside the buttons, so Left from them lands on it rather than
        // on the page above; it opens the full player too
        View title = player.findViewById(R.id.player_header_media_title_label);
        if (title != null) {
            title.setFocusable(true);
            title.setOnClickListener(v -> activity.expandBottomSheet());
        }
        player.findViewById(R.id.player_header_seek_bar).setFocusable(false);

        // The fragment can be created before the activity has finished wiring up the sheet
        player.post(() -> {
            if (activity.bottomSheetBehavior == null) return;
            activity.bottomSheetBehavior.addBottomSheetCallback(new BottomSheetBehavior.BottomSheetCallback() {
                private boolean wasExpanded = false;

                @Override
                public void onStateChanged(@NonNull View sheet, int state) {
                    applyFocusRules(activity, player);
                    if (state == BottomSheetBehavior.STATE_EXPANDED) {
                        wasExpanded = true;
                        focusLater(player, androidx.media3.ui.R.id.exo_play_pause);
                    } else if (state == BottomSheetBehavior.STATE_COLLAPSED) {
                        // Back from the full player: carry on from the mini player. When a
                        // track has just started, leave the focus in the list it came from.
                        if (wasExpanded) focusLater(player, R.id.player_header_media_title_label);
                        wasExpanded = false;
                    } else if (state == BottomSheetBehavior.STATE_HIDDEN) {
                        wasExpanded = false;
                    }
                }

                @Override
                public void onSlide(@NonNull View sheet, float offset) { }
            });
            player.getViewTreeObserver().addOnGlobalLayoutListener(() -> applyFocusRules(activity, player));
            applyFocusRules(activity, player);
        });
    }

    private static void focusLater(View root, int id) {
        root.postDelayed(() -> {
            View target = root.findViewById(id);
            if (target != null) target.requestFocus();
        }, 250);
    }

    private static void applyFocusRules(MainActivity activity, View player) {
        boolean expanded = activity.isBottomSheetExpanded();
        // Nothing playing: the sheet is hidden below the screen, and its buttons must not
        // catch the focus there
        boolean hidden = activity.bottomSheetBehavior != null
                && activity.bottomSheetBehavior.getState() == BottomSheetBehavior.STATE_HIDDEN;
        allow(player, !hidden);
        if (hidden) {
            allow(activity.findViewById(R.id.nav_host_fragment), true);
            allow(activity.findViewById(R.id.bottom_navigation), true);
            allow(activity.findViewById(R.id.nav_view), true);
            return;
        }
        View queue = player.findViewById(R.id.player_queue_compose_view);
        boolean queueOpen = queue != null && queue.getVisibility() == View.VISIBLE;

        allow(player.findViewById(R.id.player_body_layout), expanded);
        allow(player.findViewById(R.id.player_header_layout), !expanded);
        allow(player.findViewById(R.id.player_controller_container), !queueOpen);
        allow(activity.findViewById(R.id.nav_host_fragment), !expanded);
        allow(activity.findViewById(R.id.bottom_navigation), !expanded);
        allow(activity.findViewById(R.id.nav_view), !expanded);
    }

    private static void allow(@Nullable View view, boolean allowed) {
        if (!(view instanceof ViewGroup)) return;
        int wanted = allowed ? ViewGroup.FOCUS_AFTER_DESCENDANTS : ViewGroup.FOCUS_BLOCK_DESCENDANTS;
        ViewGroup group = (ViewGroup) view;
        if (group.getDescendantFocusability() != wanted) group.setDescendantFocusability(wanted);
    }


    // ---- Safe area ----

    /**
     * Extra padding, in pixels, that keeps content clear of the screen edges on a TV
     * (TV guidelines keep it about 5% in, as some sets crop the picture): horizontal, then
     * vertical. Zero on phones and tablets.
     */
    public static int[] safeAreaPadding(Context context) {
        if (!isTv(context)) return new int[]{0, 0};
        float dp = context.getResources().getDisplayMetrics().density;
        return new int[]{Math.round(24 * dp), Math.round(12 * dp)};
    }

    // ---- D-pad: where focus goes ----

    /** The direction of the last D-pad key, as a View.FOCUS_* constant. */
    private static int lastDirection = View.FOCUS_DOWN;
    /** Forwards since the last key press: stops two empty lists passing focus back and forth. */
    private static int forwards = 0;

    private static void forwardFocus(View container, @Nullable View from) {
        if (!container.isFocused() || forwards++ > 4) return;

        // Focus that left a child of this list (nothing further that way inside it) carries
        // on past the list; focus that arrived from outside goes into it.
        boolean leaving = from != null && isInside(container, from);
        if (!leaving && container instanceof ViewGroup) {
            ArrayList<View> inside = new ArrayList<>();
            ((ViewGroup) container).addFocusables(inside, lastDirection, View.FOCUSABLES_ALL);
            for (View candidate : inside) {
                if (candidate != container && !isContainer(candidate) && candidate.isShown()
                        && candidate.requestFocus(lastDirection)) {
                    return;
                }
            }
        }

        View next = container.focusSearch(lastDirection);
        if (next != null && next != container && !(leaving && isInside(container, next))) {
            next.requestFocus(lastDirection);
        } else if (leaving && lastDirection == View.FOCUS_UP && from.requestFocus()) {
            revealAppBar(from);
        } else if (leaving) {
            from.requestFocus();
        }
    }

    private static boolean insideToolbar(View view) {
        for (ViewParent p = view.getParent(); p instanceof View; p = p.getParent()) {
            if (p instanceof androidx.appcompat.widget.Toolbar) return true;
        }
        return false;
    }

    private static boolean insideAppBar(View view) {
        for (ViewParent p = view.getParent(); p instanceof View; p = p.getParent()) {
            if (p instanceof AppBarLayout) return true;
        }
        return false;
    }

    /** Whether the view sits in a ViewPager2 page other than the one on screen. */
    private static boolean inHiddenPage(View view) {
        View child = view;
        for (ViewParent p = view.getParent(); p instanceof View; p = p.getParent()) {
            if (p instanceof androidx.recyclerview.widget.RecyclerView
                    && p.getParent() instanceof androidx.viewpager2.widget.ViewPager2) {
                androidx.viewpager2.widget.ViewPager2 pager = (androidx.viewpager2.widget.ViewPager2) p.getParent();
                androidx.recyclerview.widget.RecyclerView.LayoutManager layout =
                        ((androidx.recyclerview.widget.RecyclerView) p).getLayoutManager();
                View current = layout != null ? layout.findViewByPosition(pager.getCurrentItem()) : null;
                return current != null && current != child;
            }
            child = (View) p;
        }
        return false;
    }

    private static boolean isInside(View parent, View view) {
        for (View v = view; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            if (v == parent) return true;
        }
        return false;
    }

    private static int direction(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP: return View.FOCUS_UP;
            case KeyEvent.KEYCODE_DPAD_DOWN: return View.FOCUS_DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT: return View.FOCUS_LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return View.FOCUS_RIGHT;
            default: return 0;
        }
    }

    /**
     * Up with nothing above the focused view but a toolbar that has scrolled away: scroll
     * the page back to its top, bring the toolbar back and move into it, since the D-pad
     * cannot reach a collapsed app bar otherwise. Returns whether there was a toolbar.
     */
    private static boolean revealAppBar(View focused) {
        List<AppBarLayout> bars = new ArrayList<>();
        collect(focused.getRootView(), AppBarLayout.class, bars);
        AppBarLayout target = null;
        for (AppBarLayout bar : bars) {
            if (bar.isShown() && !inHiddenPage(bar)) {
                target = bar;
                break;
            }
        }
        if (target == null) return false;

        for (ViewParent p = focused.getParent(); p instanceof View; p = p.getParent()) {
            if (p instanceof androidx.core.widget.NestedScrollView) {
                ((androidx.core.widget.NestedScrollView) p).smoothScrollTo(0, 0);
            } else if (p instanceof android.widget.ScrollView) {
                ((android.widget.ScrollView) p).smoothScrollTo(0, 0);
            }
        }
        target.setExpanded(true, true);

        final AppBarLayout bar = target;
        focused.postDelayed(() -> {
            if (!focused.isFocused()) return;
            // The lowest row of the bar (the tabs, if any), nearest the focused view
            int[] at = new int[2];
            focused.getLocationOnScreen(at);
            int x = at[0] + focused.getWidth() / 2;
            // Walked by hand: the bar's addFocusables comes back empty
            ArrayList<View> inBar = new ArrayList<>();
            collect(bar, View.class, inBar);
            View best = null;
            int bestBottom = Integer.MIN_VALUE, bestDistance = Integer.MAX_VALUE;
            for (View candidate : inBar) {
                if (candidate == bar || !candidate.isFocusable() || !candidate.isShown()
                        || isContainer(candidate) || candidate instanceof android.widget.HorizontalScrollView) {
                    continue;
                }
                candidate.getLocationOnScreen(at);
                int bottom = at[1] + candidate.getHeight();
                int distance = Math.abs(at[0] + candidate.getWidth() / 2 - x);
                if (bottom > bestBottom || (bottom == bestBottom && distance < bestDistance)) {
                    best = candidate;
                    bestBottom = bottom;
                    bestDistance = distance;
                }
            }
            if (best != null) best.requestFocus();
        }, 250);
        return true;
    }

    /** Focuses the visible item nearest the top left of the page, or else of the window. */
    private static boolean recoverFocus(Activity activity) {
        View page = activity.findViewById(R.id.nav_host_fragment);
        if (page != null && page.isShown() && focusFirstVisible(page)) return true;
        return focusFirstVisible(activity.getWindow().getDecorView());
    }

    private static boolean focusFirstVisible(View root) {
        unblockFocus(root.getRootView());
        ArrayList<View> views = new ArrayList<>();
        collect(root, View.class, views);
        android.graphics.Rect rect = new android.graphics.Rect();
        View best = null;
        long bestScore = Long.MAX_VALUE;
        for (View v : views) {
            if (!v.isFocusable() || isContainer(v) || !v.isShown() || inHiddenPage(v)
                    || !v.getGlobalVisibleRect(rect)) {
                continue;
            }
            // Page content before the toolbar above it
            long score = (insideAppBar(v) || insideToolbar(v) ? 1L << 40 : 0) + (long) rect.top * 10000 + rect.left;
            if (score < bestScore) {
                best = v;
                bestScore = score;
            }
        }
        return best != null && best.requestFocus();
    }

    /**
     * App bars and toolbars set touchscreenBlocksFocus, so on a device that reports a
     * touchscreen (the TV emulator, and many TV boxes) the D-pad can never move into them.
     */
    private static void unblockFocus(View view) {
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        if (group.getTouchscreenBlocksFocus()) group.setTouchscreenBlocksFocus(false);
        for (int i = 0; i < group.getChildCount(); i++) unblockFocus(group.getChildAt(i));
    }

    private static <T> void collect(View view, Class<T> type, List<T> out) {
        if (type.isInstance(view)) out.add(type.cast(view));
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), type, out);
        }
    }

    /**
     * D-pad and menu key handling. Call first from the activity's dispatchKeyEvent; returns
     * true when the event was used up.
     */
    public static boolean handleKey(Activity activity, KeyEvent event) {
        if (!isTv(activity)) return false;

        int direction = direction(event.getKeyCode());
        if (direction != 0 && event.getAction() == KeyEvent.ACTION_DOWN) {
            unblockFocus(activity.getWindow().getDecorView());
            lastDirection = direction;
            if (activity.getCurrentFocus() == null && recoverFocus(activity)) {
                // Nothing had the focus (a list recycled the focused row, say), so the
                // remote seemed dead: this key brought it back instead of moving
                return true;
            }
            View current = activity.getCurrentFocus();
            if (current != null && isContainer(current)) {
                // A list or scroll view kept the focus (an empty page): it would only try to
                // scroll, so move on from it the way the key points
                forwardFocus(current, null);
                // Nothing that way either: anything the user can see beats a dead remote
                if (activity.getCurrentFocus() == current) recoverFocus(activity);
                if (activity.getCurrentFocus() != current) return true;
            }
            forwards = 0;
            if (direction == View.FOCUS_UP) {
                View focused = activity.getCurrentFocus();
                if (focused != null && !insideAppBar(focused)) {
                    View next = focused.focusSearch(View.FOCUS_UP);
                    // Leaving the page for its app bar: the scroll view would only try to
                    // scroll, which the collapsed bar swallows, so do it here
                    if ((next == null || next == focused || inHiddenPage(next) || insideAppBar(next))
                            && revealAppBar(focused)) {
                        return true;
                    }
                }
            }
            return false;
        }

        return handleMenuKey(activity, event);
    }

    // ---- Menu button = long press ----

    public static boolean handleMenuKey(Activity activity, KeyEvent event) {
        if (event.getKeyCode() != KeyEvent.KEYCODE_MENU || !isTv(activity)) return false;
        View focused = activity.getCurrentFocus();
        if (focused == null) return false;
        if (event.getAction() == KeyEvent.ACTION_UP) focused.performLongClick();
        return true;
    }
}
