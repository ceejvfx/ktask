package com.cjd.ktaskzj;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * K-Task's modern dialog (v0.17, modeled on Wake's
 * WakeDialog): a custom Dialog with a 24dp rounded card,
 * stacked full-width pill buttons and a dimmed background
 * — no stock AlertDialog look anywhere. Colors resolve
 * from the app theme attrs, so light/dark and every accent
 * work. Long content scrolls inside the card (capped at
 * ~55% of the screen height) while the title and buttons
 * stay pinned. Back and a tap outside dismiss; dismissing
 * never cancels work already running.
 */
public final class CjDialog {

    public enum Style { PRIMARY, SOFT, DESTRUCTIVE }

    public static final class Button {
        public final String text;
        public final Style style;
        public final Runnable onClick;
        /** True (default): tapping dismisses the dialog. */
        public boolean dismiss = true;

        public Button(String text, Style style, Runnable onClick) {
            this.text = text;
            this.style = style;
            this.onClick = onClick;
        }

        /** The dialog stays up after the tap (e.g. a download
         *  starts inside it). */
        public Button keepOpen() { dismiss = false; return this; }
    }

    /** One tappable row of a list dialog. */
    public static final class Item {
        public final String text;
        public final boolean destructive;
        public final Runnable onClick;

        public Item(String text, boolean destructive, Runnable onClick) {
            this.text = text;
            this.destructive = destructive;
            this.onClick = onClick;
        }
    }

    /** The shown dialog plus its button views, so a caller
     *  can relabel or disable buttons while it is up (the
     *  update popup's download state). */
    public static final class Handle {
        public final Dialog dialog;
        public final TextView[] buttons;

        private Handle(Dialog dialog, TextView[] buttons) {
            this.dialog = dialog;
            this.buttons = buttons;
        }

        public void setButtonText(int index, String text) {
            if (index >= 0 && index < buttons.length) {
                buttons[index].setText(text);
            }
        }

        public void setButtonEnabled(int index, boolean enabled) {
            if (index < 0 || index >= buttons.length) return;
            TextView b = buttons[index];
            b.setEnabled(enabled);
            b.setClickable(enabled);
            b.setAlpha(enabled ? 1f : 0.45f);
        }
    }

    private CjDialog() {}

    /** Title + plain text body + stacked buttons. */
    public static Handle showMessage(Activity activity, String title,
                                     CharSequence body, Button... buttons) {
        return show(activity, title, bodyView(activity, body), buttons);
    }

