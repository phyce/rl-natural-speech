package dev.phyce.naturalspeech.ui.panels;

import com.google.inject.Inject;
import dev.phyce.naturalspeech.books.BookLibrary;
import dev.phyce.naturalspeech.books.BookReader;
import dev.phyce.naturalspeech.books.LibraryAudio;
import dev.phyce.naturalspeech.books.ReadableKind;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Insets;
import java.text.DecimalFormat;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

public class LibraryPanel extends PluginPanel {
	private static final double BYTES_PER_MEGABYTE = 1024 * 1024;
	private static final double MEGABYTES_PER_GIGABYTE = 1024;

	private final BookLibrary library;
	private final LibraryAudio libraryAudio;
	private final BookReader bookReader;
	private final ClientThread clientThread;
	private final JButton clearCacheButton = new JButton();
	private final JPanel rows = new JPanel(new DynamicGridLayout(0, 1, 0, 6));
	private final Runnable refreshListener = () -> SwingUtilities.invokeLater(this::refresh);
	private final Runnable cacheSizeListener = () -> SwingUtilities.invokeLater(this::showCacheSize);

	@Inject
	public LibraryPanel(BookLibrary library, LibraryAudio libraryAudio, BookReader bookReader, ClientThread clientThread) {
		this.library = library;
		this.libraryAudio = libraryAudio;
		this.bookReader = bookReader;
		this.clientThread = clientThread;

		JLabel titleLabel = new JLabel("Library", JLabel.CENTER);
		titleLabel.setFont(new Font("Sans", Font.BOLD, 24));
		titleLabel.setBorder(new EmptyBorder(1, 0, 1, 0));
		add(titleLabel);
		add(hintLabel("Books, letters and notes you open in the game are kept here, with every page you turned to."));

		clearCacheButton.setToolTipText("Delete the saved audio of every book");
		clearCacheButton.addActionListener(event -> {
			if (confirm("Delete the saved audio of every book?", "Clear cache")) libraryAudio.clear();
		});
		add(clearCacheButton);

		rows.setOpaque(false);
		add(rows);

		library.addListener(refreshListener);
		bookReader.addListener(refreshListener);
		libraryAudio.addListener(cacheSizeListener);
		refresh();
		showCacheSize();
	}

	public void shutdown() {
		library.removeListener(refreshListener);
		bookReader.removeListener(refreshListener);
		libraryAudio.removeListener(cacheSizeListener);
	}

	private void showCacheSize() {
		clearCacheButton.setText("Clear cache (" + readableSize(libraryAudio.getSavedBytes()) + ")");
	}

	private static String readableSize(long bytes) {
		double megabytes = bytes / BYTES_PER_MEGABYTE;
		DecimalFormat oneDecimal = new DecimalFormat("0.#");
		if (megabytes < MEGABYTES_PER_GIGABYTE) return oneDecimal.format(megabytes) + " MB";
		return oneDecimal.format(megabytes / MEGABYTES_PER_GIGABYTE) + " GB";
	}

	private void refresh() {
		rows.removeAll();

		List<BookLibrary.LibraryBook> books = library.listBooks();
		if (books.isEmpty()) {
			rows.add(hintLabel("Nothing yet. Open a book, letter or note in the game and it shows up here."));
		}

		String readingTitle = bookReader.getReadingTitle();
		for (ReadableKind kind : ReadableKind.values()) {
			boolean sectionStarted = false;
			for (BookLibrary.LibraryBook book : books) {
				if (book.getKind() != kind) continue;

				if (!sectionStarted) rows.add(sectionLabel(kind));
				sectionStarted = true;
				rows.add(buildRow(book, book.getTitle().equals(readingTitle)));
			}
		}

		rows.revalidate();
		rows.repaint();
	}

	private JPanel buildRow(BookLibrary.LibraryBook book, boolean reading) {
		JLabel titleLabel = new JLabel(book.getTitle());
		titleLabel.setToolTipText(book.getTitle());

		JLabel pagesLabel = new JLabel(book.getPageCount() == 1 ? "1 page" : book.getPageCount() + " pages");
		pagesLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		pagesLabel.setFont(FontManager.getRunescapeSmallFont());

		JPanel text = new JPanel(new GridLayout(2, 1));
		text.setOpaque(false);
		text.add(titleLabel);
		text.add(pagesLabel);

		JButton playButton = new JButton(reading ? "Stop" : "Play");
		playButton.setMargin(new Insets(2, 6, 2, 6));
		playButton.addActionListener(event -> clientThread.invokeLater(() -> {
			if (reading) bookReader.stop();
			else if (!bookReader.playFromStart(book.getTitle())) SwingUtilities.invokeLater(this::showNoVoiceMessage);
		}));

		JPanel buttons = new JPanel(new GridLayout(0, 1, 0, 4));
		buttons.setOpaque(false);
		buttons.add(playButton);
		if (reading) {
			JButton nextPageButton = new JButton("Next page");
			nextPageButton.setMargin(new Insets(2, 6, 2, 6));
			nextPageButton.addActionListener(event -> clientThread.invokeLater(bookReader::skipPage));
			buttons.add(nextPageButton);
		}

		JButton deleteButton = new JButton("Delete");
		deleteButton.setMargin(new Insets(2, 6, 2, 6));
		deleteButton.addActionListener(event -> {
			if (!confirm("Delete " + book.getTitle() + " and its saved audio?", "Delete")) return;

			clientThread.invokeLater(() -> bookReader.deleteBook(book.getTitle()));
		});
		buttons.add(deleteButton);

		JPanel row = new JPanel(new BorderLayout(6, 0));
		row.setBorder(new EmptyBorder(6, 6, 6, 6));
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		row.add(text, BorderLayout.CENTER);
		row.add(buttons, BorderLayout.EAST);
		return row;
	}

	private void showNoVoiceMessage() {
		JOptionPane.showMessageDialog(this, "Start Piper or ElevenLabs to hear this.", "Library", JOptionPane.INFORMATION_MESSAGE);
	}

	private boolean confirm(String question, String title) {
		return JOptionPane.showConfirmDialog(this, question, title, JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
	}

	private static JLabel sectionLabel(ReadableKind kind) {
		JLabel label = new JLabel(kind.getLabel());
		label.setFont(FontManager.getRunescapeBoldFont());
		label.setForeground(ColorScheme.BRAND_ORANGE);
		label.setBorder(new EmptyBorder(6, 0, 0, 0));
		return label;
	}

	private static JLabel hintLabel(String text) {
		JLabel label = new JLabel("<html><body style='width:160px'>" + text + "</body></html>");
		label.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		label.setFont(label.getFont().deriveFont(Font.PLAIN, 11f));
		label.setBorder(new EmptyBorder(0, 0, 4, 0));
		return label;
	}
}
