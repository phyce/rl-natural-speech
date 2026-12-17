package dev.phyce.naturalspeech;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.annotation.CheckForNull;
import net.runelite.api.ChatMessageType;

/**
 * Tells player overhead text that is a chat message apart from overhead text that isn't.
 * <p>
 * Public chat also sets the speaker's overhead text, so every public message arrives a second time as an
 * OverheadTextChanged. The client sets both while reading the same player update, but the order between the two
 * events isn't guaranteed, and plugins such as Chat Filter or Emojis may rewrite the overhead text once more.
 * So overhead changes are collected per player and decided at the end of the client tick (invokeAtTickEnd):
 * if the player sent public chat within a game tick of it, the overhead text is chat and is skipped (chat is
 * spoken, or muted, by the chat message itself). Either order works as long as both events arrive in the same
 * client tick; a chat message that arrived earlier is caught by the game tick window.
 * <p>
 * Client thread only.
 */
class PlayerOverheadText {

	// A chat message this many ticks before or after the overhead change still counts as its source
	private static final int CHAT_TICK_WINDOW = 1;
	private static final int MAX_REMEMBERED_SPEAKERS = 200;

	private final Map<String, Integer> lastChatTick = new LinkedHashMap<String, Integer>() {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Integer> eldest) {
			return size() > MAX_REMEMBERED_SPEAKERS;
		}
	};
	private final Map<String, String> pending = new HashMap<>();

	/**
	 * Remember that this player sent a message that also sets their overhead text.
	 */
	void onChatMessage(ChatMessageType type, String standardizedName, int tick) {
		switch (type) {
			case PUBLICCHAT:
			case MODCHAT:
			case AUTOTYPER:
			case MODAUTOTYPER:
				// re-insert so the most recent speakers are kept
				lastChatTick.remove(standardizedName);
				lastChatTick.put(standardizedName, tick);
				break;
			default:
				break;
		}
	}

	/**
	 * Keeps the latest overhead text for the player until {@link #take} is called.
	 *
	 * @return true for the player's first change since the last take, schedule a take for it
	 */
	boolean offer(String standardizedName, String text) {
		return pending.put(standardizedName, text) == null;
	}

	/**
	 * @return the player's latest overhead text, or null if it came from a chat message
	 */
	@CheckForNull
	String take(String standardizedName, int overheadTick) {
		String text = pending.remove(standardizedName);
		if (text == null) return null;

		Integer chatTick = lastChatTick.get(standardizedName);
		if (chatTick != null && Math.abs(overheadTick - chatTick) <= CHAT_TICK_WINDOW) return null;
		return text;
	}
}
