package com.tbd.forkfront.companion;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Conservative quality gate, not a factual verifier. Prevents obvious
 * repetition and unsupported new claims from being presented as game advice.
 * Never upgrades a model response to "verified".
 */
public final class OfflineAnswerGuard {
  private OfflineAnswerGuard() {}

  private static Set<String> words(String text) {
    Set<String> out = new HashSet<>();
    for (String word : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
      if (word.length() >= 5) out.add(word);
    }
    return out;
  }

  private static boolean repetitive(String answer) {
    String[] raw = answer.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+");
    Map<String, Integer> bigrams = new HashMap<>();
    int repeatedPairs = 0;
    for (int i = 1; i < raw.length; i++) {
      if (raw[i - 1].length() < 3 || raw[i].length() < 3) continue;
      String pair = raw[i - 1] + " " + raw[i];
      int count = bigrams.containsKey(pair) ? bigrams.get(pair) + 1 : 1;
      bigrams.put(pair, count);
      if (count > 2) repeatedPairs++;
    }
    return repeatedPairs >= 4 || answer.toLowerCase(Locale.ROOT).contains("potion potion");
  }

  private static boolean weakEvidence(List<OfflineKnowledge.Note> notes) {
    if (notes == null || notes.isEmpty()) return true;
    for (OfflineKnowledge.Note note : notes) {
      String facts = note.facts.trim();
      // A concise but meaningful source can support a concise answer.\n      // Short headings, snippets that only say "there are some things to do",
      // and extracted wiki navigation text are not useful game evidence.
      if (facts.length() >= 120 && words(facts).size() >= 12
          && !facts.toLowerCase(Locale.ROOT).contains("may refer to"))
        return false;
    }
    return true;
  }

  // Generic word overlap is not a factuality check. Qwen3 can faithfully
  // paraphrase a reference using synonyms that are absent from the original
  // paragraph. Withholding on that basis rejected correct encumbrance advice.

  // Reject precise percentage claims not present in cited evidence. A tiny
  // model previously invented a "~2% prayer success" rule for routine hunger.
  // This is a narrow check, not a general factuality verifier.
  private static boolean unsupportedPercentage(OfflineInference.Reply reply) {
    java.util.regex.Matcher percentages = java.util.regex.Pattern
        .compile("\\b\\d+(?:\\.\\d+)?\\s*%").matcher(reply.answer);
    while (percentages.find()) {
      String figure = percentages.group().replaceAll("\\s+", "");
      boolean found = false;
      for (OfflineKnowledge.Note note : reply.sources) {
        if (note.facts.replaceAll("\\s+", "").contains(figure)) {
          found = true;
          break;
        }
      }
      if (!found) return true;
    }
    return false;
  }

  /**
   * For practical food-strategy questions, fabricated commands/shops/prayer
   * advice is not acceptable. A novel mechanic must be present in actual
   * evidence (or explicitly in the question). This is a limited safety net,
   * not a general semantic verifier.
   */
  private static boolean unsupportedFoodMechanic(String question,
      OfflineInference.Reply reply) {
    String q = question == null ? "" : question.toLowerCase(Locale.ROOT);
    if (!(q.contains("food") || q.contains("hunger") || q.contains("starv")))
      return false;
    if (!(q.contains("strateg") || q.contains("manage") || q.contains("depth")
        || q.contains("explor"))) return false;
    String answer = reply.answer.toLowerCase(Locale.ROOT);
    StringBuilder evidence = new StringBuilder(q);
    for (OfflineKnowledge.Note note : reply.sources)
      evidence.append(' ').append(note.facts.toLowerCase(Locale.ROOT));
    String corpus = evidence.toString();
    String[] extraClaims = {"far look", "look command", "evil food",
        "bad food", "food shop", "food shops", "pray", "prayer",
        "faint", "fainting", "prayer timeout"};
    for (String claim : extraClaims) {
      if (answer.contains(claim) && !corpus.contains(claim)) return true;
    }
    return false;
  }

  private static OfflineInference.Reply referenceFallback(
      String question, OfflineInference.Reply original, String reason) {
    String q = question == null ? "" : question.toLowerCase(Locale.ROOT);
    // Use an actual short source extract, never repackage failed generation
    // as verified AI advice. Only do this for general food-strategy questions
    // where the planner places a relevant food-ration note first.
    boolean foodStrategy = (q.contains("food") || q.contains("hunger"))
        && (q.contains("strateg") || q.contains("manage")
            || q.contains("depth") || q.contains("explor"));
    if (foodStrategy && original.sources != null
        && !original.sources.isEmpty()
        && "Food ration".equalsIgnoreCase(original.sources.get(0).topic)) {
      OfflineKnowledge.Note note = original.sources.get(0);
      return new OfflineInference.Reply(
          "Generated advice withheld (" + reason + "). "
              + "Instead, here's the offline reference excerpt [1]: "
              + note.facts
              + " Dungeon depth by itself does not establish which food "
              + "items you currently have.",
          original.sources, false);
    }
    return new OfflineInference.Reply(
        "I cannot give dependable advice from this offline result (" + reason
            + "). The generated answer has been withheld. "
            + "Consult the linked NetHackWiki source or ask a more specific question.",
        original.sources, false);
  }

  public static OfflineInference.Reply screen(String question, OfflineInference.Reply reply) {
    if (reply == null || !reply.generated) return reply;
    String reason = null;
    if (weakEvidence(reply.sources)) reason = "insufficient relevant source detail";
    else if (repetitive(reply.answer)) reason = "repetitive model output";
    else if (unsupportedPercentage(reply))
      reason = "unsupported numerical probability";
    else if (unsupportedFoodMechanic(question, reply))
      reason = "unsupported food or game mechanic";
    // Do not classify vocabulary differences as unsupported gameplay claims.

    if (reason == null) return reply;
    return referenceFallback(question, reply, reason);
  }
}
