package dev.phyce.naturalspeech.spamdetection;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import dev.phyce.naturalspeech.utils.TextUtil;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;

// Natural Speech's own word lists. Unlike ChatFilterPluglet, they don't need RuneLite's Chat Filter plugin,
// they don't hide anything on screen, and they also apply to NPC overheads and dialogs.
//
// Both lists use the same format: one entry per line, not case-sensitive.
// An entry matches whole words anywhere in the message, and '*' matches any text,
// so "noob" matches "you noob!" but not "noobs", while "noob*" matches both.
@Slf4j
@Singleton
public class MessageFilter {

	private static final String WORD_CHAR = "[\\p{L}\\p{N}]";

	private final NaturalSpeechConfig config;

	// Recompiled only when the config text changes. Only used from the client thread.
	private PatternList mutedWords = PatternList.EMPTY;
	private PatternList listedSystemMessages = PatternList.EMPTY;

	@Inject
	public MessageFilter(NaturalSpeechConfig config) {
		this.config = config;
	}

	public boolean containsMutedWord(String text) {
		mutedWords = mutedWords.withSource(config.mutedWords());
		return mutedWords.matches(text);
	}

	public boolean isSystemMessageAllowed(String text) {
		if (!config.onlyListedSystemMessages()) return true;
		listedSystemMessages = listedSystemMessages.withSource(config.listedSystemMessages());
		return listedSystemMessages.matches(text);
	}

	static Pattern compileEntry(String entry) {
		String trimmed = entry.trim();
		// a line made of only wildcards would match every message
		if (trimmed.replace("*", "").trim().isEmpty()) return null;

		StringBuilder regex = new StringBuilder();
		if (isWordChar(trimmed.charAt(0))) regex.append("(?<!").append(WORD_CHAR).append(")");

		StringBuilder literal = new StringBuilder();
		for (int i = 0; i < trimmed.length(); i++) {
			char c = trimmed.charAt(i);
			if (c == '*') {
				appendLiteral(regex, literal);
				if (!endsWith(regex, ".*")) regex.append(".*");
			}
			else if (Character.isWhitespace(c)) {
				appendLiteral(regex, literal);
				if (!endsWith(regex, "\\s+")) regex.append("\\s+");
			}
			else {
				literal.append(c);
			}
		}
		appendLiteral(regex, literal);

		if (isWordChar(trimmed.charAt(trimmed.length() - 1))) regex.append("(?!").append(WORD_CHAR).append(")");

		return Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
	}

	private static void appendLiteral(StringBuilder regex, StringBuilder literal) {
		if (literal.length() == 0) return;
		regex.append(Pattern.quote(literal.toString()));
		literal.setLength(0);
	}

	private static boolean endsWith(StringBuilder builder, String suffix) {
		int start = builder.length() - suffix.length();
		return start >= 0 && builder.indexOf(suffix, start) == start;
	}

	private static boolean isWordChar(char c) {
		return Character.isLetterOrDigit(c);
	}

	private static final class PatternList {
		static final PatternList EMPTY = new PatternList("", Collections.emptyList());

		final String source;
		final List<Pattern> patterns;

		PatternList(String source, List<Pattern> patterns) {
			this.source = source;
			this.patterns = patterns;
		}

		PatternList withSource(String newSource) {
			if (newSource == null) newSource = "";
			if (newSource.equals(source)) return this;

			List<Pattern> compiled = new ArrayList<>();
			for (String line : newSource.split("\n")) {
				Pattern pattern = compileEntry(line);
				if (pattern != null) compiled.add(pattern);
			}
			log.trace("Compiled {} message filter entries", compiled.size());
			return new PatternList(newSource, compiled);
		}

		boolean matches(String text) {
			if (text == null || patterns.isEmpty()) return false;
			// dialog widget text has <br> line breaks, which must still separate words
			String normalized = TextUtil.stripChatTags(text.replace("<br>", " ")).replace('\u00A0', ' ');
			for (Pattern pattern : patterns) {
				if (pattern.matcher(normalized).find()) return true;
			}
			return false;
		}
	}
}
