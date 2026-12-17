package dev.phyce.naturalspeech;

import com.google.inject.Inject;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import static dev.phyce.naturalspeech.configs.NaturalSpeechConfig.CONFIG_GROUP;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig.ConfigKeys;
import dev.phyce.naturalspeech.spamdetection.MessageFilter;
import javax.annotation.CheckForNull;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.MenuAction;
import net.runelite.api.MessageNode;
import net.runelite.api.Point;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.util.Text;

/**
 * Right-click "Mute message" on a game, system or NPC line in the chatbox. It adds the line to the muted words list
 * (Mute > Messages containing), with numbers replaced by * so the entry keeps matching when they change.
 *
 * <p>Game messages have no right-click options of their own, so there is no menu entry to attach this to. The line
 * under the mouse is found from the chatbox widgets when the menu opens, and then matched to its chat message.
 */
@Slf4j
public class MuteMessageMenu {
	private static final String OPTION = "Mute message";
	private static final int MAX_TARGET_LENGTH = 40;
	// The chatbox builds each line as 4 dynamic children of its scroll area: sender, message, clan name, rank icon.
	private static final int CHILDREN_PER_LINE = 4;
	private static final int MESSAGE_CHILD = 1;

	private final Client client;
	private final ConfigManager configManager;
	private final NaturalSpeechConfig config;
	private final MessageFilter messageFilter;

	@Inject
	public MuteMessageMenu(Client client, ConfigManager configManager, NaturalSpeechConfig config,
						   MessageFilter messageFilter) {
		this.client = client;
		this.configManager = configManager;
		this.config = config;
		this.messageFilter = messageFilter;
	}

	/**
	 * Adds "Mute message" if the menu was opened on a chatbox line that can be muted and isn't muted yet.
	 * Call from MenuOpened, on the client thread.
	 */
	public void addMenuEntry() {
		ChatLine line = findLineUnderMouse();
		if (line == null || !canMute(line.getType())) return;
		if (messageFilter.containsMutedWord(line.getText())) return;

		String entry = MessageFilter.mutedEntryFor(line.getText());
		if (entry == null) return;

		client.createMenuEntry(1)
			.setOption(OPTION)
			.setTarget(Text.escapeJagex(shorten(entry)))
			.setType(MenuAction.RUNELITE)
			.onClick(e -> mute(entry));
	}

	// Player chat is left out: Voice > Mute already mutes the player, and muted words match anywhere in a message,
	// so adding a player's line would mute anyone who says those words. Console lines are never spoken.
	private static boolean canMute(ChatMessageType type) {
		switch (type) {
			case PUBLICCHAT:
			case MODCHAT:
			case PRIVATECHAT:
			case PRIVATECHATOUT:
			case MODPRIVATECHAT:
			case FRIENDSCHAT:
			case CLAN_CHAT:
			case CLAN_GUEST_CHAT:
			case CLAN_GIM_CHAT:
			case AUTOTYPER:
			case MODAUTOTYPER:
			case CONSOLE:
				return false;
			default:
				return true;
		}
	}

	@CheckForNull
	private ChatLine findLineUnderMouse() {
		Widget scrollArea = client.getWidget(InterfaceID.Chatbox.SCROLLAREA);
		if (scrollArea == null || scrollArea.isHidden()) return null;

		Point mouse = client.getMouseCanvasPosition();
		if (mouse == null || !scrollArea.getBounds().contains(mouse.getX(), mouse.getY())) return null;

		Widget[] children = scrollArea.getChildren();
		if (children == null) return null;

		// The lines are laid out in the scrolled content of the scroll area, so compare in content coordinates.
		Point origin = scrollArea.getCanvasLocation();
		int x = mouse.getX() - origin.getX() + scrollArea.getScrollX();
		int y = mouse.getY() - origin.getY() + scrollArea.getScrollY();

		for (int index = 0; index < children.length; index++) {
			Widget child = children[index];
			if (child == null || child.isHidden()) continue;
			if (x < child.getRelativeX() || x >= child.getRelativeX() + child.getWidth()) continue;
			if (y < child.getRelativeY() || y >= child.getRelativeY() + child.getHeight()) continue;

			int firstChild = index - index % CHILDREN_PER_LINE;
			return findLine(lineText(scrollArea.getChild(firstChild + MESSAGE_CHILD), scrollArea.getChild(firstChild)));
		}
		return null;
	}

