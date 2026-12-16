package dev.phyce.naturalspeech.utils;

import java.util.Arrays;
import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class TextUtilSplitTest {

	@Test
	public void numberPastSoftLimitDoesNotSplit() {
		assertEquals(
			Arrays.asList("The Grand Exchange price of a shark is now 200 coins each"),
			TextUtil.splitSentence("The Grand Exchange price of a shark is now 200 coins each"));
		assertEquals(
			Arrays.asList("The meeting is at the Grand Exchange at exactly 12:30 tomorrow ok"),
			TextUtil.splitSentence("The meeting is at the Grand Exchange at exactly 12:30 tomorrow ok"));
	}

	@Test
	public void commaPastSoftLimitStillSplits() {
		assertEquals(
			Arrays.asList("I went to Lumbridge and Draynor and Falador,", "then to Varrock"),
			TextUtil.splitSentence("I went to Lumbridge and Draynor and Falador, then to Varrock"));
	}

	@Test
	public void semicolonAndDashPastSoftLimitStillSplit() {
		assertEquals(
			Arrays.asList("Bring a rune pickaxe, a hammer and some food;", "then head down"),
			TextUtil.splitSentence("Bring a rune pickaxe, a hammer and some food; then head down"));
		assertEquals(
			Arrays.asList("Bring a rune pickaxe and a hammer and also some food -", "then go"),
			TextUtil.splitSentence("Bring a rune pickaxe and a hammer and also some food - then go"));
	}

	@Test
	public void sentenceEndsStillSplit() {
		assertEquals(
			Arrays.asList("Hello there.", "How are you?", "Great!"),
			TextUtil.splitSentence("Hello there. How are you? Great!"));
	}
}
