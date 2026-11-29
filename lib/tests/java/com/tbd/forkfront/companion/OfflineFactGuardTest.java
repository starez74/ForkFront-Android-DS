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

  @Test public void genericHungerQuestionRemainsSeparate() {
    assertNull(OfflineFactGuard.answer("How does the hunger mechanic work?"));
  }

  @Test public void ringOnlyQuestionDoesNotTriggerCombinedAdvice() {
    assertNull(OfflineFactGuard.answer("What do rings do?"));
  }
}
