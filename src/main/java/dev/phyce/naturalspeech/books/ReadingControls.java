package dev.phyce.naturalspeech.books;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import javax.annotation.CheckForNull;
import javax.swing.SwingUtilities;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.input.MouseListener;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

@Singleton
public class ReadingControls extends Overlay implements MouseListener {
	private static final String NO_VOICE_MESSAGE = "Natural Speech: start Piper or ElevenLabs to hear this.";
	private static final Color BACKGROUND_COLOUR = new Color(62, 53, 41);
	private static final Color BORDER_COLOUR = new Color(20, 17, 13);
	private static final Color LABEL_COLOUR = new Color(0xff981f);
	private static final Color HOVER_COLOUR = new Color(0xffbd70);
	private static final int PADDING = 5;
	private static final int ICON_SIZE = 7;
	private static final int ICON_GAP = 5;
	private static final int CONTROL_GAP = 4;
	private static final int MARGIN = 3;

	private enum Control {
		READ("Play audiobook"),
		STOP("Stop reading"),
		NEXT_PAGE("Next page"),
		PLAY_PAGE("Play this page");

		private final String label;

		Control(String label) {
			this.label = label;
		}
	}

	private final Client client;
	private final NaturalSpeechConfig config;
	private final BookReader bookReader;
	private final ClientThread clientThread;
	private final ChatMessageManager chatMessageManager;
	private volatile Map<Control, Rectangle> controlAreas = Map.of();
	@CheckForNull
	private volatile Control hovered;

	@Inject
	public ReadingControls(Client client, NaturalSpeechConfig config, BookReader bookReader, ClientThread clientThread,
						   ChatMessageManager chatMessageManager) {
		this.client = client;
		this.config = config;
		this.bookReader = bookReader;
		this.clientThread = clientThread;
		this.chatMessageManager = chatMessageManager;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	@Override
	public Dimension render(Graphics2D graphics) {
		Rectangle readable = config.showReadingButtons() ? bookReader.getOpenBounds() : null;
		if (readable == null) {
			controlAreas = Map.of();
			return null;
		}

		List<Control> controls = shownControls();
		graphics.setFont(FontManager.getRunescapeFont());
		FontMetrics metrics = graphics.getFontMetrics();
		int height = metrics.getAscent() + PADDING * 2;
		int y = readable.y - height - MARGIN;
		if (y < 0) y = readable.y + readable.height + MARGIN;

		Map<Control, Rectangle> areas = new EnumMap<>(Control.class);
		int right = readable.x + readable.width;
		for (int index = controls.size() - 1; index >= 0; index--) {
			Control control = controls.get(index);
			int width = PADDING + ICON_SIZE + ICON_GAP + metrics.stringWidth(control.label) + PADDING;
			Rectangle area = new Rectangle(right - width, y, width, height);
			drawControl(graphics, metrics, control, area);
			areas.put(control, area);
			right -= width + CONTROL_GAP;
		}
		controlAreas = areas;
		return null;
	}

	@Override
	public MouseEvent mousePressed(MouseEvent event) {
		Control control = controlAt(event);
		if (control == null) return event;

		if (SwingUtilities.isLeftMouseButton(event)) clientThread.invoke(() -> press(control));
		event.consume();
		return event;
	}

	@Override
	public MouseEvent mouseReleased(MouseEvent event) {
		if (controlAt(event) != null) event.consume();
		return event;
	}

	@Override
	public MouseEvent mouseClicked(MouseEvent event) {
		if (controlAt(event) != null) event.consume();
		return event;
	}

	@Override
	public MouseEvent mouseMoved(MouseEvent event) {
		hovered = controlAt(event);
		return event;
	}

	@Override
	public MouseEvent mouseDragged(MouseEvent event) {
		return event;
	}

	@Override
	public MouseEvent mouseEntered(MouseEvent event) {
		return event;
	}

	@Override
	public MouseEvent mouseExited(MouseEvent event) {
		hovered = null;
		return event;
	}

	private List<Control> shownControls() {
		boolean reading = bookReader.isReadingShown();
		if (bookReader.isSinglePageShown()) return List.of(reading ? Control.STOP : Control.READ);

		return reading ? List.of(Control.STOP, Control.NEXT_PAGE, Control.PLAY_PAGE) : List.of(Control.READ, Control.PLAY_PAGE);
	}

	private void press(Control control) {
		switch (control) {
			case READ:
				if (!bookReader.readShownBookFromStart()) showNoVoiceMessage();
				break;
			case STOP:
				bookReader.stop();
				break;
			case NEXT_PAGE:
				bookReader.skipPage();
				break;
			case PLAY_PAGE:
				if (!bookReader.readFromShownPage()) showNoVoiceMessage();
				break;
		}
	}

	private void showNoVoiceMessage() {
		chatMessageManager.queue(QueuedMessage.builder()
			.type(ChatMessageType.CONSOLE)
			.runeLiteFormattedMessage(NO_VOICE_MESSAGE)
			.build());
	}

	@CheckForNull
	private Control controlAt(MouseEvent event) {
		if (client.getGameState() != GameState.LOGGED_IN) return null;

		for (Map.Entry<Control, Rectangle> entry : controlAreas.entrySet()) {
			if (entry.getValue().contains(event.getPoint())) return entry.getKey();
		}
		return null;
	}

	private void drawControl(Graphics2D graphics, FontMetrics metrics, Control control, Rectangle area) {
		graphics.setColor(BACKGROUND_COLOUR);
		graphics.fill(area);
		graphics.setColor(BORDER_COLOUR);
		graphics.drawRect(area.x, area.y, area.width - 1, area.height - 1);

		Color colour = control == hovered ? HOVER_COLOUR : LABEL_COLOUR;
		int iconX = area.x + PADDING;
		int iconY = area.y + (area.height - ICON_SIZE) / 2;
		graphics.setColor(colour);
		switch (control) {
			case STOP:
				graphics.fillRect(iconX, iconY, ICON_SIZE, ICON_SIZE);
				break;
			case NEXT_PAGE:
				graphics.fillPolygon(new int[] {iconX, iconX + ICON_SIZE - 2, iconX}, new int[] {iconY, iconY + ICON_SIZE / 2, iconY + ICON_SIZE}, 3);
				graphics.fillRect(iconX + ICON_SIZE - 2, iconY, 2, ICON_SIZE);
				break;
			default:
				graphics.fillPolygon(new int[] {iconX, iconX + ICON_SIZE, iconX}, new int[] {iconY, iconY + ICON_SIZE / 2, iconY + ICON_SIZE}, 3);
				break;
		}

		int labelX = iconX + ICON_SIZE + ICON_GAP;
		int labelY = area.y + PADDING + metrics.getAscent();
		graphics.setColor(Color.BLACK);
		graphics.drawString(control.label, labelX + 1, labelY + 1);
		graphics.setColor(colour);
		graphics.drawString(control.label, labelX, labelY);
	}
}
