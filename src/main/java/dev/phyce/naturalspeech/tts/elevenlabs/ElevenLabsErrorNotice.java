package dev.phyce.naturalspeech.tts.elevenlabs;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.CheckForNull;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.client.chat.ChatColorType;
import net.runelite.client.chat.ChatMessageBuilder;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;

/**
 * Tells the player in the chatbox why ElevenLabs failed, once per reason, and writes every failure to the client log.
 * A reason can show again after {@link #reset()} (ElevenLabs restarted or the API key changed). The configured API key
 * is removed from everything shown or logged.
 */
@Slf4j
@Singleton
public class ElevenLabsErrorNotice {
	private static final int MIN_REDACTED_KEY_LENGTH = 8;
	private static final String REDACTED_KEY = "[API key removed]";

	private final ChatMessageManager chatMessageManager;
	private final NaturalSpeechConfig config;
	private final Set<String> shownReasons = ConcurrentHashMap.newKeySet();

	@Inject
	ElevenLabsErrorNotice(ChatMessageManager chatMessageManager, NaturalSpeechConfig config) {
		this.chatMessageManager = chatMessageManager;
		this.config = config;
	}

	/**
	 * Logs the failure and its details, and shows the failure in the chatbox unless its reason key was shown since the
	 * last {@link #reset()}. A null key only logs. Safe to call from any thread.
	 */
	void error(@CheckForNull String reasonKey, String failure, @CheckForNull String details) {
		failure = redact(failure);
		log.error(details == null ? failure : failure + "\n" + redact(details));
		if (reasonKey == null || !shownReasons.add(reasonKey)) return;

		// CONSOLE, not GAMEMESSAGE: the plugin never speaks console lines, so the notice isn't sent to ElevenLabs.
		chatMessageManager.queue(QueuedMessage.builder()
			.type(ChatMessageType.CONSOLE)
			.runeLiteFormattedMessage(new ChatMessageBuilder()
				.append(ChatColorType.HIGHLIGHT)
				.append("Natural Speech: " + failure + (failure.endsWith(".") ? "" : "."))
				.build())
			.build());
	}

	public void reset() {
		shownReasons.clear();
	}

	/** Removes the configured API key. Run it before shortening a text, so no part of the key is left. */
	String redact(String text) {
		String apiKey = config.elevenLabsApiKey();
		apiKey = apiKey == null ? "" : apiKey.trim();
		if (apiKey.length() < MIN_REDACTED_KEY_LENGTH) return text;
		return text.replace(apiKey, REDACTED_KEY);
	}
}
