package dev.phyce.naturalspeech.spamdetection;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Singleton
public class MessageDuplicateSuppressor {

	// Several recent lines are remembered per source, so A/B/A/B alternation is caught, not only A/A.
	private static final int MAX_TEXTS_PER_SOURCE = 10;
	private static final int MAX_SOURCES = 256;

	private final NaturalSpeechConfig config;

	// source -> (text -> time it was last let through), least recently used source evicted first
	private final Map<String, Map<String, Long>> recentBySource = new LinkedHashMap<>(16, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Map<String, Long>> eldest) {
			return size() > MAX_SOURCES;
		}
	};

	@Inject
	public MessageDuplicateSuppressor(NaturalSpeechConfig config) {
		this.config = config;
	}

	public boolean shouldSuppress(String sourceKey, String text) {
		if (!config.messageDuplicateSuppressorEnabled()) return false;
		if (sourceKey == null || text == null || text.isEmpty()) return false;

		long now = System.currentTimeMillis();
		long windowMs = config.messageDuplicateWindow() * 1000L;

		Map<String, Long> recent = recentBySource.computeIfAbsent(sourceKey, key -> new RecentTexts());
		recent.values().removeIf(timestampMs -> (now - timestampMs) >= windowMs);

		if (recent.containsKey(text)) {
			log.trace("Suppressing repeated message from {}: {}", sourceKey, text);
			return true;
		}

		recent.put(text, now);
		return false;
	}

	private static final class RecentTexts extends LinkedHashMap<String, Long> {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
			return size() > MAX_TEXTS_PER_SOURCE;
		}
	}
}
