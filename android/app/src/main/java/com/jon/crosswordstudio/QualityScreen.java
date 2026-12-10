package com.jon.crosswordstudio;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONObject;

/**
 * Puzzle Quality (CrossStudio 1.1): one compact overview that normally fits a portrait phone
 * screen. Seven rows, each with a state (a symbol and a tone), a count and a few words; open issues
 * of highest priority come first. Tapping a row opens its details and actions in place. All states,
 * counts and texts come from {@link QualityOverview}, which host tests cover; this class only draws
 * them and passes actions to the host. There is no overall score.
 */
public final class QualityScreen extends LinearLayout {
    /** Receives the engine's answer; failed means the command could not run. */
    public interface Reviewed { void result(JSONObject review, boolean failed); }

    public interface Host {
        void back();
        void showEntry(Puzzle.Entry entry);
        void openClue(Puzzle.Entry entry);
        void openAllClues();
        void improveAround(Puzzle.Entry entry);
        void improveFill();
        /** Adds these allowances to the puzzle and saves. The screen then asks for a new review. */
        void allowRepeat(List<String> keys);
        /** Removes these allowances from the puzzle and saves. The screen then asks for a new review. */
        void stopAllowing(List<String> keys);
        /** Saves one dismissed advisory key with the puzzle. The screen redraws itself. */
        void dismiss(String key);
        /** Forgets these dismissed advisory keys of the puzzle and saves. The screen redraws itself. */
        void undismiss(List<String> keys);
        /** Forgets every dismissed advisory of the puzzle. The screen redraws itself. */
        void undismissAll();
        void submission();
        void themes();
        /** The puzzle's vocabulary settings as every search sends them (FillSettings.engineOptions). */
        JSONObject engineOptions() throws Exception;
        /**
         * Runs one read-only engine command (built by {@link QualityOverview#request}) and calls
         * back on the main thread with its answer; failed, with a null answer, when it could not run.
         */
        void ask(JSONObject command, Reviewed done);
        /**
         * Rows for Theme and Required Words that other features supply (missing theme answers,
         * unplaced required words): see {@link QualityOverview.Input#themeRows}.
         */
        default List<QualityOverview.Item> themeRows() { return Collections.emptyList(); }
        /**
         * A few words for that row's summary, such as "5 required words". Without one, the summary
         * counts the open rows supplied ("1 to fix", "2 to finish").
         */
        default String themeNote() { return null; }
    }

    // The header bar keeps the app's own colors; everything drawn on the page follows Appearance (clue and review views).
    private static final int BAR = 0xff132d32;
    private final Appearance colors = Appearance.of(getContext());
    private final int INK = colors.clueText, PAPER = colors.clueBackground, TEAL = colors.clueTint(0xff16736b), MUTED = colors.clueTint(0xff546569), AMBER = colors.clueTint(0xff855b14);
    private final int RED = colors.clueTint(0xff9b2c1f), BLUE = colors.clueTint(0xff345c8c), CARD = colors.clueSurface(0xffffffff);
    private final int GREEN_TINT = colors.clueSurface(0xffd3ebe6), AMBER_TINT = colors.clueSurface(0xfffae2a3), RED_TINT = colors.clueSurface(0xfff6d0c4), NEUTRAL_TINT = colors.clueSurface(0xffe4e8e3), LINE = colors.clueSurface(0xffe1e5df), CHIP = colors.clueSurface(0xffeef2ed);
    private static final List<String> USUAL_ORDER = Arrays.asList(QualityOverview.GRID, QualityOverview.PANGRAM, QualityOverview.REPEATS, QualityOverview.FILL,
        QualityOverview.THEME, QualityOverview.CLUES, QualityOverview.PUBLISHER);
    /** How long the first answer may take before the rows are shown without it. */
    private static final long PATIENCE_MS = 700;

    private final Host host; private final Puzzle p; private final LinearLayout body;
    private final FillSettings.Resolved rules; private final SubmissionProfiles.Report preflight; private final SubmissionProfiles.Publisher publisher;
    private QualityOverview.Review state = QualityOverview.Review.PENDING;
    private JSONObject review;
    private final Set<String> expanded = new HashSet<>(), settledOpen = new HashSet<>();
    /** Row order, decided once per visit so that rows do not move while they are being worked on. */
    private List<String> order;
    private int serial;
    private boolean rendered, touched;
    private final Runnable renderWithoutAnswer = new Runnable() { public void run() { if (!rendered) render(null); } };

