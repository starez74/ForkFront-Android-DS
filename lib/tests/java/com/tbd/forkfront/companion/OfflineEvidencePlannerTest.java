package com.tbd.forkfront.companion;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public final class OfflineEvidencePlannerTest {
  private OfflineKnowledge.Note note(String name, String facts) {
    return new OfflineKnowledge.Note(name, facts,
        "https://nethackwiki.com/wiki/" + name.replace(" ", "_"), "");
  }

  @Test public void foodDepthDoesNotPreferPrayerOrFainting() {
    List<OfflineKnowledge.Note> wiki = Arrays.asList(
        note("Nutrition", "At low nutrition, prayer may help; a fainting player is at risk."));
    List<OfflineKnowledge.Note> result = OfflineEvidencePlanner.plan(
        "What food strategy works at my current dungeon depth?", wiki,
        Collections.emptyList());
    assertFalse(result.isEmpty());
    assertEquals("Food ration", result.get(0).topic);
    for (OfflineKnowledge.Note source : result)
      assertFalse(source.facts.toLowerCase().contains("prayer"));
  }

  @Test public void hungerWithoutRingsDoesNotAddRingEvidence() {
    List<OfflineKnowledge.Note> result = OfflineEvidencePlanner.plan(
        "How should I manage hunger?", Collections.emptyList(),
        Arrays.asList(note("Ring", "Ring nutrition costs")));
    for (OfflineKnowledge.Note source : result)
      assertNotEquals("Ring", source.topic);
  }

  @Test public void explicitlyRequestedRingCanBeSupplemented() {
    List<OfflineKnowledge.Note> result = OfflineEvidencePlanner.plan(
        "How do rings affect my hunger?", Collections.emptyList(),
        Arrays.asList(note("Ring", "Most worn rings increase nutrition use.")));
    assertEquals("Ring", result.get(result.size() - 1).topic);
  }

  @Test public void wandAndLowHpReceivesTwoIndependentMechanics() {
    List<OfflineKnowledge.Note> result = OfflineEvidencePlanner.plan(
        "How should I use a wand if my HP is low?",
        Collections.emptyList(), Collections.emptyList());
    assertEquals("Hit points", result.get(0).topic);
    assertEquals("Identification", result.get(1).topic);
  }
}
