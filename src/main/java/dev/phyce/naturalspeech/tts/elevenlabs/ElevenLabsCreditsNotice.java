package dev.phyce.naturalspeech.tts.elevenlabs;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.concurrent.atomic.AtomicBoolean;
import net.runelite.api.ChatMessageType;
import net.runelite.client.chat.ChatColorType;
import net.runelite.client.chat.ChatMessageBuilder;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;

@Singleton
public class ElevenLabsCreditsNotice {
	static final String MESSAGE = "Natural Speech: your ElevenLabs credits have run out, so ElevenLabs voices"
		+ " won't speak new lines until they renew.";

	private final ChatMessageManager chatMessageManager;
	private final AtomicBoolean shown = new AtomicBoolean(false);

	@Inject
	ElevenLabsCreditsNotice(ChatMessageManager chatMessageManager) {
		this.chatMessageManager = chatMessageManager;
	}

	void show() {
		if (!shown.compareAndSet(false, true)) return;

		chatMessageManager.queue(QueuedMessage.builder()
			.type(ChatMessageType.CONSOLE)
			.runeLiteFormattedMessage(new ChatMessageBuilder()
				.append(ChatColorType.HIGHLIGHT)
				.append(MESSAGE)
				.build())
			.build());
	}

	public void reset() {
		shown.set(false);
	}
}
