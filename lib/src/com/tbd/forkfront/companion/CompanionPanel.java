package com.tbd.forkfront.companion;

import android.app.Dialog;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import org.json.JSONObject;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import com.tbd.forkfront.ForkFront;
import java.util.List;

/**
 * Docked, read-only wiki companion. In-world mode changes the framing,
 * factual mode presents sources plainly. Does not claim to generate AI answers.
 */
public final class CompanionPanel {
  private static final int TEXT = 0xFFE4E5E8;
  private static final int DIM = 0xFFB1B5C0;
  private static final int ACCENT = 0xFF89D65D;
  private static final int BACKGROUND = 0xFF101015;
  private final ForkFront activity;
  private final CompanionWikiLookup wiki = new CompanionWikiLookup();
  private final OfflineInference offline = new OfflineInference();
  private final OfflineModelStore modelStore = new OfflineModelStore();
  private final ActivityResultLauncher<String[]> modelPicker;
  private JSONObject latestStatus;
  private TextView modelLabel;
  private String lastQuestion = "";
  private String lastRole = "Adventurer";
  private OfflineInference.Reply lastReply;
  private final LinearLayout root;
  private final TextView heading;
  private final TextView modeButton;
  private final EditText input;
  private final TextView status;
  private final LinearLayout results;
  private final Spinner rolePicker;
  private Dialog resultsDialog;
  private boolean factual;
  private String detectedRole = "Adventurer";
  private int generation;
  private boolean destroyed;
  private final Handler timerHandler = new Handler(Looper.getMainLooper());
  private Runnable timerTick;
  private long requestStartMs;

  private void stopThinkingTimer() {
    if (timerTick != null) {
      timerHandler.removeCallbacks(timerTick);
      timerTick = null;
    }
  }

  private void startThinkingTimer(final int request) {
    stopThinkingTimer();
    requestStartMs = SystemClock.elapsedRealtime();
    timerTick = new Runnable() {
      @Override public void run() {
        if (destroyed || !isVisible() || request != generation) return;
        long seconds = Math.max(0,
            (SystemClock.elapsedRealtime() - requestStartMs) / 1000);
        status.setText("Thinking locally… " + seconds
            + "s elapsed. CPU inference may take a while.");
        timerHandler.postDelayed(this, 1000);
      }
    };
    timerHandler.post(timerTick);
  }


