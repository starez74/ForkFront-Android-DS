package com.tbd.forkfront.companion;

import static org.junit.Assert.*;
import org.junit.Test;

/** Targeted regression for balanced offline hunger and ring guidance. */
public final class OfflineFactGuardTest {
  @Test public void combinedHungerAndRingsIncludesFoodAndEquipmentTradeoff() {
    OfflineInference.Reply reply = OfflineFactGuard.answer(
        "How can I manage hunger, and do worn rings affect it?");
    assertNotNull(reply);
    assertFalse(reply.generated);
    assertEquals(2, reply.sources.size());
    assertTrue(reply.answer.contains("food rations"));
    assertTrue(reply.answer.contains("Most worn rings"));
    assertTrue(reply.answer.contains("useful rings can be worth"));
  }

  @Test public void monkBodyArmorAnswerNamesCombatPenalty() {
    for (String question : new String[]{
        "What should a monk know before wearing body armor?",
        "Should monks wear body armour?",
        "What are the penalties when a monk wears armor?"}) {
      OfflineInference.Reply reply = OfflineFactGuard.answer(question);
      assertNotNull(question, reply);
      assertFalse(reply.generated);
      assertTrue(reply.answer.contains("-20 to-hit"));
      assertTrue(reply.answer.contains("spellcasting penalty"));
      assertEquals("Monk", reply.sources.get(0).topic);
    }
  }

  @Test public void monkHungerQuestionIsNotMisclassifiedAsArmorAdvice() {
    assertNull(OfflineFactGuard.answer("What happens to monk wisdom when hungry?"));
  }

  @Test public void genericHungerQuestionRemainsSeparate() {
    assertNull(OfflineFactGuard.answer("How does the hunger mechanic work?"));
  }

  @Test public void ringOnlyQuestionDoesNotTriggerCombinedAdvice() {
    assertNull(OfflineFactGuard.answer("What do rings do?"));
  }
}
