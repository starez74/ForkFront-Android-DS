package com.tbd.forkfront.companion;

import static org.junit.Assert.*;
import java.util.Collections;
import org.junit.Test;

/** Character-aware offline prompts must not fabricate game-state facts. */
public final class OfflinePromptContextTest {
  @Test public void missingLiveStatusIsExplicit() {
    String prompt = OfflineInference.buildPrompt(
        "What should I do next?", "Monk", true, null, Collections.emptyList());
    assertTrue(prompt.contains("Character role: Monk."));
    assertTrue(prompt.contains("No live status values available."));
    assertTrue(prompt.contains("Inventory, worn gear, nearby monsters, map and resistances"));
    assertFalse(prompt.contains("Local status (never uploaded):"));
  }

  @Test public void unknownRoleIsExplicit() {
    String context = OfflineInference.characterContext(null, null);
    assertTrue(context.contains("Character role: unknown."));
  }
}
