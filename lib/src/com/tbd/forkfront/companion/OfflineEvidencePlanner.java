package com.tbd.forkfront.companion;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Combines relevant reference topics before Qwen3 inference. This planner
 * supplies evidence, never a ready-made answer, and works without network.
 */
final class OfflineEvidencePlanner {
  private OfflineEvidencePlanner() {}

  private static void add(List<OfflineKnowledge.Note> out,
      OfflineKnowledge.Note note, int limit) {
    if (note == null || out.size() >= limit) return;
    for (OfflineKnowledge.Note prior : out)
      if (prior.topic.equalsIgnoreCase(note.topic)) return;
    out.add(note);
  }

  private static void starter(List<OfflineKnowledge.Note> out, String query, int limit) {
    for (OfflineKnowledge.Note note : OfflineKnowledge.find(query, 3)) {
      add(out, note, limit);
      if (out.size() >= limit) break;
    }
  }

  static List<OfflineKnowledge.Note> plan(String question,
      List<OfflineKnowledge.Note> primaryWiki,
      List<OfflineKnowledge.Note> ringWiki) {
    String q = question == null ? "" : question.toLowerCase(Locale.ROOT);
    List<OfflineKnowledge.Note> out = new ArrayList<>();
    boolean food = q.contains("food") || q.contains("hunger")
        || q.contains("hungry") || q.contains("starv");
    boolean foodStrategy = food && (q.contains("strateg") || q.contains("manage")
        || q.contains("explor") || q.contains("depth") || q.contains("surviv"));
    boolean lowHpWand = q.contains("wand")
        && (q.matches(".*\\bhp\\b.*") || q.contains("health")
            || q.contains("wound") || q.contains("hit points"));

    if (foodStrategy) {
      // Whole Food/Hunger wiki articles can rank specialist prayer/foodless
      // passages ahead of routine eating. The directly relevant food-ration
      // note is first; do not let a tangential fainting/prayer excerpt override it.
      starter(out, "food ration", 1);
      for (OfflineKnowledge.Note note : primaryWiki) {
        String excerpt = note.facts.toLowerCase(Locale.ROOT);
        if (!excerpt.contains("prayer") && !excerpt.contains("fainting")
            && !excerpt.contains("foodless")) add(out, note, 2);
      }
    } else if (lowHpWand) {
      // The model must not infer that an unidentified wand heals or saves
      // a character. Include separate HP and item-identification evidence.
      starter(out, "hit points", 1);
      starter(out, "identification", 2);
      for (OfflineKnowledge.Note note : primaryWiki) add(out, note, 3);
    } else {
      for (OfflineKnowledge.Note note : primaryWiki) add(out, note, 3);
    }

    // Rings are secondary evidence only if the player actually asks about
    // rings (not whenever the question contains "hunger").
    if (food && q.matches(".*\\b(ring|rings)\\b.*")) {
      for (OfflineKnowledge.Note note : ringWiki) add(out, note, 3);
    }

    if (out.isEmpty()) starter(out, question, 3);
    return out;
  }
}
