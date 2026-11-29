package com.tbd.forkfront.companion;

import static org.junit.Assert.*;
import java.util.Collections;
import org.junit.Test;

public final class OfflineAnswerGuardTest {
  private OfflineKnowledge.Note source(String facts) {
    return new OfflineKnowledge.Note("Nutrition", facts,
        "https://nethackwiki.com/wiki/Nutrition", "");
  }

  @Test public void rejectsUncitedProbability() {
    String evidence = "Food rations supply nutrition. Monitor hunger and do not "
        + "eat while surrounded by monsters. Starving characters are at risk "
        + "and should locate food before their status becomes critical.";
    OfflineInference.Reply input = new OfflineInference.Reply(
        "Praying for food works with a 2% chance.", Collections.singletonList(source(evidence)), true);
    OfflineInference.Reply result = OfflineAnswerGuard.screen("What food strategy should I use?", input);
    assertFalse(result.generated);
    assertTrue(result.answer.contains("unsupported numerical probability"));
  }

  @Test public void inventedFoodShopsAreWithheldAndSourcedInstead() {
    String evidence = "A food ration provides 800 nutrition in standard NetHack "
        + "and normally takes several actions to eat. Avoid starting a long "
        + "meal while surrounded by enemies.";
    OfflineInference.Reply input = new OfflineInference.Reply(
        "Use the far look command to identify evil food in bad food shops, "
            + "then eat a ration.",
        Collections.singletonList(new OfflineKnowledge.Note(
            "Food ration", evidence,
            "https://nethackwiki.com/wiki/Food_ration", "")), true);
    OfflineInference.Reply result = OfflineAnswerGuard.screen(
        "What food strategy works at my current dungeon depth?", input);
    assertFalse(result.generated);
    assertTrue(result.answer.contains("unsupported food or game mechanic"));
    assertTrue(result.answer.contains("offline reference excerpt"));
    assertTrue(result.answer.contains("800 nutrition"));
    assertFalse(result.answer.contains("evil food"));
    assertFalse(result.answer.contains("far look"));
  }

  @Test public void keepsGroundedPercentage() {
    String evidence = "The chance is 10% under this condition. This NetHack "
        + "mechanic has particular effects depending on the creature type, "
        + "status and other game conditions described in the article.";
    OfflineInference.Reply input = new OfflineInference.Reply(
        "The chance is 10% under this condition.", Collections.singletonList(source(evidence)), true);
    OfflineInference.Reply result = OfflineAnswerGuard.screen("What is the chance?", input);
    assertTrue(result.generated);
  }
}
