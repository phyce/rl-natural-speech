package dev.phyce.naturalspeech.ui.panels;

import com.google.inject.Inject;
import dev.phyce.naturalspeech.errorlog.ErrorLogEntry;
import dev.phyce.naturalspeech.errorlog.PluginErrorLog;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.annotation.CheckForNull;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.materialtabs.MaterialTab;
import net.runelite.client.util.ImageUtil;

/**
 * "Error log" tab: the errors the plugin ran into this session, newest first, with Copy and Clear.
 *
 * <p>Entry text comes from outside the plugin (e.g. HTTP response bodies), so it is only ever shown in plain
 * {@link JTextArea}s, never in HTML labels or tooltips.
 */
public class ErrorLogPanel extends PluginPanel {
	public static final String TAB_ICON = "/dev/phyce/naturalspeech/ui/components/error.png";
	private static final String TAB_TOOLTIP = "Error log";
	private static final ImageIcon UNREAD_ICON;
	private static final ImageIcon IDLE_ICON;

	private static final int HEADER_PADDING = 10;
	private static final int LIST_PADDING = 6;
	private static final int ROW_STRIPE = 3;
	private static final int ROW_PADDING = 6;
	// widths text wraps at before the first layout pass, corrected by a second pass once laid out
	private static final int HEADER_TEXT_WIDTH = PluginPanel.PANEL_WIDTH - 2 * HEADER_PADDING;
	private static final int ROW_TEXT_WIDTH = PluginPanel.PANEL_WIDTH - 2 * LIST_PADDING - ROW_STRIPE - 2 * ROW_PADDING;
	private static final Color ERROR_COLOR = ColorScheme.PROGRESS_ERROR_COLOR;
	private static final Color WARN_COLOR = ColorScheme.PROGRESS_INPROGRESS_COLOR;
	private static final Font DETAILS_FONT = new Font(Font.MONOSPACED, Font.PLAIN, 11);
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
	private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

	static {
		BufferedImage icon = ImageUtil.loadImageResource(ErrorLogPanel.class, TAB_ICON);
		UNREAD_ICON = new ImageIcon(icon);
		IDLE_ICON = new ImageIcon(ImageUtil.luminanceScale(ImageUtil.grayscaleImage(icon), 0.61f));
	}

	private final PluginErrorLog errorLog;
	private final Runnable errorLogListener = this::scheduleRefresh;
	private final AtomicBoolean refreshQueued = new AtomicBoolean(false);
	// entry ids with their details open, only touched on the EDT
	private final Set<Long> expandedEntries = new HashSet<>();

	private final JPanel entryList = new JPanel(new DynamicGridLayout(0, 1, 0, 4));
	private final JLabel summaryLabel = new JLabel();
	private final JButton copyButton = new JButton("Copy");
	private final JButton clearButton = new JButton("Clear");
	private final Timer copyFeedbackTimer;

	@CheckForNull
	private MaterialTab tab;
	private boolean active = false;
	private boolean stale = true;

	@Inject
	ErrorLogPanel(PluginErrorLog errorLog) {
		super(false);
		this.errorLog = errorLog;

		setLayout(new BorderLayout());
		setBackground(ColorScheme.DARK_GRAY_COLOR);

		add(buildHeader(), BorderLayout.NORTH);

		entryList.setBorder(new EmptyBorder(0, LIST_PADDING, LIST_PADDING, LIST_PADDING));
		entryList.setOpaque(false);

		JPanel entryListWrapper = new FixedWidthPanel();
		entryListWrapper.setLayout(new BorderLayout());
		entryListWrapper.setOpaque(false);
		entryListWrapper.add(entryList, BorderLayout.NORTH);

		JScrollPane scrollPane = new JScrollPane(entryListWrapper);
		scrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		scrollPane.setBorder(BorderFactory.createEmptyBorder());
		// Can't use Short.MAX_VALUE like the docs say because of JDK-8079640
		scrollPane.setPreferredSize(new Dimension(0x7000, 0x7000));
		add(scrollPane, BorderLayout.CENTER);

		copyFeedbackTimer = new Timer(1500, e -> copyButton.setText("Copy"));
		copyFeedbackTimer.setRepeats(false);

		errorLog.addListener(errorLogListener);
		rebuild();
	}

	private JPanel buildHeader() {
		JLabel title = new JLabel("Error log");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(ColorScheme.BRAND_ORANGE);

		JTextArea description = wrappedText("Problems with Piper, ElevenLabs, downloads and the rest of the plugin "
				+ "this session. Click an entry for details, or copy the log to share it on Discord.",
			FontManager.getRunescapeSmallFont(), ColorScheme.LIGHT_GRAY_COLOR, HEADER_TEXT_WIDTH);

		summaryLabel.setFont(FontManager.getRunescapeSmallFont());
		summaryLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);

