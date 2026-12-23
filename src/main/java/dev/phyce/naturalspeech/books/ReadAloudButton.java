package dev.phyce.naturalspeech.books;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import javax.annotation.CheckForNull;
import javax.swing.SwingUtilities;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.input.MouseListener;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

@Singleton
public class ReadAloudButton extends Overlay implements MouseListener {
	private static final String READ_LABEL = "Read aloud";
	private static final String STOP_LABEL = "Stop reading";
	private static final Color BACKGROUND_COLOUR = new Color(62, 53, 41);
	private static final Color BORDER_COLOUR = new Color(20, 17, 13);
	private static final Color LABEL_COLOUR = new Color(0xff981f);
	private static final Color HOVER_COLOUR = new Color(0xffbd70);
	private static final int PADDING = 5;
	private static final int ICON_SIZE = 7;
	private static final int ICON_GAP = 5;
	private static final int MARGIN = 3;

	private final BookReader bookReader;
	private final ClientThread clientThread;
	@CheckForNull
	private volatile Rectangle buttonArea;
	private volatile boolean hovered;

	@Inject
	public ReadAloudButton(BookReader bookReader, ClientThread clientThread) {
		this.bookReader = bookReader;
		this.clientThread = clientThread;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	@Override
	public Dimension render(Graphics2D graphics) {
		Rectangle readable = bookReader.getOpenBounds();
		if (readable == null) {
			buttonArea = null;
			return null;
		}

		boolean reading = bookReader.isReadingShown();
		String label = reading ? STOP_LABEL : READ_LABEL;
		graphics.setFont(FontManager.getRunescapeFont());
		FontMetrics metrics = graphics.getFontMetrics();
		int width = PADDING + ICON_SIZE + ICON_GAP + metrics.stringWidth(label) + PADDING;
		int height = metrics.getAscent() + PADDING * 2;
		int x = readable.x + readable.width - width;
		int y = readable.y - height - MARGIN;
		if (y < 0) y = readable.y + readable.height + MARGIN;

		Rectangle area = new Rectangle(x, y, width, height);
		buttonArea = area;

		graphics.setColor(BACKGROUND_COLOUR);
		graphics.fill(area);
		graphics.setColor(BORDER_COLOUR);
		graphics.drawRect(x, y, width - 1, height - 1);

		Color colour = hovered ? HOVER_COLOUR : LABEL_COLOUR;
		int iconX = x + PADDING;
		int iconY = y + (height - ICON_SIZE) / 2;
		graphics.setColor(colour);
		if (reading) {
			graphics.fillRect(iconX, iconY, ICON_SIZE, ICON_SIZE);
		}
		else {
			graphics.fillPolygon(new int[] {iconX, iconX + ICON_SIZE, iconX}, new int[] {iconY, iconY + ICON_SIZE / 2, iconY + ICON_SIZE}, 3);
		}

		int labelX = iconX + ICON_SIZE + ICON_GAP;
		int labelY = y + PADDING + metrics.getAscent();
		graphics.setColor(Color.BLACK);
		graphics.drawString(label, labelX + 1, labelY + 1);
		graphics.setColor(colour);
		graphics.drawString(label, labelX, labelY);
		return null;
	}

	@Override
	public MouseEvent mousePressed(MouseEvent event) {
		if (!isOnButton(event)) return event;

		if (SwingUtilities.isLeftMouseButton(event)) clientThread.invoke(bookReader::toggleShownBook);
		event.consume();
		return event;
	}

	@Override
	public MouseEvent mouseReleased(MouseEvent event) {
		if (isOnButton(event)) event.consume();
		return event;
	}

	@Override
	public MouseEvent mouseClicked(MouseEvent event) {
		if (isOnButton(event)) event.consume();
		return event;
	}

	@Override
	public MouseEvent mouseMoved(MouseEvent event) {
		hovered = isOnButton(event);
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
		hovered = false;
		return event;
	}

	private boolean isOnButton(MouseEvent event) {
		Rectangle area = buttonArea;
		return area != null && area.contains(event.getPoint());
	}
}
