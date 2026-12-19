package dev.phyce.naturalspeech.books;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import dev.phyce.naturalspeech.exceptions.VoiceSelectionOutOfOption;
import dev.phyce.naturalspeech.tts.MagicUsernames;
import dev.phyce.naturalspeech.tts.TextToSpeech;
import dev.phyce.naturalspeech.tts.VoiceID;
import dev.phyce.naturalspeech.tts.VoiceManager;
import dev.phyce.naturalspeech.utils.TextUtil;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.CheckForNull;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.FontID;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.JavaScriptCallback;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetPositionMode;
import net.runelite.api.widgets.WidgetTextAlignment;
import net.runelite.api.widgets.WidgetType;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.util.Text;

@Slf4j
@Singleton
public class BookReader {
	private static final int BUTTON_COLOUR = 0xff981f;
	private static final int BUTTON_HOVER_COLOUR = 0xffbd70;
	private static final int BUTTON_WIDTH = 90;
	private static final int BUTTON_GAP = 8;
	private static final String READ_LABEL = "Read aloud";
	private static final String STOP_LABEL = "Stop reading";
	private static final Pattern PAGE_NUMBER = Pattern.compile("\\d{1,6}");

	private static final List<BookInterface> BOOK_INTERFACES = List.of(
		new BookInterface(InterfaceID.BOOK, InterfaceID.Book.TITLE, InterfaceID.Book.CLOSE_BUTTON,
			InterfaceID.Book.PAGE_LEFT_NUMBER, InterfaceID.Book.PAGE_LEFT_TEXT,
			InterfaceID.Book.PAGE_RIGHT_NUMBER, InterfaceID.Book.PAGE_RIGHT_TEXT),
		new BookInterface(InterfaceID.INDEXED_BOOK, InterfaceID.IndexedBook.TITLE, InterfaceID.IndexedBook.CLOSE_BUTTON,
			InterfaceID.IndexedBook.PAGE_LEFT_NUMBER, InterfaceID.IndexedBook.PAGE_LEFT_TEXT,
			InterfaceID.IndexedBook.PAGE_RIGHT_NUMBER, InterfaceID.IndexedBook.PAGE_RIGHT_TEXT)
	);

	private final Client client;
	private final ClientThread clientThread;
	private final NaturalSpeechConfig config;
	private final TextToSpeech textToSpeech;
	private final VoiceManager voiceManager;
	private final BookLibrary library;
	private final Deque<String> pendingFragments = new ArrayDeque<>();
	private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

	@CheckForNull
	private BookInterface openBook;
	@CheckForNull
	private Widget button;
	@CheckForNull
	private String shownTitle;
	private Map<Integer, String> shownPages = Map.of();
	private boolean autoReadStarted;

	@CheckForNull
	private volatile String readingTitle;
	@CheckForNull
	private VoiceID readingVoice;
	private int lastQueuedPage;

	@Inject
	public BookReader(Client client, ClientThread clientThread, NaturalSpeechConfig config, TextToSpeech textToSpeech,
					  VoiceManager voiceManager, BookLibrary library) {
		this.client = client;
		this.clientThread = clientThread;
		this.config = config;
		this.textToSpeech = textToSpeech;
		this.voiceManager = voiceManager;
		this.library = library;
	}

	@CheckForNull
	public String getReadingTitle() {
		return readingTitle;
	}

	public void addListener(Runnable listener) {
		listeners.add(listener);
	}

	public void removeListener(Runnable listener) {
		listeners.remove(listener);
	}

	public void shutDown() {
		clientThread.invokeLater(() -> {
			stop();
			Widget current = button;
			if (current != null) current.setHidden(true);
			button = null;
			openBook = null;
		});
	}

	public void playFromStart(String title) {
		play(title, Integer.MIN_VALUE);
	}

	public void stop() {
		pendingFragments.clear();
		textToSpeech.silenceQueue(MagicUsernames.BOOK);
		if (readingTitle == null) return;

		readingTitle = null;
		readingVoice = null;
		changed();
	}

	@Subscribe
	private void onWidgetLoaded(WidgetLoaded event) {
		for (BookInterface book : BOOK_INTERFACES) {
			if (book.getGroupId() != event.getGroupId()) continue;

			openBook = book;
			button = null;
			shownTitle = null;
			shownPages = Map.of();
			autoReadStarted = false;
			clientThread.invokeAtTickEnd(this::refreshOpenBook);
			return;
		}
	}

	@Subscribe
	private void onWidgetClosed(WidgetClosed event) {
		BookInterface book = openBook;
		if (book == null || book.getGroupId() != event.getGroupId()) return;

		openBook = null;
		button = null;
	}

	@Subscribe
	private void onGameTick(GameTick event) {
		refreshOpenBook();
	}

	@Subscribe
	private void onClientTick(ClientTick event) {
		feed();
	}

	private void play(String title, int fromPage) {
		stop();

		VoiceID voiceID;
		try {
			voiceID = voiceManager.getNarratorVoiceID();
		} catch (VoiceSelectionOutOfOption e) {
			log.debug("No active voice to read {}", title);
			return;
		}

		readingTitle = title;
		readingVoice = voiceID;
		lastQueuedPage = fromPage;
		queuePagesFrom(fromPage);
		changed();
	}

	private void queuePagesFrom(int fromPage) {
		String title = readingTitle;
		if (title == null) return;

		for (Map.Entry<Integer, String> page : library.getPages(title).tailMap(fromPage).entrySet()) {
			pendingFragments.addAll(TextUtil.splitSentence(page.getValue()));
			lastQueuedPage = page.getKey();
		}
	}

