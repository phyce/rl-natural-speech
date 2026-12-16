package dev.phyce.naturalspeech.utils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.client.util.Text;

public final class TextUtil {

	public static List<String> splitSentence(String sentence) {
		final int softLimit = 40;
		final int hardLimit = 80;
		List<String> fragments = new ArrayList<>();
		StringBuilder currentFragment = new StringBuilder();

		List<String> tokens = tokenize(sentence);

		for (String token : tokens) {
			if (currentFragment.length() + token.length() <= hardLimit) {
				currentFragment.append(token);

				if (token.matches(".*[.!?]$")) {
					fragments.add(currentFragment.toString().trim());
					currentFragment.setLength(0);
					continue;
				}

				if (token.matches(".*[,-;/]$") && currentFragment.length() > softLimit) {
					fragments.add(currentFragment.toString().trim());
					currentFragment.setLength(0);
					continue;
				}
			}
			else {
				int lastBreakPoint = findLastBreakPoint(currentFragment.toString(), softLimit, hardLimit);
				if (lastBreakPoint > 0) {
					fragments.add(currentFragment.substring(0, lastBreakPoint).trim());
					currentFragment = new StringBuilder(currentFragment.substring(lastBreakPoint).trim());
				}
				else {
					fragments.add(currentFragment.toString().trim());
					currentFragment.setLength(0);
				}
				currentFragment.append(token);
			}

			if (!token.matches("\\p{Punct}")) currentFragment.append(" ");
		}

		if (currentFragment.length() > 0) fragments.add(currentFragment.toString().trim());

		return fragments;
	}

	private static int findLastBreakPoint(String fragment, int softLimit, int hardLimit) {
		int lastSpace = -1;

		for (int i = 0; i < fragment.length(); i++) {
			if (fragment.charAt(i) == ' ' || fragment.charAt(i) == ',') {lastSpace = i + 1;}
			else if (fragment.charAt(i) == '.' || fragment.charAt(i) == '!' || fragment.charAt(i) == '?') return i + 1;
		}
		return lastSpace;
	}

	private static final String VALID_MATCH_TAILS = " ,.!?;:";

	public static String expandShortenedPhrases(String text, Map<String, String> phrases) {
		for (Map.Entry<String, String> entry : phrases.entrySet()) {
			text = applyPhraseReplacement(text, entry.getKey(), entry.getValue());
		}
		return text;
	}

	private static String applyPhraseReplacement(String text, String key, String replacement) {
		if (key == null || key.isEmpty()) return text;
		String lowerText = text.toLowerCase();
		String lowerKey = key.toLowerCase();
		StringBuilder result = new StringBuilder();
		int prev = 0;
		int head = lowerText.indexOf(lowerKey);
		while (head != -1) {
			result.append(text, prev, head);
			int tail = head + lowerKey.length();
			boolean precededOk = head == 0 || text.charAt(head - 1) == ' ';
			boolean followedOk = tail == text.length() || VALID_MATCH_TAILS.indexOf(text.charAt(tail)) >= 0;
			if (precededOk && followedOk) {
				result.append(replacement);
			} else {
				result.append(text, head, tail);
			}
			prev = tail;
			head = lowerText.indexOf(lowerKey, prev);
		}
		if (prev < text.length()) {
			result.append(text, prev, text.length());
		}
		return result.toString();
	}

	public static List<String> tokenize(String text) {
		List<String> tokens = new ArrayList<>();
		Matcher matcher = Pattern.compile("[^\\s]+").matcher(text);

		while (matcher.find()) tokens.add(matcher.group());

		return tokens;
	}

	public static final Pattern patternAnyAlphaNumericChar = Pattern.compile(".*[A-Za-z0-9À-ÖØ-öø-ÿ].*");
	public static boolean containAlphaNumeric(String text) {
		return patternAnyAlphaNumericChar.matcher(text).matches();
	}

	public static String renderLargeNumbers(String text) {
		text = text.replaceAll("(?i)(\\d+)\\s?k\\b", "$1 thousand");
		text = text.replaceAll("(?i)(\\d+)\\s?m\\b", "$1 million");
		text = text.replaceAll("(?i)(\\d+)\\s?b\\b", "$1 billion");
		text = text.replaceAll("(?i)(\\d+)\\s?t\\b", "$1 trillion");
		return text;
	}

