package dev.phyce.naturalspeech.tts.elevenlabs;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.concurrent.atomic.AtomicBoolean;
import net.runelite.api.ChatMessageType;
import net.runelite.client.chat.ChatColorType;
import net.runelite.client.chat.ChatMessageBuilder;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;

/**
 * Tells the player in the chatbox, once, that ElevenLabs refused a line because the account is out of credits.
 * Later failures only go to the error log, until {@link #reset()} is called (ElevenLabs restarted or the API key
 * changed).
 */
@Singleton
public class ElevenLabsCreditsNotice {
	static final String MESSAGE = "Natural Speech: your ElevenLabs credits have run out, so ElevenLabs voices"
		+ " won't speak new lines until they renew. The Error log tab has the details.";

	private final ChatMessageManager chatMessageManager;
	private final AtomicBoolean shown = new AtomicBoolean(false);

	@Inject
	ElevenLabsCreditsNotice(ChatMessageManager chatMessageManager) {
		this.chatMessageManager = chatMessageManager;
	}

	/**
	 * Shows the notice unless it was already shown since the last {@link #reset()}. Safe to call from any thread, the
	 * message is queued and added to the chatbox on the client thread.
	 */
	void show() {
		if (!shown.compareAndSet(false, true)) return;

		// CONSOLE, not GAMEMESSAGE: the plugin never speaks console lines, so the notice isn't sent to ElevenLabs.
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