	private void feed() {
		VoiceID voiceID = readingVoice;
		if (readingTitle == null || voiceID == null) return;
		if (textToSpeech.pendingAudioCount(MagicUsernames.BOOK) > 0) return;

		String fragment = pendingFragments.poll();
		if (fragment == null) {
			if (!textToSpeech.isAudioQueuePlaying(MagicUsernames.BOOK)) finish();
			return;
		}

		try {
			textToSpeech.speak(voiceID, fragment, 0, MagicUsernames.BOOK);
		} catch (RuntimeException e) {
			log.debug("Stopped reading {}, its voice is no longer available", readingTitle, e);
			stop();
		}
	}

	private void finish() {
		readingTitle = null;
		readingVoice = null;
		changed();
	}

	private void refreshOpenBook() {
		BookInterface book = openBook;
		if (book == null) return;

		Widget titleWidget = client.getWidget(book.getTitle());
		if (titleWidget == null || titleWidget.getText() == null) return;
		String title = cleanText(titleWidget.getText());
		if (title.isEmpty()) return;

		showButton(book);

		Map<Integer, String> pages = new LinkedHashMap<>();
		readPage(pages, book.getLeftNumber(), book.getLeftText(), 1);
		readPage(pages, book.getRightNumber(), book.getRightText(), 2);
		if (pages.isEmpty() || (title.equals(shownTitle) && pages.equals(shownPages))) return;

		shownTitle = title;
		shownPages = pages;
		library.addPages(title, pages);

		if (title.equals(readingTitle)) {
			queuePagesFrom(lastQueuedPage + 1);
		}
		else if (!autoReadStarted && config.readBooksAloud()) {
			autoReadStarted = true;
			play(title, firstShownPage());
		}
		updateButton();
	}

	private void readPage(Map<Integer, String> pages, int numberComponent, int textComponent, int fallbackNumber) {
		Widget layer = client.getWidget(textComponent);
		if (layer == null || layer.isHidden()) return;

		Widget[] lines = layer.getStaticChildren();
		if (lines == null || lines.length == 0) lines = new Widget[] {layer};

		StringBuilder text = new StringBuilder();
		for (Widget line : lines) {
			if (line == null || line.isHidden() || line.getText() == null) continue;

			String lineText = cleanText(line.getText());
			if (lineText.isEmpty()) continue;

			if (text.length() > 0) text.append(' ');
			text.append(lineText);
		}
		if (text.length() == 0) return;

		pages.put(pageNumber(numberComponent, fallbackNumber), text.toString());
	}

	private int pageNumber(int numberComponent, int fallbackNumber) {
		Widget widget = client.getWidget(numberComponent);
		if (widget == null || widget.getText() == null) return fallbackNumber;

		Matcher matcher = PAGE_NUMBER.matcher(widget.getText());
		return matcher.find() ? Integer.parseInt(matcher.group()) : fallbackNumber;
	}

	private int firstShownPage() {
		return shownPages.keySet().iterator().next();
	}

	private void toggleShownBook() {
		String title = shownTitle;
		if (title == null || shownPages.isEmpty()) return;

		if (title.equals(readingTitle)) stop();
		else play(title, firstShownPage());
	}

	private void showButton(BookInterface book) {
		if (button != null) return;

		Widget closeButton = client.getWidget(book.getCloseButton());
		if (closeButton == null || closeButton.getParent() == null) return;

		Widget created = closeButton.getParent().createChild(-1, WidgetType.TEXT);
		created.setFontId(FontID.PLAIN_12);
		created.setTextShadowed(true);
		created.setTextColor(BUTTON_COLOUR);
		created.setXPositionMode(WidgetPositionMode.ABSOLUTE_RIGHT);
		created.setYPositionMode(WidgetPositionMode.ABSOLUTE_TOP);
		created.setOriginalX(closeButton.getOriginalX() + closeButton.getOriginalWidth() + BUTTON_GAP);
		created.setOriginalY(closeButton.getOriginalY());
		created.setOriginalWidth(BUTTON_WIDTH);
		created.setOriginalHeight(closeButton.getOriginalHeight());
		created.setXTextAlignment(WidgetTextAlignment.RIGHT);
		created.setYTextAlignment(WidgetTextAlignment.CENTER);
		created.setHasListener(true);
		created.setOnOpListener((JavaScriptCallback) event -> toggleShownBook());
		created.setOnMouseOverListener((JavaScriptCallback) event -> created.setTextColor(BUTTON_HOVER_COLOUR));
		created.setOnMouseLeaveListener((JavaScriptCallback) event -> created.setTextColor(BUTTON_COLOUR));
		button = created;
		updateButton();
	}

	private void updateButton() {
		Widget current = button;
		if (current == null) return;

		String title = shownTitle;
		String label = title != null && title.equals(readingTitle) ? STOP_LABEL : READ_LABEL;
		current.setText(label);
		current.setAction(0, label);
		current.revalidate();
	}

	private void changed() {
		updateButton();
		listeners.forEach(Runnable::run);
	}

	private static String cleanText(String text) {
		return Text.sanitizeMultilineText(text).trim();
	}

	@Value
	private static class BookInterface {
		int groupId;
		int title;
		int closeButton;
		int leftNumber;
		int leftText;
		int rightNumber;
		int rightText;
	}
}
