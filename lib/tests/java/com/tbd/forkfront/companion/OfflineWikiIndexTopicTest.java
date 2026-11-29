package com.tbd.forkfront.companion;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

/** Regression tests for topic selection, independent of an Android database. */
public final class OfflineWikiIndexTopicTest {
  @Test public void duringDoesNotMatchRing() {
    assertEquals("hunger", OfflineWikiIndex.topicKeyword(
        "How should I manage food and hunger during exploration?"));
  }

  @Test public void explicitRingsStillMatchRingArticle() {
    assertEquals("ring", OfflineWikiIndex.topicKeyword(
        "Why do worn rings consume more nutrition?"));
  }

  @Test public void highRiskTopicsSelectExpectedPages() {
    assertEquals("cockatrice", OfflineWikiIndex.topicKeyword(
        "Why can handling a cockatrice corpse kill me?"));
    assertEquals("floating eye", OfflineWikiIndex.topicKeyword(
        "Why can a floating eye paralyze me?"));
    assertEquals("potion", OfflineWikiIndex.topicKeyword(
        "What happens if I drink an unidentified potion?"));
  }
}