    /** Title + tappable rows (no buttons; Back or a tap
     *  outside leaves without picking). */
    public static Handle showList(Activity activity, String title,
                                  Item... items) {
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        int ink = attr(activity, R.attr.appInk, Color.BLACK);
        int error = attr(activity, R.attr.appError, 0xFFE5484D);
        int line = attr(activity, R.attr.appLine, 0xFFDCDCE0);
        final Dialog[] holder = new Dialog[1];
        for (int i = 0; i < items.length; i++) {
            final Item item = items[i];
            if (i > 0) {
                View divider = new View(activity);
                divider.setBackgroundColor(line);
                rows.addView(divider, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 1)));
            }
            TextView row = new TextView(activity);
            row.setText(item.text);
            row.setTextSize(16);
            row.setTextColor(item.destructive ? error : ink);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(activity, 4), dp(activity, 14),
                    dp(activity, 4), dp(activity, 14));
            row.setBackgroundResource(selectableBackground(activity));
            row.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                if (item.onClick != null) item.onClick.run();
            });
            UiAnim.pressable(row);
            rows.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        Handle handle = show(activity, title, rows);
        holder[0] = handle.dialog;
        return handle;
    }

    /** Title + any content view + stacked buttons. Content
     *  that is not already a ScrollView is wrapped in one
     *  capped at ~55% of the screen height. */
    public static Handle show(Activity activity, String title,
                              View content, Button... buttons) {
        View body = content;
        if (body != null && !(body instanceof ScrollView)) {
            ScrollView scroll = cappedScrollView(activity, 0.55f);
            scroll.addView(body, new ScrollView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            body = scroll;
        }
        return build(activity, title, body, buttons);
    }

    /** Like show(), but the content is placed as-is: the
     *  caller manages its own scrolling and pinned parts
     *  (the update popup keeps its progress pinned). */
    public static Handle showPinned(Activity activity, String title,
                                    View content, Button... buttons) {
        return build(activity, title, content, buttons);
    }

    /** Long dialog text in a capped ScrollView, 15sp. */
    public static View bodyView(Activity activity, CharSequence body) {
        ScrollView scroll = cappedScrollView(activity, 0.55f);
        TextView text = new TextView(activity);
        text.setText(body);
        text.setTextSize(15);
        text.setTextColor(attr(activity, R.attr.appInkSoft, 0xFF636366));
        text.setLineSpacing(0f, 1.15f);
        scroll.addView(text, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    /** A ScrollView whose height never passes the given
     *  fraction of the screen, so a long body scrolls
     *  inside its card instead of pushing the title or
     *  buttons off screen. */
    public static ScrollView cappedScrollView(final Activity activity,
                                              final float fraction) {
        return new ScrollView(activity) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int max = (int) (getResources().getDisplayMetrics()
                        .heightPixels * fraction);
                super.onMeasure(widthSpec, View.MeasureSpec
                        .makeMeasureSpec(max, View.MeasureSpec.AT_MOST));
            }
        };
    }

    private static Handle build(Activity activity, String title,
                                View content, Button... buttons) {
        int ink = attr(activity, R.attr.appInk, Color.BLACK);
        int accentInk = attr(activity, R.attr.appAccentInk, Color.WHITE);
        int error = attr(activity, R.attr.appError, 0xFFE5484D);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.card_bg);
        root.setPadding(dp(activity, 22), dp(activity, 20),
                dp(activity, 22), dp(activity, 16));

        if (title != null && !title.isEmpty()) {
            TextView t = new TextView(activity);
            t.setText(title);
            t.setTextSize(19);
            t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            t.setTextColor(ink);
            root.addView(t, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (content != null) {
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.topMargin = dp(activity, 10);
            root.addView(content, clp);
        }

        final Dialog dialog = new Dialog(activity);
        TextView[] buttonViews = new TextView[buttons.length];
        for (int i = 0; i < buttons.length; i++) {
            final Button b = buttons[i];
            TextView btn = new TextView(activity);
            btn.setText(b.text);
            btn.setTextSize(16);
            btn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            btn.setGravity(Gravity.CENTER);
            btn.setPadding(dp(activity, 14), dp(activity, 13),
                    dp(activity, 14), dp(activity, 13));
            switch (b.style) {
                case PRIMARY:
                    btn.setBackgroundResource(R.drawable.btn_primary);
                    btn.setTextColor(accentInk);
                    break;
                case DESTRUCTIVE:
                    btn.setBackgroundResource(R.drawable.btn_soft);
                    btn.setTextColor(error);
                    break;
                default:
                    btn.setBackgroundResource(R.drawable.btn_soft);
                    btn.setTextColor(ink);
                    break;
            }
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.topMargin = dp(activity, 10);
            root.addView(btn, blp);
            btn.setOnClickListener(v -> {
                if (b.dismiss) dialog.dismiss();
                if (b.onClick != null) b.onClick.run();
            });
            UiAnim.pressable(btn);
            buttonViews[i] = btn;
        }

        dialog.setContentView(root);
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(0.5f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            int screenW = activity.getResources()
                    .getDisplayMetrics().widthPixels;
            int width = Math.min(dp(activity, 420),
                    (int) (screenW * 0.9f));
            w.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            w.setWindowAnimations(android.R.style.Animation_Dialog);
        }
        dialog.show();
        return new Handle(dialog, buttonViews);
    }

    private static int selectableBackground(Activity a) {
        TypedValue tv = new TypedValue();
        return a.getTheme().resolveAttribute(
                android.R.attr.selectableItemBackground, tv, true)
                ? tv.resourceId : 0;
    }

    private static int attr(Activity a, int attrId, int fallback) {
        TypedValue tv = new TypedValue();
        return a.getTheme().resolveAttribute(attrId, tv, true)
                ? tv.data : fallback;
    }

    private static int dp(Activity a, int v) {
        return Math.round(v * a.getResources()
                .getDisplayMetrics().density);
    }
}