	private static final Pattern NUMERIC_COMMA_PATTERN = Pattern.compile("\\d{1,3}(,\\d{3})+");
	public static String removeNumericCommas(String input) {
		Matcher matcher = NUMERIC_COMMA_PATTERN.matcher(input);
		StringBuilder result = new StringBuilder();
		while (matcher.find()) {
			matcher.appendReplacement(result, matcher.group().replace(",", ""));
		}
		matcher.appendTail(result);
		return result.toString();
	}

	public static String escape(String text) {
		return text.replace("\\", "\\\\")
			.replace("\"", "\\\"")
			.replace("\b", "\\b")
			.replace("\f", "\\f")
			.replace("\n", "\\n")
			.replace("\r", "\\r")
			.replace("\t", "\\t");
	}

	public static String generateJson(String text, int voiceId) {
		text = escape(text);
		if(voiceId == -1) return String.format("{\"text\":\"%s\"}", text);
		else return String.format("{\"text\":\"%s\", \"speaker_id\":%d}", text, voiceId);
	}

	private static final Pattern patternTargetWithLevel = Pattern.compile("(.+)  \\(level-\\d+\\)");
	/**
	 * For MenuEntry menuTarget name.
	 * Keeps tag information, removes level information.
	 * For example <col=ffffff>Guard</col>  (level-32) -> Guard
	 * @return
	 */
	public static String removeLevelFromTargetName(String menuTarget) {
		Matcher matcher = patternTargetWithLevel.matcher(menuTarget);
		if (matcher.matches()) menuTarget = matcher.group(1);
		return menuTarget;
	}

	public static String removeTags(String input) {
		return input.replaceAll("<[^>]+>", "");
	}

	// Game variables: <int_0=115000000> defines a value and shows nothing, <int_0> or <int_0:spacer> shows it.
	// Seen names: int_0, int_kd, long_net, str_quest_name_0. The underscore keeps col, img, br, lt, gt, at, str apart.
	private static final Pattern VARIABLE_TAG_PATTERN =
		Pattern.compile("<([a-z]+_[a-z0-9_]+)(?:=([^>]*)|:[a-z0-9_]+)?>");
	// Colour macros such as @mes_hl_red@ or @ach_comp@. A typed '@' arrives escaped as <at>, so player text is safe.
	private static final Pattern COLOUR_MACRO_PATTERN = Pattern.compile("@[a-z][a-z0-9_]*@");
	private static final Pattern WHITESPACE_PATTERN = Pattern.compile("[\\s\\u00A0]+");

	/**
	 * Turns game chat, overhead and dialog markup into plain text for speech.
	 * Variables are filled in (as plain digits), colour macros and tags are removed,
	 * line breaks become spaces, and escaped characters (&lt;lt&gt;, &lt;gt&gt;, &lt;at&gt;, &lt;nbh&gt;) are decoded.
	 */
	public static String stripChatTags(String text) {
		if (text == null || text.isEmpty()) return text;
		text = resolveVariableTags(text);
		text = COLOUR_MACRO_PATTERN.matcher(text).replaceAll("");
		text = text.replace("-<br>", "-").replace("<br>", " ")
			.replace("-<n>", "-").replace("<n>", " ");
		// Removes the remaining tags and decodes <lt> <gt> <at> <nbh> in one pass, so typed text stays literal
		text = Text.unescapeJagex(text);
		return WHITESPACE_PATTERN.matcher(text).replaceAll(" ").trim();
	}

	// Left to right, because names are reused: <int_0=225><int_0:spacer> x Dragon bolts<int_0=560250> (<int_0:spacer> coins)
	static String resolveVariableTags(String text) {
		if (text.indexOf('<') < 0) return text;
		Map<String, String> values = new HashMap<>();
		Matcher matcher = VARIABLE_TAG_PATTERN.matcher(text);
		StringBuilder result = new StringBuilder();
		while (matcher.find()) {
			String replacement = "";
			if (matcher.group(2) != null) values.put(matcher.group(1), matcher.group(2));
			else replacement = values.getOrDefault(matcher.group(1), "");
			matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
		}
		matcher.appendTail(result);
		return result.toString();
	}

}
