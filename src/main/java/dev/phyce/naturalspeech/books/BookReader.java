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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.CheckForNull;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.FontID;
import net.runelite.api.Point;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.JavaScriptCallback;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetPositionMode;
import net.runelite.api.widgets.WidgetTextAlignment;
import net.runelite.api.widgets.WidgetType;
import net.runelite.api.widgets.WidgetUtil;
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
	private static final String CLOSE_ACTION = "Close";
	private static final Pattern PAGE_NUMBER = Pattern.compile("\\d{1,6}");
	private static final int NONE = -1;
	private static final int MAX_COMPONENTS = 1024;
	private static final int TITLE_WORDS = 6;
	private static final int CLICKED_NAME_TICKS = 50;
	private static final Set<String> READ_OPTIONS = Set.of("Read", "Look-at", "Look", "Study", "Inspect");

	private static final Map<Integer, ReadableInterface> READABLE_INTERFACES = readableInterfaces(
		book(InterfaceID.BOOK, InterfaceID.Book.TITLE, InterfaceID.Book.CLOSE_BUTTON,
			InterfaceID.Book.PAGE_LEFT_NUMBER, InterfaceID.Book.PAGE_LEFT_TEXT,
			InterfaceID.Book.PAGE_RIGHT_NUMBER, InterfaceID.Book.PAGE_RIGHT_TEXT),
		book(InterfaceID.INDEXED_BOOK, InterfaceID.IndexedBook.TITLE, InterfaceID.IndexedBook.CLOSE_BUTTON,
			InterfaceID.IndexedBook.PAGE_LEFT_NUMBER, InterfaceID.IndexedBook.PAGE_LEFT_TEXT,
			InterfaceID.IndexedBook.PAGE_RIGHT_NUMBER, InterfaceID.IndexedBook.PAGE_RIGHT_TEXT),
		book(InterfaceID.CASTLE_DRAKAN_BOOK, InterfaceID.CastleDrakanBook.TITLE, InterfaceID.CastleDrakanBook.CLOSE_BUTTON,
			InterfaceID.CastleDrakanBook.PAGE_LEFT_NUMBER, InterfaceID.CastleDrakanBook.PAGE_LEFT,
			InterfaceID.CastleDrakanBook.PAGE_RIGHT_NUMBER, InterfaceID.CastleDrakanBook.PAGE_RIGHT),
		sheet(InterfaceID.PENG_CLOCKWORK_BOOK_INTERFACE, InterfaceID.PengClockworkBookInterface.TITLE),
		sheet(InterfaceID.LETTERSCROLL, InterfaceID.Letterscroll.LJ_TITLE),
		sheet(InterfaceID.LONGSCROLL, InterfaceID.Longscroll.SCROLL_TITLE),
		sheet(InterfaceID.POG_BOLRIES_DIARY, NONE),
		sheet(InterfaceID.LOST_TRIBE_SYMBOL_BOOK, NONE),
		sheet(InterfaceID.MESSAGESCROLL, NONE),
		sheet(InterfaceID.MESSAGESCROLL2, NONE),
		sheet(InterfaceID.MESSAGESCROLL_HANDWRITING, NONE),
		sheet(InterfaceID.MESSAGESCROLL_HANDWRITING_2, NONE),
		sheet(InterfaceID.MESSAGESCROLL_HANDWRITING_3, NONE),
		sheet(InterfaceID.NOTE, NONE),
		sheet(InterfaceID.SCROLL, NONE),
		sheet(InterfaceID.PAGE, NONE),
		sheet(InterfaceID.NEWSPAPER, NONE),
		sheet(InterfaceID.WOTW_NEWS_LANDS_END, NONE),
		sheet(InterfaceID.WOTW_LETTER_HOSIDIUS, NONE),
		sheet(InterfaceID.WOTW_LETTER_LANDS_END, NONE),
		sheet(InterfaceID.KINGS_LETTER_V2, NONE),
		sheet(InterfaceID.SUROK_LETTER1, NONE),
		sheet(InterfaceID.SUROK_LETTER2, NONE),
		sheet(InterfaceID.OLAF2_ULRIC_PARCHMENT, NONE),
		sheet(InterfaceID.THE_FEUD_SCRAP_PAPER, NONE),
		sheet(InterfaceID.KR_SCRAP_PAPER, NONE),
		sheet(InterfaceID.SCROLL_GODFATHER, NONE),
		sheet(InterfaceID.ELEM2_MAINTENANCE_SCROLL, NONE),
		sheet(InterfaceID.CHAMPIONS_SCROLL, NONE),
		sheet(InterfaceID.WISE_OLD_MAN_SCROLL, NONE),
		sheet(InterfaceID.GHORROCK_REQUISITION_NOTE, NONE),
		sheet(InterfaceID.CONTACT_SCROLL_BLOOD, NONE),
		sheet(InterfaceID.BLAST_FURNACE_PLAN_SCROLL, NONE),
		sheet(InterfaceID.POG_POSTER_01, NONE),
		sheet(InterfaceID.POG_POSTER_02, NONE),
		sheet(InterfaceID.POG_POSTER_03, NONE),
		sheet(InterfaceID.POG_POSTER_04, NONE),
		sheet(InterfaceID.FAIRY2_RUNETEMPLE_SIGN, NONE),
		sheet(InterfaceID.STONEPLAQUE, NONE),
		sheet(InterfaceID.WOODPLAQUE, NONE),
		sheet(InterfaceID.METALPLAQUE, NONE),
		sheet(InterfaceID.CASTLE_DRAKAN_PLAQUE, NONE),
		sheet(InterfaceID.COA_TABLET_1, NONE),
		sheet(InterfaceID.COA_TABLET_2, NONE),
		sheet(InterfaceID.COA_TABLET_3, NONE),
		sheet(InterfaceID.COA_TABLET_4, NONE)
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
	private ReadableInterface openReadable;
	@CheckForNull
	private String openClickedName;
	@CheckForNull
	private String clickedName;
	private int clickedTick;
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
			openReadable = null;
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
	private void onMenuOptionClicked(MenuOptionClicked event) {
		if (!READ_OPTIONS.contains(Text.removeTags(event.getMenuOption()))) return;

		String name = Text.removeTags(event.getMenuTarget()).trim();
		if (name.isEmpty()) return;

		clickedName = name;
		clickedTick = client.getTickCount();
	}

	@Subscribe
	private void onWidgetLoaded(WidgetLoaded event) {
		ReadableInterface readable = READABLE_INTERFACES.get(event.getGroupId());
		if (readable == null) return;

		openReadable = readable;
		openClickedName = clickedName != null && client.getTickCount() - clickedTick <= CLICKED_NAME_TICKS ? clickedName : null;
		clickedName = null;
		button = null;
		shownTitle = null;
		shownPages = Map.of();
		autoReadStarted = false;
		clientThread.invokeAtTickEnd(this::refreshOpenBook);
	}

	@Subscribe
	private void onWidgetClosed(WidgetClosed event) {
		ReadableInterface readable = openReadable;
		if (readable == null || readable.getGroupId() != event.getGroupId()) return;

		openReadable = null;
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
		ReadableInterface readable = openReadable;
		if (readable == null) return;

		Map<Integer, String> pages = readPages(readable);
		if (pages.isEmpty()) return;

		String title = titleOf(readable, pages);
		if (title.isEmpty()) return;

		showButton(readable);
		if (title.equals(shownTitle) && pages.equals(shownPages)) return;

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

	private Map<Integer, String> readPages(ReadableInterface readable) {
		Map<Integer, String> pages = new LinkedHashMap<>();
		if (readable.isPaged()) {
			readPage(pages, readable.getLeftNumber(), readable.getLeftText(), 1);
			readPage(pages, readable.getRightNumber(), readable.getRightText(), 2);
			return pages;
		}

		StringBuilder text = new StringBuilder();
		for (int index = 0; index < MAX_COMPONENTS; index++) {
			Widget component = client.getWidget(readable.getGroupId(), index);
			if (component == null) break;
			if (component.getId() == readable.getTitle() || component.isHidden()) continue;

			appendLine(text, component);
			appendLines(text, component.getDynamicChildren());
		}
		if (text.length() > 0) pages.put(1, text.toString());
		return pages;
	}

	private void readPage(Map<Integer, String> pages, int numberComponent, int textComponent, int fallbackNumber) {
		StringBuilder text = new StringBuilder();
		appendTree(text, client.getWidget(textComponent));
		if (text.length() == 0) return;

		pages.put(pageNumber(numberComponent, fallbackNumber), text.toString());
	}

	private void appendTree(StringBuilder text, @CheckForNull Widget widget) {
		if (widget == null || widget.isHidden()) return;

		appendLine(text, widget);
		Widget[] staticChildren = widget.getStaticChildren();
		if (staticChildren != null) {
			for (Widget child : staticChildren) appendTree(text, child);
		}
		appendLines(text, widget.getDynamicChildren());
	}

	private void appendLines(StringBuilder text, @CheckForNull Widget[] widgets) {
		if (widgets == null) return;

		for (Widget widget : widgets) {
			if (widget != null && !widget.isHidden()) appendLine(text, widget);
		}
	}

	private void appendLine(StringBuilder text, Widget widget) {
		if (widget == button || widget.getType() != WidgetType.TEXT || hasActions(widget) || widget.getText() == null) return;

		String line = cleanText(widget.getText());
		if (line.isEmpty()) return;

		if (text.length() > 0) text.append(' ');
		text.append(line);
	}

	private String titleOf(ReadableInterface readable, Map<Integer, String> pages) {
		if (readable.getTitle() != NONE) {
			Widget titleWidget = client.getWidget(readable.getTitle());
			if (titleWidget != null && titleWidget.getText() != null) {
				String title = cleanText(titleWidget.getText());
				if (!title.isEmpty()) return title;
			}
		}
		if (openClickedName != null) return openClickedName;

		return firstWords(pages.values().iterator().next());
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

	@CheckForNull
	private Widget findCloseButton(ReadableInterface readable) {
		if (readable.getCloseButton() != NONE) return client.getWidget(readable.getCloseButton());

		for (int index = 0; index < MAX_COMPONENTS; index++) {
			Widget component = client.getWidget(readable.getGroupId(), index);
			if (component == null) return null;
			if (!component.isHidden() && hasAction(component, CLOSE_ACTION)) return component;
		}
		return null;
	}

	private void showButton(ReadableInterface readable) {
		if (button != null) return;

		Widget closeButton = findCloseButton(readable);
		if (closeButton == null || closeButton.getWidth() <= 0) return;

		Widget parent = closeButton.getParent();
		while (parent != null && isPartOf(parent, readable) && parent.getWidth() < closeButton.getWidth() + BUTTON_GAP + BUTTON_WIDTH) {
			parent = parent.getParent();
		}
		if (parent == null || !isPartOf(parent, readable)) return;

		Point parentLocation = parent.getCanvasLocation();
		Point closeLocation = closeButton.getCanvasLocation();
		int closeX = closeLocation.getX() - parentLocation.getX() + parent.getScrollX();
		int closeY = closeLocation.getY() - parentLocation.getY() + parent.getScrollY();
		boolean leftOfClose = closeX >= BUTTON_GAP + BUTTON_WIDTH;

		Widget created = parent.createChild(-1, WidgetType.TEXT);
		created.setFontId(FontID.PLAIN_12);
		created.setTextShadowed(true);
		created.setTextColor(BUTTON_COLOUR);
		created.setXPositionMode(WidgetPositionMode.ABSOLUTE_LEFT);
		created.setYPositionMode(WidgetPositionMode.ABSOLUTE_TOP);
		created.setOriginalX(leftOfClose ? closeX - BUTTON_GAP - BUTTON_WIDTH : closeX + closeButton.getWidth() + BUTTON_GAP);
		created.setOriginalY(closeY);
		created.setOriginalWidth(BUTTON_WIDTH);
		created.setOriginalHeight(closeButton.getHeight());
		created.setXTextAlignment(leftOfClose ? WidgetTextAlignment.RIGHT : WidgetTextAlignment.LEFT);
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

	private static boolean isPartOf(Widget widget, ReadableInterface readable) {
		return WidgetUtil.componentToInterface(widget.getId()) == readable.getGroupId();
	}

	private static boolean hasActions(Widget widget) {
		String[] actions = widget.getActions();
		if (actions == null) return false;

		for (String action : actions) {
			if (action != null && !action.isEmpty()) return true;
		}
		return false;
	}

	private static boolean hasAction(Widget widget, String wanted) {
		String[] actions = widget.getActions();
		if (actions == null) return false;

		for (String action : actions) {
			if (action != null && wanted.equalsIgnoreCase(Text.removeTags(action))) return true;
		}
		return false;
	}

	private static String firstWords(String text) {
		String[] words = text.split("\\s+");
		if (words.length <= TITLE_WORDS) return text;

		return String.join(" ", List.of(words).subList(0, TITLE_WORDS)) + "…";
	}

	private static String cleanText(String text) {
		return Text.sanitizeMultilineText(text).trim();
	}

	private static ReadableInterface book(int groupId, int title, int closeButton, int leftNumber, int leftText, int rightNumber, int rightText) {
		return new ReadableInterface(groupId, title, closeButton, leftNumber, leftText, rightNumber, rightText);
	}

	private static ReadableInterface sheet(int groupId, int title) {
		return new ReadableInterface(groupId, title, NONE, NONE, NONE, NONE, NONE);
	}

	private static Map<Integer, ReadableInterface> readableInterfaces(ReadableInterface... readables) {
		Map<Integer, ReadableInterface> byGroup = new HashMap<>();
		for (ReadableInterface readable : readables) byGroup.put(readable.getGroupId(), readable);
		return Map.copyOf(byGroup);
	}

	@Value
	private static class ReadableInterface {
		int groupId;
		int title;
		int closeButton;
		int leftNumber;
		int leftText;
		int rightNumber;
		int rightText;

		boolean isPaged() {
			return leftText != NONE;
		}
	}
}
