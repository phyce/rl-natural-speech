package dev.phyce.naturalspeech.tts.elevenlabs;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.annotation.CheckForNull;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Singleton
public class ElevenLabsErrorNotice {
	private static final int MIN_REDACTED_KEY_LENGTH = 8;
	private static final String REDACTED_KEY = "[API key removed]";

	private final NaturalSpeechConfig config;
	private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

	@Getter
	@CheckForNull
	private volatile String latestError;

	@Inject
	ElevenLabsErrorNotice(NaturalSpeechConfig config) {
		this.config = config;
	}

	void error(String failure, @CheckForNull String playerMessage, @CheckForNull String details) {
		failure = redact(failure);
		log.error(details == null ? failure : failure + "\n" + redact(details));
		latestError = playerMessage == null ? failure : playerMessage;
		notifyListeners();
	}

	public void addListener(Runnable listener) {
		listeners.add(listener);
	}

	public void reset() {
		if (latestError == null) return;

		latestError = null;
		notifyListeners();
	}

	String redact(String text) {
		String apiKey = config.elevenLabsApiKey();
		apiKey = apiKey == null ? "" : apiKey.trim();
		if (apiKey.length() < MIN_REDACTED_KEY_LENGTH) return text;
		return text.replace(apiKey, REDACTED_KEY);
	}

	private void notifyListeners() {
		for (Runnable listener : listeners) {
			listener.run();
		}
	}
}