	// A line with a sender has the message in its second child. A line without one may be built as a single text
	// child, so fall back to the first child only when the second is empty, never to a sender next to a message.
	@CheckForNull
	private static String lineText(@CheckForNull Widget messageWidget, @CheckForNull Widget firstWidget) {
		if (hasText(messageWidget)) return messageWidget.getText();
		if (hasText(firstWidget)) return firstWidget.getText();
		return null;
	}

	private static boolean hasText(@CheckForNull Widget widget) {
		return widget != null && !widget.isHidden() && widget.getText() != null && !widget.getText().isBlank();
	}

	/**
	 * The message widget shows the message text, sometimes after a prefix such as the Timestamps plugin's time.
	 * The line is the message whose text the widget text ends with: the longest such match, then the newest.
	 * The message's own text is what gets muted, since that is what the filter checks.
	 */
	@CheckForNull
	private ChatLine findLine(@CheckForNull String widgetText) {
		if (widgetText == null) return null;
		String line = MessageFilter.oneLine(widgetText);
		if (line.isEmpty()) return null;

		MessageNode best = null;
		String bestText = null;
		int bestLength = 0;
		for (MessageNode node : client.getMessages()) {
			String value = node.getValue();
			if (value == null) continue;

			String text = value;
			int length = matchLength(line, value);
			// NPC dialog and overhead lines are stored as "Name|text", and the chatbox shows the name separately
			int pipe = value.indexOf('|');
			if (length == 0 && pipe >= 0) {
				text = value.substring(pipe + 1);
				length = matchLength(line, text);
			}
			if (length == 0) continue;

			if (best == null || length > bestLength
				|| (length == bestLength && node.getTimestamp() > best.getTimestamp())) {
				best = node;
				bestText = text;
				bestLength = length;
			}
		}
		return best == null ? null : new ChatLine(best.getType(), bestText);
	}

	// how much of the end of the line this message text covers, 0 if it isn't the end of the line
	private static int matchLength(String line, String messageText) {
		String text = MessageFilter.oneLine(messageText);
		if (text.isEmpty() || !line.endsWith(text)) return 0;

		// "hello" must not match a line ending in "othello"
		int prefixLength = line.length() - text.length();
		if (prefixLength > 0 && Character.isLetterOrDigit(line.charAt(prefixLength - 1))) return 0;
		return text.length();
	}

	private void mute(String entry) {
		String current = config.mutedWords();
		if (current == null) current = "";

		for (String line : current.split("\n")) {
			if (line.trim().equalsIgnoreCase(entry)) {
				feedback("\"" + Text.escapeJagex(entry) + "\" is already muted.");
				return;
			}
		}

		String existing = current.stripTrailing();
		configManager.setConfiguration(CONFIG_GROUP, ConfigKeys.MUTED_WORDS,
			existing.isEmpty() ? entry : existing + "\n" + entry);
		log.debug("Muted message entry added: {}", entry);
		feedback("Muted \"" + Text.escapeJagex(entry)
			+ "\". To undo, remove it from 'Messages containing' in the plugin's Mute settings.");
	}

	private static String shorten(String entry) {
		if (entry.length() <= MAX_TARGET_LENGTH) return entry;
		return entry.substring(0, MAX_TARGET_LENGTH - 3) + "...";
	}

	private void feedback(String message) {
		client.addChatMessage(ChatMessageType.CONSOLE, "", "Natural Speech: " + message, null);
	}

	@Value
	private static class ChatLine {
		ChatMessageType type;
		String text;
	}
}
