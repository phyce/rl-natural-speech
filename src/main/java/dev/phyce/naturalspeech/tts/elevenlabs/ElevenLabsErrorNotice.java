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

	void error(@CheckForNull String reasonKey, String failure, @CheckForNull String details) {
		error(reasonKey, failure, null, details);
	}

	void error(@CheckForNull String reasonKey, String failure, @CheckForNull String playerMessage,
			   @CheckForNull String details) {
		failure = redact(failure);
		log.error(details == null ? failure : failure + "\n" + redact(details));
		if (reasonKey == null) return;
		String chatText = playerMessage == null ? failure : playerMessage;
		if (!shownReasons.add(playerMessage == null ? reasonKey : playerMessage)) return;

		chatMessageManager.queue(QueuedMessage.builder()
			.type(ChatMessageType.CONSOLE)
			.runeLiteFormattedMessage(new ChatMessageBuilder()
				.append(ChatColorType.HIGHLIGHT)
				.append("Natural Speech: " + chatText + (chatText.endsWith(".") ? "" : "."))
				.build())
			.build());
	}

	public void reset() {
		shownReasons.clear();
	}

	String redact(String text) {
		String apiKey = config.elevenLabsApiKey();
		apiKey = apiKey == null ? "" : apiKey.trim();
		if (apiKey.length() < MIN_REDACTED_KEY_LENGTH) return text;
		return text.replace(apiKey, REDACTED_KEY);
	}
}