		copyButton.setToolTipText("Copy the whole log as text, e.g. to paste into Discord");
		copyButton.addActionListener(e -> copyToClipboard());

		clearButton.setToolTipText("Remove all entries");
		clearButton.addActionListener(e -> {
			int result = JOptionPane.showConfirmDialog(this, "Remove all error log entries?", "Clear error log",
				JOptionPane.YES_NO_OPTION);
			if (result == JOptionPane.YES_OPTION) {
				expandedEntries.clear();
				errorLog.clear();
			}
		});

		JPanel buttons = new JPanel(new GridLayout(1, 2, 5, 0));
		buttons.setOpaque(false);
		buttons.add(copyButton);
		buttons.add(clearButton);

		JPanel header = new JPanel(new DynamicGridLayout(0, 1, 0, 5));
		header.setOpaque(false);
		header.setBorder(new EmptyBorder(HEADER_PADDING, HEADER_PADDING, 8, HEADER_PADDING));
		header.add(title);
		header.add(description);
		header.add(buttons);
		header.add(summaryLabel);
		return header;
	}

	/**
	 * Lets the panel show unread errors on its tab: a red icon and the count in the tooltip.
	 */
	public void attachTab(MaterialTab tab) {
		this.tab = tab;
		updateTab();
	}

	private void scheduleRefresh() {
		// coalesce bursts of errors into a single repaint on the EDT
		if (refreshQueued.compareAndSet(false, true)) {
			SwingUtilities.invokeLater(() -> {
				refreshQueued.set(false);
				refresh();
			});
		}
	}

	private void refresh() {
		if (active) {
			errorLog.markSeen();
			rebuild();
		}
		else {
			// rebuilt when the tab is opened
			stale = true;
		}
		updateTab();
	}

	private void updateTab() {
		if (tab == null) return;
		int unseen = errorLog.getUnseenCount();
		tab.setIcon(unseen > 0 ? UNREAD_ICON : IDLE_ICON);
		tab.setToolTipText(unseen > 0 ? TAB_TOOLTIP + " (" + unseen + " new)" : TAB_TOOLTIP);
	}

	private void rebuild() {
		stale = false;
		List<ErrorLogEntry> entries = errorLog.getEntries();

		entryList.removeAll();
		if (entries.isEmpty()) {
			JTextArea empty = wrappedText("No errors so far. If speech goes quiet, look here first.",
				FontManager.getRunescapeSmallFont(), ColorScheme.LIGHT_GRAY_COLOR, ROW_TEXT_WIDTH);
			entryList.add(empty);
			summaryLabel.setText("No errors recorded");
		}
		else {
			for (ErrorLogEntry entry : entries) {
				entryList.add(buildRow(entry));
			}
			summaryLabel.setText(entries.size() + (entries.size() == 1 ? " entry" : " entries") + ", newest first");
		}
		copyButton.setEnabled(!entries.isEmpty());
		clearButton.setEnabled(!entries.isEmpty());

		relayout();
	}

	private void relayout() {
		revalidate();
		repaint();
		// Wrapped text only knows its height once it has its real width, so lay everything out once more.
		SwingUtilities.invokeLater(() -> {
			invalidateTree(this);
			revalidate();
			repaint();
		});
	}

	private static void invalidateTree(Component component) {
		component.invalidate();
		if (component instanceof Container) {
			for (Component child : ((Container) component).getComponents()) {
				invalidateTree(child);
			}
		}
	}

	private JPanel buildRow(ErrorLogEntry entry) {
		Color levelColor = entry.getLevel() == ErrorLogEntry.Level.ERROR ? ERROR_COLOR : WARN_COLOR;

		JPanel row = new JPanel(new BorderLayout(0, 2));
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		row.setBorder(new CompoundBorder(
			new MatteBorder(0, ROW_STRIPE, 0, 0, levelColor),
			new EmptyBorder(4, ROW_PADDING, 5, ROW_PADDING)));

		JLabel origin = new JLabel(formatTime(entry.getLastTimeMillis(), TIME) + "  " + entry.getSource());
		origin.setFont(FontManager.getRunescapeSmallFont());
		origin.setForeground(ColorScheme.LIGHT_GRAY_COLOR);

		JPanel meta = new JPanel(new BorderLayout(5, 0));
		meta.setOpaque(false);
		meta.add(origin, BorderLayout.WEST);
		if (entry.getCount() > 1) {
			JLabel count = new JLabel("x" + entry.getCount());
			count.setFont(FontManager.getRunescapeSmallFont());
			count.setForeground(levelColor);
			count.setToolTipText("Happened " + entry.getCount() + " times in a row, first at "
				+ formatTime(entry.getFirstTimeMillis(), TIME));
			meta.add(count, BorderLayout.EAST);
		}
		row.add(meta, BorderLayout.NORTH);

		row.add(wrappedText(entry.getMessage(), FontManager.getRunescapeFont(), Color.WHITE, ROW_TEXT_WIDTH),
			BorderLayout.CENTER);

		String detailText = entry.getDetails();
		if (detailText != null) {
			JTextArea details = wrappedText(detailText, DETAILS_FONT, ColorScheme.LIGHT_GRAY_COLOR, ROW_TEXT_WIDTH);
			details.setBorder(new EmptyBorder(4, 0, 0, 0));
			details.setVisible(expandedEntries.contains(entry.getId()));

			JLabel toggleHint = new JLabel();
			toggleHint.setFont(FontManager.getRunescapeSmallFont());
			toggleHint.setForeground(ColorScheme.BRAND_ORANGE);
			toggleHint.setText(details.isVisible() ? "Hide details" : "Show details");

			JPanel south = new JPanel(new BorderLayout());
			south.setOpaque(false);
			south.add(details, BorderLayout.CENTER);
			south.add(toggleHint, BorderLayout.SOUTH);
			row.add(south, BorderLayout.SOUTH);

			MouseAdapter toggle = new MouseAdapter() {
				@Override
				public void mouseClicked(MouseEvent event) {
					if (!SwingUtilities.isLeftMouseButton(event)) return;
					boolean expand = !details.isVisible();
					if (expand) expandedEntries.add(entry.getId());
					else expandedEntries.remove(entry.getId());
					details.setVisible(expand);
					toggleHint.setText(expand ? "Hide details" : "Show details");
					relayout();
				}
			};
			addMouseListenerDeep(row, toggle);
		}
		return row;
	}

	private static JTextArea wrappedText(String text, Font font, Color color, int initialWidth) {
		JTextArea area = new JTextArea(text);
		area.setFont(font);
		area.setForeground(color);
		area.setLineWrap(true);
		area.setWrapStyleWord(true);
		area.setEditable(false);
		area.setOpaque(false);
		area.setBorder(null);
		area.setSize(initialWidth, Short.MAX_VALUE);
		return area;
	}

	private static void addMouseListenerDeep(Component component, MouseAdapter listener) {
		component.addMouseListener(listener);
		component.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		if (component instanceof Container) {
			for (Component child : ((Container) component).getComponents()) {
				addMouseListenerDeep(child, listener);
			}
		}
	}

	private void copyToClipboard() {
		try {
			Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(buildPlainText()), null);
			copyButton.setText("Copied!");
		} catch (IllegalStateException e) {
			// clipboard is busy or unavailable
			copyButton.setText("Copy failed");
		}
		copyFeedbackTimer.restart();
	}

	private String buildPlainText() {
		List<ErrorLogEntry> entries = errorLog.getEntries();
		StringBuilder text = new StringBuilder()
			.append("Natural Speech error log, copied ").append(formatTime(System.currentTimeMillis(), DATE_TIME))
			.append(" (newest first)\n")
			.append("OS: ").append(System.getProperty("os.name")).append(' ').append(System.getProperty("os.version"))
			.append(" (").append(System.getProperty("os.arch")).append("), Java ")
			.append(System.getProperty("java.version")).append('\n');

		for (ErrorLogEntry entry : entries) {
			text.append('\n')
				.append('[').append(formatTime(entry.getLastTimeMillis(), DATE_TIME)).append("] ")
				.append(entry.getLevel()).append(' ')
				.append(entry.getSource()).append(": ")
				.append(entry.getMessage());
			if (entry.getCount() > 1) {
				text.append(" (x").append(entry.getCount())
					.append(", first at ").append(formatTime(entry.getFirstTimeMillis(), TIME)).append(')');
			}
			text.append('\n');

			String details = entry.getDetails();
			if (details != null) {
				for (String line : details.split("\n")) {
					text.append("    ").append(line).append('\n');
				}
			}
		}
		return text.toString();
	}

	private static String formatTime(long millis, DateTimeFormatter format) {
		return format.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
	}

	public void shutdown() {
		errorLog.removeListener(errorLogListener);
		copyFeedbackTimer.stop();
	}

	@Override
	public void onActivate() {
		active = true;
		errorLog.markSeen();
		if (stale) rebuild();
		updateTab();
	}

	@Override
	public void onDeactivate() {
		active = false;
	}
}