    public QualityScreen(Context context, Puzzle puzzle, FillSettings.Resolved rules, SubmissionProfiles.Publisher publisher, SubmissionProfiles.Report preflight, Host host) {
        super(context); this.host = host; this.p = puzzle; this.rules = rules; this.publisher = publisher; this.preflight = preflight;
        setOrientation(VERTICAL); setBackgroundColor(PAPER); setFitsSystemWindows(true);
        LinearLayout header = row(); header.setPadding(dp(10), dp(4), dp(10), dp(4)); header.setBackgroundColor(BAR);
        Button back = button("‹ Grid", new Runnable() { public void run() { QualityScreen.this.host.back(); } }); back.setTextColor(0xffffffff); header.addView(back, new LayoutParams(dp(80), dp(48)));
        TextView title = label("Puzzle quality", 20, 0xffffffff); title.setTypeface(null, Typeface.BOLD); title.setAccessibilityHeading(true); header.addView(title, new LayoutParams(0, -2, 1)); addView(header);
        ScrollView scroll = new ScrollView(context); body = new LinearLayout(context); body.setOrientation(VERTICAL); body.setPadding(dp(10), dp(8), dp(10), dp(16));
        scroll.addView(body); addView(scroll, new LayoutParams(-1, 0, 1));
        body.addView(label("Checking…", 14, MUTED));
    }

    /**
     * Asks the engine about the grid as it is now. What is on screen stays until the answer
     * arrives; an answer to an earlier request is ignored. Nothing is asked when nothing needs
     * checking (a partly filled grid with the repeat rule off).
     */
    public void refresh() {
        final int mine = ++serial;
        JSONObject command;
        try { command = QualityOverview.request(input()); } catch (Exception error) { show(null, true); return; }
        if (command == null) { show(null, false); return; }
        if (!rendered) { removeCallbacks(renderWithoutAnswer); postDelayed(renderWithoutAnswer, PATIENCE_MS); }
        host.ask(command, new Reviewed() { public void result(JSONObject result, boolean failed) { if (mine == serial) show(result, failed); } });
    }

    /** Shows the engine's answer; failed means the review could not run. */
    public void show(JSONObject result, boolean failed) {
        removeCallbacks(renderWithoutAnswer);
        review = result; state = failed ? QualityOverview.Review.FAILED : QualityOverview.Review.READY;
        render(null);
    }

    /** Everything the model is computed from, as it stands now. */
    private QualityOverview.Input input() throws Exception {
        QualityOverview.Input in = new QualityOverview.Input();
        in.puzzle = p; in.rules = rules; in.publisher = publisher; in.preflight = preflight; in.reviewState = state; in.review = review;
        in.themeRows = host.themeRows(); in.themeNote = host.themeNote(); in.options = host.engineOptions();
        return in;
    }

    @Override protected void onDetachedFromWindow() { removeCallbacks(renderWithoutAnswer); super.onDetachedFromWindow(); }