  public CompanionPanel(ForkFront activity, FrameLayout parent) {
    this.activity = activity;
    modelPicker = activity.registerForActivityResult(
        new ActivityResultContracts.OpenDocument(), this::onModelChosen);
    factual = activity.getPreferences(Context.MODE_PRIVATE)
        .getBoolean("companion_factual_mode", false);

    root = new LinearLayout(activity);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(dp(7), dp(6), dp(7), dp(6));
    root.setBackgroundColor(BACKGROUND);
    root.setVisibility(View.GONE);
    parent.addView(root, new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

    LinearLayout header = row();
    heading = label("Companion", 13, ACCENT);
    heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    header.addView(heading, new LinearLayout.LayoutParams(0, dp(32), 1));
    TextView close = button("×");
    close.setContentDescription("Close companion");
    close.setOnClickListener(v -> hide());
    header.addView(close, new LinearLayout.LayoutParams(dp(32), dp(32)));
    root.addView(header);

    rolePicker = new Spinner(activity);
    ArrayAdapter<String> roles = new ArrayAdapter<>(
        activity, android.R.layout.simple_spinner_dropdown_item, CompanionRole.OPTIONS);
    rolePicker.setAdapter(roles);
    root.addView(rolePicker, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(38)));
    rolePicker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
      @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view,
          int position, long id) { refreshHeading(); }
      @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
    });

    modeButton = button("");
    modeButton.setOnClickListener(v -> {
      factual = !factual;
      activity.getPreferences(Context.MODE_PRIVATE).edit()
          .putBoolean("companion_factual_mode", factual).apply();
      modeButton.setText(factual ? "Mode: Factual advice" : "Mode: In-world");
    });
    modeButton.setText(factual ? "Mode: Factual advice" : "Mode: In-world");
    root.addView(modeButton, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(32)));

    input = new EditText(activity);
    input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
    input.setTextColor(TEXT);
    input.setHintTextColor(DIM);
    input.setHint("Ask about an item, monster or tactic");
    input.setHintTextColor(0xFF8F939F);
    input.setBackground(outline());
    input.setSingleLine(false);
    input.setMaxLines(2);
    input.setMinLines(1);
    input.setPadding(dp(6), dp(4), dp(6), dp(4));
    input.setShowSoftInputOnFocus(false);
    input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
    input.setOnEditorActionListener((v, actionId, event) -> {
      boolean enter = event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
          && event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0;
      boolean submit = actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND
          || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
          || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE
          || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_GO
          || (actionId == android.view.inputmethod.EditorInfo.IME_NULL && enter);
      if (submit) {
        askOffline();
        return true;
      }
      return false;
    });
    // Some keyboard/gamepad Enter events are delivered as ordinary key
    // events rather than IME editor actions. Handle those on the focused
    // question field too; do not forward them to the dungeon.
    input.setOnKeyListener((v, keyCode, event) -> {
      if (keyCode != KeyEvent.KEYCODE_ENTER) return false;
      if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0)
        askOffline();
      return true;
    });
    LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(53));
    editParams.topMargin = dp(4);
    root.addView(input, editParams);

    TextView ask = button("Ask NetHackWiki (online)");
    ask.setOnClickListener(v -> ask());
    root.addView(ask, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));

    TextView importModel = button("Import downloaded GGUF");
    importModel.setOnClickListener(v -> modelPicker.launch(new String[]{"*/*"}));
    root.addView(importModel, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));

    TextView downloadModel = button("Get a free small model ↗");
    downloadModel.setOnClickListener(v ->
        open("https://huggingface.co/QuantFactory/SmolLM2-360M-Instruct-GGUF"));
    root.addView(downloadModel, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(30)));

    modelLabel = label("No offline model imported", 11, DIM);
    modelLabel.setMaxLines(2);
    root.addView(modelLabel);

    TextView askOffline = button("Ask offline AI");
    askOffline.setOnClickListener(v -> askOffline());
    root.addView(askOffline, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));

    status = label("Local reference notes ready. AI model optional.", 10, DIM);
    status.setMaxLines(2);
    root.addView(status, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    ScrollView scroller = new ScrollView(activity);
    scroller.setFillViewport(false);
    results = new LinearLayout(activity);
    results.setOrientation(LinearLayout.VERTICAL);
    scroller.addView(results);
    LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
    root.addView(scroller, scrollParams);

    TextView source = label("Source: NetHackWiki • CC BY-SA 3.0", 10, DIM);
    source.setOnClickListener(v -> open(CompanionWikiLookup.LICENSE));
    source.setGravity(Gravity.CENTER);
    root.addView(source, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(26)));
    refreshHeading();
    updateModelLabel();
  }

  /** Callback runs after view initialization; never acts on an unfinished constructor. */
  private void onModelChosen(Uri uri) {
    if (uri == null || destroyed) return;
    status.setText("Importing GGUF into private storage…");
    modelStore.importFromUri(activity, uri, (error, bytes) -> {
      if (destroyed) return;
      updateModelLabel();
      status.setText(error == null
          ? "Offline model imported. No account or server required."
          : "Model import failed: " + error);
    });
  }

  public boolean isVisible() { return root.getVisibility() == View.VISIBLE; }

  /**
   * ADB 'input text' injects real Android key events. Route them to the
   * companion question, never to NetHack, while this field is focused.
   * The onscreen Samsung IME continues using the normal EditText path.
   */
  public boolean handleHardwareKey(KeyEvent event) {
    if (!isVisible() || resultsDialog != null || !input.hasFocus()) return false;
    if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) return false;
    if (event.getAction() == KeyEvent.ACTION_UP) return true;
    if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
    if (event.getRepeatCount() != 0) return true;
    int code = event.getKeyCode();
    if (code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER) {
      askOffline();
      return true;
    }
    if (code == KeyEvent.KEYCODE_DEL || code == KeyEvent.KEYCODE_FORWARD_DEL) {
      return handleVirtualKey((char) 0, code);
    }
    // Android's injected text is delivered as printable key events.
    int unicode = event.getUnicodeChar();
    if (unicode >= ' ' && unicode != 0x7f) {
      return handleVirtualKey((char) unicode, code);
    }
    return false;
  }

  public void show() {
    if (destroyed) return;
    root.setVisibility(View.VISIBLE);
    input.requestFocus();
    refreshHeading();
    updateModelLabel();
  }

  public void hide() {
    dismissResults();
    stopThinkingTimer();
    generation++;
    root.setVisibility(View.GONE);
    input.clearFocus();
  }

  public void close() {
    dismissResults();
    destroyed = true;
    stopThinkingTimer();
    generation++;
    wiki.close();
    offline.close();
    modelStore.close();
    latestStatus = null;
    root.setVisibility(View.GONE);
  }

  public void updateTitle(String statusTitle) {
    String next = CompanionRole.detect(statusTitle);
    if (!next.equals(detectedRole)) {
      detectedRole = next;
      refreshHeading();
    }
  }

  /**
   * Locally cached, deliberately restricted status; only sent when the
   * player explicitly enables the share switch for this session.
   */
  public void updateLimitedStatus(JSONObject state) {
    latestStatus = state;
  }

  private void updateModelLabel() {
    if (modelLabel != null)
      modelLabel.setText(OfflineModelStore.sizeLabel(activity)
          + (OfflineInference.nativeReady() ? "" : " • native runtime unavailable"));
  }

  private String currentRole() {
    int index = rolePicker.getSelectedItemPosition();
    if (index > 0 && index < CompanionRole.OPTIONS.length)
      return CompanionRole.OPTIONS[index];
    return detectedRole;
  }

  private void refreshHeading() {
    if (heading != null && rolePicker != null)
      heading.setText("Companion • " + currentRole());
  }

  /** Intercepts only while visible; never lets companion keystrokes reach the game. */
  public boolean handleVirtualKey(char ch, int keyCode) {
    if (!isVisible()) return false;
    if (keyCode == KeyEvent.KEYCODE_ESCAPE || ch == '\033') {
      hide();
      return true;
    }
    if (keyCode == KeyEvent.KEYCODE_ENTER || ch == '\n' || ch == '\r') {
      askOffline();
      return true;
    }

    Editable e = input.getText();
    int a = Math.max(0, input.getSelectionStart());
    int b = Math.max(0, input.getSelectionEnd());
    int start = Math.min(a, b), end = Math.max(a, b);
    if (keyCode == KeyEvent.KEYCODE_DEL || keyCode == KeyEvent.KEYCODE_FORWARD_DEL) {
      if (start < end) e.delete(start, end);
      else if (keyCode == KeyEvent.KEYCODE_DEL && start > 0) e.delete(start - 1, start);
      else if (keyCode == KeyEvent.KEYCODE_FORWARD_DEL && start < e.length())
        e.delete(start, start + 1);
    } else if (ch >= ' ' && ch != 0x7f) {
      e.replace(start, end, String.valueOf(ch));
    }
    return true;
  }

  private void askOffline() {
    String question = input.getText().toString().trim();
    if (question.length() < 2 || question.length() > 160) {
      status.setText("Enter a question between 2 and 160 characters.");
      return;
    }
    dismissResults();
    stopThinkingTimer();
    // Preserve the submitted question for the result dialog, but free the
    // input box immediately so the next PC/ADB question does not append to it.
    input.setText("");
    final int request = ++generation;
    final String role = currentRole();
    results.removeAllViews();
    if (OfflineModelStore.installed(activity)) startThinkingTimer(request);
    else status.setText("Opening offline reference notes (no model imported).");
    offline.ask(activity, question, role, factual, latestStatus, (reply, error) -> {
      if (destroyed || !isVisible() || request != generation) return;
      stopThinkingTimer();
      results.removeAllViews();
      if (error != null || reply == null) {
        status.setText(error == null ? "No offline answer available." : error);
        return;
      }
      lastReply = reply;
      lastQuestion = question;
      lastRole = role;
      status.setText(reply.generated
          ? "Offline AI answer • " + reply.sources.size() + " reference notes"
          : "Verified local notes • no model response");
      TextView reopen = button("Read offline answer ↗");
      reopen.setOnClickListener(v -> showOfflineResponse(lastQuestion, lastRole, lastReply));
      results.addView(reopen, new LinearLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT, dp(39)));
      showOfflineResponse(question, role, reply);
    });
  }

  /** Same wide result layout as the proven wiki dialog, but with narrative advice. */
  private void showOfflineResponse(String question, String role, OfflineInference.Reply reply) {
    if (reply == null || destroyed || !isVisible()) return;
    dismissResults();
    Dialog dialog = new Dialog(activity);
    LinearLayout content = new LinearLayout(activity);
    content.setOrientation(LinearLayout.VERTICAL);
    content.setPadding(dp(18), dp(12), dp(18), dp(12));
    GradientDrawable background = new GradientDrawable();
    background.setColor(BACKGROUND);
    background.setCornerRadius(dp(9));
    background.setStroke(dp(1), 0xFF747780);
    content.setBackground(background);

    LinearLayout header = row();
    TextView title = label("Dungeon Companion • " + role, 18, ACCENT);
    title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    header.addView(title, new LinearLayout.LayoutParams(0, dp(44), 1));
    TextView close = button("✕  Close");
    close.setOnClickListener(v -> dialog.dismiss());
    header.addView(close, new LinearLayout.LayoutParams(dp(100), dp(38)));
    content.addView(header);

    TextView prompt = label("You asked: " + question, 13, DIM);
    content.addView(prompt);

    ScrollView scroll = new ScrollView(activity);
    LinearLayout contentList = new LinearLayout(activity);
    contentList.setOrientation(LinearLayout.VERTICAL);
    scroll.addView(contentList);
    LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
    scrollParams.topMargin = dp(12);
    content.addView(scroll, scrollParams);

    TextView answer = label(reply.answer, 16, TEXT);
    answer.setTextIsSelectable(true);
    answer.setPadding(0, 0, 0, dp(16));
    contentList.addView(answer);

    TextView references = label("Offline reference notes", 14, ACCENT);
    references.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    contentList.addView(references);
    if (reply.sources.isEmpty()) {
      contentList.addView(label("No verified source excerpts available.", 12, DIM));
    } else {
      for (int i = 0; i < reply.sources.size(); i++) {
        OfflineKnowledge.Note source = reply.sources.get(i);
        TextView link = label("[" + (i + 1) + "] " + source.topic + " ↗", 13, ACCENT);
        link.setPadding(0, dp(7), 0, dp(7));
        link.setOnClickListener(v -> open(source.url));
        contentList.addView(link);
      }
    }
    TextView note = label(
        "Small models can make mistakes. Notes: NetHackWiki • CC BY-SA 3.0. "
            + "No data is uploaded. No gameplay commands are executed.", 11, DIM);
    note.setGravity(Gravity.CENTER);
    content.addView(note, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(37)));
    dialog.setContentView(content);
    dialog.setOnDismissListener(d -> {
      if (resultsDialog == dialog) resultsDialog = null;
    });
    resultsDialog = dialog;
    dialog.show();
    Window w = dialog.getWindow();
    if (w != null) {
      w.setBackgroundDrawableResource(android.R.color.transparent);
      WindowManager.LayoutParams a = w.getAttributes();
      a.dimAmount = 0.58f;
      w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
      w.setAttributes(a);
      int width = activity.getResources().getDisplayMetrics().widthPixels;
      int height = activity.getResources().getDisplayMetrics().heightPixels;
      w.setLayout((int)(width * 0.80f), (int)(height * 0.76f));
      w.setGravity(Gravity.CENTER);
    }
  }

  private void ask() {
    String question = input.getText().toString().trim();
    if (question.isEmpty()) {
      status.setText("Enter a question with the fixed keyboard.");
      return;
    }
    if (question.length() > 160) {
      status.setText("Please keep questions under 160 characters.");
      return;
    }
    dismissResults();
    stopThinkingTimer();
    final int request = ++generation;
    final boolean requestedFactual = factual;
    final String requestedRole = currentRole();
    results.removeAllViews();
    status.setText("Searching NetHackWiki… Only your question is sent.");

    wiki.search(question, (articles, error) -> {
      if (destroyed || !isVisible() || request != generation) return;
      results.removeAllViews();
      if (error != null) {
        status.setText(error);
      } else if (articles.isEmpty()) {
        status.setText("No matching wiki pages found.");
      } else {
        status.setText(articles.size() + " wiki articles found. Read in larger window.");
        TextView view = button("View wiki results ↗");
        view.setOnClickListener(v ->
            showResultsDialog(question, requestedRole, requestedFactual, articles));
        results.addView(view, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(38)));
        showResultsDialog(question, requestedRole, requestedFactual, articles);
      }
      TextView fallback = button("Open full Wiki search ↗");
      fallback.setOnClickListener(v -> open(CompanionWikiLookup.searchUrl(question)));
      results.addView(fallback, new LinearLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT, dp(36)));
    });
  }

  /**
   * Results are read in a wider modal window, not squeezed into the
   * 213dp inventory dock. The virtual keyboard and the dungeon remain
   * unchanged beneath it. Closing returns to the companion question.
   */
  private void showResultsDialog(String question, String role, boolean factMode,
      List<CompanionWikiLookup.Result> articles) {
    if (destroyed || !isVisible()) return;
    dismissResults();

    final Dialog dialog = new Dialog(activity);
    LinearLayout content = new LinearLayout(activity);
    content.setOrientation(LinearLayout.VERTICAL);
    content.setPadding(dp(18), dp(12), dp(18), dp(12));
    GradientDrawable background = new GradientDrawable();
    background.setColor(BACKGROUND);
    background.setCornerRadius(dp(9));
    background.setStroke(dp(1), 0xFF747780);
    content.setBackground(background);

    LinearLayout header = row();
    TextView title = label("Dungeon Companion • " + role, 18, ACCENT);
    title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    header.addView(title, new LinearLayout.LayoutParams(0, dp(42), 1));
    TextView close = button("✕  Close");
    close.setContentDescription("Close wiki results and return to game");
    close.setOnClickListener(v -> dialog.dismiss());
    header.addView(close, new LinearLayout.LayoutParams(dp(100), dp(38)));
    content.addView(header);

    TextView subtitle = label("NetHackWiki results for: " + question, 13, DIM);
    subtitle.setMaxLines(2);
    content.addView(subtitle);

    if (!factMode) {
      TextView intro = label(CompanionRole.inWorldIntro(role), 13, ACCENT);
      intro.setPadding(0, dp(12), 0, dp(7));
      content.addView(intro);
    }

    ScrollView scroll = new ScrollView(activity);
    scroll.setFillViewport(false);
    LinearLayout articleList = new LinearLayout(activity);
    articleList.setOrientation(LinearLayout.VERTICAL);
    scroll.addView(articleList);
    LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
    scrollParams.topMargin = dp(9);
    content.addView(scroll, scrollParams);

    for (CompanionWikiLookup.Result article : articles) {
      TextView heading = label(article.title + "  ↗", 17, ACCENT);
      heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
      heading.setPadding(0, dp(10), 0, dp(8));
      heading.setOnClickListener(v -> open(article.url));
      articleList.addView(heading);

      TextView summary = label(
          article.snippet.isEmpty()
              ? "No readable summary available. Open this article to read the source."
              : article.snippet, 14,
          article.snippet.isEmpty() ? DIM : TEXT);
      summary.setPadding(0, 0, 0, dp(12));
      articleList.addView(summary);

      View divider = new View(activity);
      divider.setBackgroundColor(0xFF494B55);
      articleList.addView(divider, new LinearLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
    }

    TextView search = button("Open complete NetHackWiki search ↗");
    search.setOnClickListener(v -> open(CompanionWikiLookup.searchUrl(question)));
    LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(39));
    searchParams.topMargin = dp(9);
    content.addView(search, searchParams);

    TextView source = label("Article excerpts: NetHackWiki • CC BY-SA 3.0", 11, DIM);
    source.setGravity(Gravity.CENTER);
    source.setOnClickListener(v -> open(CompanionWikiLookup.LICENSE));
    content.addView(source, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(28)));

    dialog.setContentView(content);
    dialog.setCancelable(true);
    dialog.setOnDismissListener(d -> {
      if (resultsDialog == dialog) resultsDialog = null;
    });
    resultsDialog = dialog;
    dialog.show();

    Window window = dialog.getWindow();
    if (window != null) {
      window.setBackgroundDrawableResource(android.R.color.transparent);
      window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
      WindowManager.LayoutParams attributes = window.getAttributes();
      attributes.dimAmount = 0.58f;
      window.setAttributes(attributes);
      int width = activity.getResources().getDisplayMetrics().widthPixels;
      int height = activity.getResources().getDisplayMetrics().heightPixels;
      window.setLayout((int) (width * 0.80f), (int) (height * 0.76f));
      window.setGravity(Gravity.CENTER);
    }
  }

  private void dismissResults() {
    if (resultsDialog != null) {
      Dialog dialog = resultsDialog;
      resultsDialog = null;
      dialog.dismiss();
    }
  }

  private void open(String url) {
    if (url == null || !(url.startsWith("https://nethackwiki.com/")
        || url.equals("https://huggingface.co/QuantFactory/SmolLM2-360M-Instruct-GGUF")))
      return;
    try {
      activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
    } catch (Exception e) {
      Toast.makeText(activity, "No browser available for Wiki link", Toast.LENGTH_SHORT).show();
    }
  }

  private LinearLayout row() {
    LinearLayout row = new LinearLayout(activity);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    return row;
  }

  private TextView label(String text, int size, int color) {
    TextView view = new TextView(activity);
    view.setText(text);
    view.setTextColor(color);
    view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
    view.setGravity(Gravity.CENTER_VERTICAL);
    view.setIncludeFontPadding(false);
    return view;
  }

  private TextView button(String text) {
    TextView b = label(text, 12, TEXT);
    b.setGravity(Gravity.CENTER);
    b.setBackground(outline());
    b.setClickable(true);
    b.setFocusable(true);
    return b;
  }

  private GradientDrawable outline() {
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(0xFF23242B);
    bg.setCornerRadius(dp(5));
    bg.setStroke(dp(1), 0xFF575B66);
    return bg;
  }

  private int dp(float n) {
    return (int) (n * activity.getResources().getDisplayMetrics().density + 0.5f);
  }
}