    /** Rebuilds the rows from the model. focus names the row a screen reader should return to. */
    private void render(final String focus) {
        rendered = true;
        QualityOverview.Input in;
        try { in = input(); } catch (Exception error) { in = new QualityOverview.Input(); in.puzzle = p; in.rules = rules; in.publisher = publisher; in.preflight = preflight; in.reviewState = QualityOverview.Review.FAILED; }
        QualityOverview overview = QualityOverview.build(in);
        // Open issues first. The order is fixed once the first answer is in, or as soon as a row is
        // opened, so that rows never move under a finger.
        boolean pending = state == QualityOverview.Review.PENDING;
        List<String> ids = order != null ? order : pending || touched ? USUAL_ORDER : overview.order();
        if (order == null && (!pending || touched)) order = ids;
        body.removeAllViews();
        View focused = null;
        for (String id : ids) {
            QualityOverview.Category c = overview.category(id); if (c == null) continue;
            View card = card(c);
            LayoutParams lp = new LayoutParams(-1, -2); lp.setMargins(0, dp(2), 0, dp(2)); body.addView(card, lp);
            if (id.equals(focus)) focused = ((ViewGroup) card).getChildAt(0);
        }
        if (overview.dismissed > 0) {
            Flow footer = new Flow(getContext(), dp(8), 0); footer.setPadding(dp(10), dp(6), dp(10), 0);
            TextView count = label(QualityOverview.count(overview.dismissed, "dismissed advisory", "dismissed advisories"), 13, MUTED); count.setGravity(Gravity.CENTER_VERTICAL); count.setMinHeight(dp(48));
            footer.addView(count);
            footer.addView(button("Show again", new Runnable() { public void run() { host.undismissAll(); render(null); } }));
            body.addView(footer);
        }
        if (focused != null) { final View target = focused; post(new Runnable() { public void run() { target.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null); } }); }
    }

    private View card(final QualityOverview.Category c) {
        final boolean open = expanded.contains(c.id);
        LinearLayout card = new LinearLayout(getContext()); card.setOrientation(VERTICAL); card.setBackgroundColor(CARD);
        LinearLayout head = row(); head.setPadding(dp(10), dp(8), dp(6), dp(8)); head.setMinimumHeight(dp(56));
        head.addView(badge(c.state, 28), new LayoutParams(dp(28), dp(28)));
        LinearLayout text = new LinearLayout(getContext()); text.setOrientation(VERTICAL);
        TextView title = label(c.title, 16, INK); title.setTypeface(null, Typeface.BOLD); text.addView(title);
        if (!c.summary.isEmpty()) text.addView(label(c.summary, 13, MUTED));
        LayoutParams tp = new LayoutParams(0, -2, 1); tp.setMargins(dp(10), 0, dp(6), 0); head.addView(text, tp);
        TextView chevron = label("›", 22, MUTED); chevron.setGravity(Gravity.CENTER); chevron.setRotation(open ? 90 : 0); head.addView(chevron, new LayoutParams(dp(24), -2));
        TypedValue ripple = new TypedValue();
        if (getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true) && ripple.resourceId != 0) head.setBackgroundResource(ripple.resourceId);
        head.setFocusable(true); head.setClickable(true); head.setAccessibilityHeading(true);
        head.setContentDescription(c.spoken() + ". " + (open ? "Expanded" : "Collapsed"));
        head.setOnClickListener(new OnClickListener() { public void onClick(View v) { touched = true; if (!expanded.remove(c.id)) expanded.add(c.id); render(c.id); } });
        card.addView(head);
        if (open) card.addView(panel(c));
        return card;
    }

    /** The drill-down of one row: open items, then satisfied checks and statistics behind one more tap. */
    private View panel(final QualityOverview.Category c) {
        LinearLayout panel = new LinearLayout(getContext()); panel.setOrientation(VERTICAL); panel.setPadding(dp(12), 0, dp(10), dp(8));
        for (QualityOverview.Item item : c.items) panel.addView(item(c, item));
        boolean showSettled = !c.hidesSettled() || settledOpen.contains(c.id);
        if (c.hidesSettled()) {
            Button more = button((showSettled ? "Hide" : "Show") + " passed checks and statistics (" + c.settled.size() + ")", new Runnable() {
                public void run() { if (!settledOpen.remove(c.id)) settledOpen.add(c.id); render(c.id); } });
            more.setTextColor(MUTED); more.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            panel.addView(divider()); panel.addView(more, new LayoutParams(-1, -2));
        }
        if (showSettled) for (QualityOverview.Item item : c.settled) panel.addView(item(c, item));
        if (!c.actions.isEmpty()) {
            Flow actions = new Flow(getContext(), dp(6), 0);
            for (QualityOverview.Action a : c.actions) actions.addView(action(c, a));
            panel.addView(divider()); panel.addView(actions);
        }
        return panel;
    }

    private View item(QualityOverview.Category c, QualityOverview.Item item) {
        LinearLayout box = new LinearLayout(getContext()); box.setOrientation(VERTICAL);
        box.addView(divider());
        LinearLayout line = new LinearLayout(getContext()); line.setOrientation(HORIZONTAL); line.setPadding(0, dp(6), 0, dp(2));
        if (item.state != null) { LayoutParams bp = new LayoutParams(dp(20), dp(20)); bp.setMargins(0, dp(1), dp(8), 0); line.addView(badge(item.state, 20), bp); }
        else line.addView(new View(getContext()), new LayoutParams(dp(28), dp(1)));
        LinearLayout text = new LinearLayout(getContext()); text.setOrientation(VERTICAL);
        TextView title = label(item.title, 14, INK);
        title.setContentDescription((item.state == null ? "" : item.stateWord() + ": ") + item.title);
        text.addView(title);
        text.addView(label(item.basis.label + (item.detail.isEmpty() ? "" : " · " + item.detail), 12, item.basis == QualityOverview.Basis.PUBLISHER ? BLUE : MUTED));
        line.addView(text, new LayoutParams(0, -2, 1));
        box.addView(line);
        if (!item.refs.isEmpty()) {
            Flow chips = new Flow(getContext(), dp(6), 0); chips.setPadding(dp(28), 0, 0, 0);
            for (QualityOverview.Ref ref : item.refs) chips.addView(chip(ref));
            if (item.moreRefs > 0) { TextView more = label("+" + item.moreRefs + " more", 13, MUTED); more.setGravity(Gravity.CENTER_VERTICAL); more.setMinHeight(dp(48)); chips.addView(more); }
            box.addView(chips);
        }
        if (!item.actions.isEmpty()) {
            Flow actions = new Flow(getContext(), dp(6), 0); actions.setPadding(dp(24), 0, 0, 0);
            for (QualityOverview.Action a : item.actions) actions.addView(action(c, a));
            box.addView(actions);
        }
        return box;
    }

    /** An answer: its number, direction and letters. Tapping goes to it on the grid, or to its clue. */
    private View chip(final QualityOverview.Ref ref) {
        TextView chip = label(ref.text(), 13, TEAL); chip.setTypeface(null, Typeface.BOLD); chip.setGravity(Gravity.CENTER_VERTICAL);
        // A 48 dp touch target around a 40 dp shape, so a dense list of answers stays easy to hit.
        chip.setMinHeight(dp(48));
        GradientDrawable shape = new GradientDrawable(); shape.setColor(CHIP); shape.setCornerRadius(dp(8)); chip.setBackground(new InsetDrawable(shape, 0, dp(4), 0, dp(4)));
        // After the background: an inset background replaces the padding with its insets.
        chip.setPadding(dp(10), dp(4), dp(10), dp(4));
        final Puzzle.Entry entry = entry(ref);
        chip.setContentDescription(ref.spoken() + (ref.clue ? ". Open clue" : ". Show in grid"));
        if (entry != null) {
            chip.setFocusable(true); chip.setClickable(true);
            chip.setOnClickListener(new OnClickListener() { public void onClick(View v) { if (ref.clue) host.openClue(entry); else host.showEntry(entry); } });
        }
        return chip;
    }

    private Button action(final QualityOverview.Category c, final QualityOverview.Action a) {
        return button(a.label, new Runnable() { public void run() { perform(c, a); } });
    }

    private void perform(QualityOverview.Category c, QualityOverview.Action a) {
        switch (a.kind) {
            case IMPROVE_AROUND: { Puzzle.Entry e = a.ref == null ? null : entry(a.ref); if (e != null) host.improveAround(e); break; }
            case IMPROVE_FILL: host.improveFill(); break;
            case ALLOW: host.allowRepeat(a.keys); refresh(); break;
            case STOP_ALLOWING: host.stopAllowing(a.keys); refresh(); break;
            case DISMISS: host.dismiss(a.keys.get(0)); render(c.id); break;
            case RESTORE_DISMISSED: if (a.keys.isEmpty()) host.undismissAll(); else host.undismiss(a.keys); render(c.id); break;
            case ALL_CLUES: host.openAllClues(); break;
            case THEMES: host.themes(); break;
            case SUBMISSION: host.submission(); break;
            case RETRY: state = QualityOverview.Review.PENDING; review = null; render(c.id); refresh(); break;
            default: if (a.run != null) a.run.run();
        }
    }

    private Puzzle.Entry entry(QualityOverview.Ref ref) {
        for (Puzzle.Entry e : p.entries()) if (e.number == ref.number && e.across == ref.across) return e;
        return null;
    }

    /** The state as a shape on a tint: the symbol carries the meaning, the color repeats it. */
    private TextView badge(CheckState state, int size) {
        TextView t = new TextView(getContext()); t.setText(state.symbol); t.setGravity(Gravity.CENTER); t.setTypeface(null, Typeface.BOLD); t.setIncludeFontPadding(false);
        // Sized in dp like an icon, so a large font setting cannot push the symbol out of its circle.
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size * 0.55f);
        CheckState.Tone tone = state.tone;
        t.setTextColor(tone == CheckState.Tone.RED ? RED : tone == CheckState.Tone.AMBER ? AMBER : tone == CheckState.Tone.GREEN ? TEAL : MUTED);
        GradientDrawable circle = new GradientDrawable(); circle.setShape(GradientDrawable.OVAL);
        circle.setColor(tone == CheckState.Tone.RED ? RED_TINT : tone == CheckState.Tone.AMBER ? AMBER_TINT : tone == CheckState.Tone.GREEN ? GREEN_TINT : NEUTRAL_TINT);
        t.setBackground(circle); t.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return t;
    }

    private View divider() { View v = new View(getContext()); v.setBackgroundColor(LINE); v.setLayoutParams(new LayoutParams(-1, Math.max(1, dp(1) / 2))); return v; }
    private LinearLayout row() { LinearLayout r = new LinearLayout(getContext()); r.setOrientation(HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL); return r; }
    private TextView label(String value, int size, int color) { TextView t = new TextView(getContext()); t.setText(value); t.setTextSize(size); t.setTextColor(color); return t; }
    private Button button(String value, final Runnable action) {
        Button b = new Button(getContext()); b.setText(value); b.setTextSize(13); b.setAllCaps(false); b.setTextColor(TEAL); b.setBackgroundColor(0x00000000); b.setPadding(dp(4), 0, dp(4), 0); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setOnClickListener(new OnClickListener() { public void onClick(View v) { action.run(); } });
        return b;
    }
    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + .5f); }

    /**
     * Lays its children out left to right and starts a new line when the width runs out, so answer
     * chips and actions wrap on a narrow screen or at a large font size and are never clipped.
     */
    static final class Flow extends ViewGroup {
        private final int gapX, gapY;
        Flow(Context context, int gapX, int gapY) { super(context); this.gapX = gapX; this.gapY = gapY; }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            boolean bounded = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED;
            int limit = bounded ? Math.max(0, MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight()) : Integer.MAX_VALUE;
            int childWidth = bounded ? MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST) : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            int childHeight = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            int[] size = place(limit, childWidth, childHeight, false);
            setMeasuredDimension(resolveSize(size[0] + getPaddingLeft() + getPaddingRight(), widthSpec), resolveSize(size[1] + getPaddingTop() + getPaddingBottom(), heightSpec));
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            place(Math.max(0, right - left - getPaddingLeft() - getPaddingRight()), 0, 0, true);
        }

        /** One pass for measuring and for layout, so both always agree. Returns the content width and height. */
        private int[] place(int limit, int childWidth, int childHeight, boolean layout) {
            int x = 0, y = 0, line = 0, widest = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i); if (child.getVisibility() == GONE) continue;
                if (!layout) child.measure(childWidth, childHeight);
                int w = child.getMeasuredWidth(), h = child.getMeasuredHeight();
                if (x > 0 && x + gapX + w > limit) { y += line + gapY; x = 0; line = 0; }
                if (x > 0) x += gapX;
                if (layout) child.layout(getPaddingLeft() + x, getPaddingTop() + y, getPaddingLeft() + x + w, getPaddingTop() + y + h);
                x += w; line = Math.max(line, h); widest = Math.max(widest, x);
            }
            return new int[] { widest, y + line };
        }
    }
}
