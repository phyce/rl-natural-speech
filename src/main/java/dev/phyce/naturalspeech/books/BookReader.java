package dev.phyce.naturalspeech.books;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import dev.phyce.naturalspeech.enums.SpeechEngine;
import dev.phyce.naturalspeech.exceptions.VoiceSelectionOutOfOption;
import dev.phyce.naturalspeech.tts.AudioFolder;
import dev.phyce.naturalspeech.tts.MagicUsernames;
import dev.phyce.naturalspeech.tts.SpeechFailureListener;
import dev.phyce.naturalspeech.tts.TextToSpeech;
import dev.phyce.naturalspeech.tts.VoiceID;
import dev.phyce.naturalspeech.tts.VoiceManager;
import dev.phyce.naturalspeech.utils.TextUtil;
import java.awt.Rectangle;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.CheckForNull;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetType;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.util.Text;

@Slf4j
@Singleton
public class BookReader {
	private static final Pattern PAGE_NUMBER = Pattern.compile("\\d{1,6}");
	private static final int NONE = -1;
	private static final int MAX_COMPONENTS = 1024;
	private static final int TITLE_WORDS = 6;
	private static final int CLICKED_NAME_TICKS = 50;
	private static final int ELEVENLABS_PIECE_CHARACTERS = 300;
	private static final Set<String> READ_OPTIONS = Set.of("Read", "Look-at", "Look", "Study", "Inspect");

	private static final Map<Integer, ReadableInterface> READABLE_INTERFACES = readableInterfaces(
		spread(InterfaceID.BOOK, InterfaceID.Book.TITLE,
			InterfaceID.Book.PAGE_LEFT_NUMBER, InterfaceID.Book.PAGE_LEFT_TEXT,
			InterfaceID.Book.PAGE_RIGHT_NUMBER, InterfaceID.Book.PAGE_RIGHT_TEXT),
		spread(InterfaceID.INDEXED_BOOK, InterfaceID.IndexedBook.TITLE,
			InterfaceID.IndexedBook.PAGE_LEFT_NUMBER, InterfaceID.IndexedBook.PAGE_LEFT_TEXT,
			InterfaceID.IndexedBook.PAGE_RIGHT_NUMBER, InterfaceID.IndexedBook.PAGE_RIGHT_TEXT),
		spread(InterfaceID.CASTLE_DRAKAN_BOOK, InterfaceID.CastleDrakanBook.TITLE,
			InterfaceID.CastleDrakanBook.PAGE_LEFT_NUMBER, InterfaceID.CastleDrakanBook.PAGE_LEFT,
			InterfaceID.CastleDrakanBook.PAGE_RIGHT_NUMBER, InterfaceID.CastleDrakanBook.PAGE_RIGHT),
		pages(InterfaceID.LOST_TRIBE_SYMBOL_BOOK,
			InterfaceID.LostTribeSymbolBook.LOST_TRIBE_TITLES,
			InterfaceID.LostTribeSymbolBook.LOST_TRIBE_PAGE_1,
			InterfaceID.LostTribeSymbolBook.LOST_TRIBE_PAGE_2,
			InterfaceID.LostTribeSymbolBook.LOST_TRIBE_PAGE_3,
			InterfaceID.LostTribeSymbolBook.LOST_TRIBE_SYMBOLS,
			InterfaceID.LostTribeSymbolBook.LOST_TRIBE_DIRECTIONS),
		sheet(InterfaceID.PENG_CLOCKWORK_BOOK_INTERFACE, InterfaceID.PengClockworkBookInterface.TITLE),
		sheet(InterfaceID.LETTERSCROLL, InterfaceID.Letterscroll.LJ_TITLE),
		sheet(InterfaceID.LONGSCROLL, InterfaceID.Longscroll.SCROLL_TITLE),
		sheet(InterfaceID.POG_BOLRIES_DIARY, NONE),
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
	private final NaturalSpeechConfig config;
	private final TextToSpeech textToSpeech;
	private final VoiceManager voiceManager;
	private final BookLibrary library;
	private final BookCatalog catalog;
	private final LibraryAudio libraryAudio;
	private final ClientThread clientThread;
	private final Deque<Fragment> pendingFragments = new ArrayDeque<>();
	private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

	@CheckForNull
	private ReadableInterface openReadable;
	@CheckForNull
	private String openClickedName;
	@CheckForNull
	private String clickedName;
	private int clickedTick;
	@CheckForNull
	private String shownTitle;
	private Map<Integer, String> shownPages = Map.of();
	@CheckForNull
	private String sheetText;
	private int sheetPage = NONE;
	private boolean autoReadStarted;
	@CheckForNull
	private BookCatalog.CatalogMatch shownMatch;
	private boolean singlePageShown;
	@CheckForNull
	private String searchedText;

	@CheckForNull
	private volatile String readingTitle;
	@CheckForNull
	private VoiceID readingVoice;
	private int lastQueuedPage;
	private int audiblePage;
	private int sentPage;
	@CheckForNull
	private Fragment sentFragment;
	@CheckForNull
	private volatile FragmentFailure fragmentFailure;
	private long retryAtMillis;
	@CheckForNull
	private String finishedTitle;

	@Inject
	public BookReader(Client client, ClientThread clientThread, NaturalSpeechConfig config, TextToSpeech textToSpeech,
					  VoiceManager voiceManager, BookLibrary library, BookCatalog catalog, LibraryAudio libraryAudio) {
		this.client = client;
		this.clientThread = clientThread;
		this.config = config;
		this.textToSpeech = textToSpeech;
		this.voiceManager = voiceManager;
		this.library = library;
		this.catalog = catalog;
		this.libraryAudio = libraryAudio;
	}

	@CheckForNull
	public String getReadingTitle() {
		return readingTitle;
	}

	public boolean isReadingShown() {
		String title = shownTitle;
		return title != null && title.equals(readingTitle);
	}

	public boolean isSinglePageShown() {
		return singlePageShown;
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
			openReadable = null;
		});
	}

	public boolean playFromStart(String title) {
		return play(title, Integer.MIN_VALUE);
	}

	public void stop() {
		pendingFragments.clear();
		sentFragment = null;
		fragmentFailure = null;
		retryAtMillis = 0;
		finishedTitle = null;
		textToSpeech.silenceQueue(MagicUsernames.BOOK);
		if (readingTitle == null) return;

		readingTitle = null;
		readingVoice = null;
		textToSpeech.setReadingBook(false);
		changed();
	}

	public void deleteBook(String title) {
		if (title.equals(readingTitle)) stop();
		library.deleteBook(title);
		libraryAudio.deleteBook(title);
	}

	public void skipPage() {
		if (readingTitle == null) return;

		int skippedPage = audiblePage;
		Fragment ahead = sentFragment;
		textToSpeech.silenceQueue(MagicUsernames.BOOK);
		if (ahead != null && ahead.getPage() > skippedPage) pendingFragments.addFirst(ahead);
		pendingFragments.removeIf(fragment -> fragment.getPage() <= skippedPage);
		Fragment next = pendingFragments.peek();
		if (next == null) {
			stop();
			return;
		}

		audiblePage = next.getPage();
		sentPage = next.getPage();
	}

	public boolean readShownBookFromStart() {
		String title = shownTitle;
		return title == null || playFromStart(title);
	}

	public boolean readFromShownPage() {
		refreshOpenBook();
		String title = shownTitle;
		ReadableInterface readable = openReadable;
		if (title == null || readable == null || shownPages.isEmpty()) return true;

		BookCatalog.CatalogMatch match = shownMatch;
		if (match == null || match.isDifferentPerPlayer()) return play(title, shownPageNumber(readable));

		BookCatalog.CatalogPosition position = match.positionOf(visibleText(readable));
		if (position == null) return playFromStart(title);
		if (!play(title, position.getPage())) return false;

		startAt(position.getPage(), position.getOffset());
		return true;
	}

	@CheckForNull
	public Rectangle getOpenBounds() {
		ReadableInterface readable = openReadable;
		if (readable == null || shownTitle == null) return null;

		Rectangle backgroundBounds = null;
		Rectangle textBounds = null;
		for (int index = 0; index < MAX_COMPONENTS; index++) {
			Widget component = client.getWidget(readable.getGroupId(), index);
			if (component == null) break;
			if (component.isHidden()) continue;

			int type = component.getType();
			boolean background = type == WidgetType.GRAPHIC || type == WidgetType.MODEL;
			if (!background && type != WidgetType.TEXT) continue;

			Rectangle area = visibleArea(component, readable.getGroupId());
			if (area.isEmpty() || area.width >= client.getCanvasWidth() || area.height >= client.getCanvasHeight()) continue;

			if (background) backgroundBounds = backgroundBounds == null ? area : backgroundBounds.union(area);
			else textBounds = textBounds == null ? area : textBounds.union(area);
		}
		return backgroundBounds != null ? backgroundBounds : textBounds;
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
		shownTitle = null;
		shownPages = Map.of();
		sheetText = null;
		sheetPage = NONE;
		autoReadStarted = false;
		shownMatch = null;
		singlePageShown = false;
		searchedText = null;
		finishedTitle = null;
		clientThread.invokeAtTickEnd(this::refreshOpenBook);
	}

	@Subscribe
	private void onWidgetClosed(WidgetClosed event) {
		ReadableInterface readable = openReadable;
		if (readable == null || readable.getGroupId() != event.getGroupId()) return;

		openReadable = null;
	}

	@Subscribe
	private void onGameTick(GameTick event) {
		refreshOpenBook();
	}

	@Subscribe
	private void onClientTick(ClientTick event) {
		feed();
	}

	private boolean play(String title, int fromPage) {
		stop();

		VoiceID voiceID;
		try {
			voiceID = voiceManager.getNarratorVoiceID();
		} catch (VoiceSelectionOutOfOption e) {
			log.debug("No active voice to read {}", title);
			return false;
		}

		readingTitle = title;
		readingVoice = voiceID;
		textToSpeech.setReadingBook(true);
		lastQueuedPage = fromPage;
		queuePagesFrom(fromPage);
		Fragment first = pendingFragments.peek();
		audiblePage = first == null ? fromPage : first.getPage();
		sentPage = audiblePage;
		changed();
		return true;
	}

	private void queuePagesFrom(int fromPage) {
		String title = readingTitle;
		VoiceID voiceID = readingVoice;
		if (title == null || voiceID == null) return;

		for (Map.Entry<Integer, String> page : library.getPages(title).tailMap(fromPage).entrySet()) {
			for (String piece : piecesOf(page.getValue(), voiceID)) {
				pendingFragments.add(new Fragment(page.getKey(), piece));
			}
			lastQueuedPage = page.getKey();
		}
	}

	static List<String> piecesOf(String text, VoiceID voiceID) {
		if (voiceID.getEngine() == SpeechEngine.ELEVENLABS) return TextUtil.groupSentences(text, ELEVENLABS_PIECE_CHARACTERS);

		return TextUtil.splitClauses(text);
	}

	private void startAt(int page, int offset) {
		int lettersToSkip = offset;
		while (lettersToSkip > 0 && !pendingFragments.isEmpty() && pendingFragments.peek().getPage() == page) {
			Fragment first = pendingFragments.poll();
			int length = BookCatalog.normalize(first.getText()).length();
			if (length > lettersToSkip) {
				String shownText = BookCatalog.textAfterLetters(first.getText(), lettersToSkip);
				if (!shownText.isEmpty()) pendingFragments.addFirst(new Fragment(page, shownText));
				return;
			}
			lettersToSkip -= length;
		}
	}

	private int shownPageNumber(ReadableInterface readable) {
		List<Integer> pageComponents = readable.getPageComponents();
		for (int index = 0; index < pageComponents.size(); index++) {
			StringBuilder text = new StringBuilder();
			appendTree(text, client.getWidget(pageComponents.get(index)), false);
			if (text.length() > 0) return index + 1;
		}
		return firstShownPage();
	}

	private String visibleText(ReadableInterface readable) {
		List<Integer> pageComponents = readable.getPageComponents();
		if (pageComponents.isEmpty()) return String.join("\n", readPages(readable).values());

		StringBuilder text = new StringBuilder();
		for (int component : pageComponents) {
			appendTree(text, client.getWidget(component), false);
			text.append('\n');
		}
		return text.toString();
	}

	private void feed() {
		VoiceID voiceID = readingVoice;
		if (readingTitle == null || voiceID == null || System.currentTimeMillis() < retryAtMillis) return;
		if (textToSpeech.pendingAudioCount(MagicUsernames.BOOK) > 0) return;

		FragmentFailure failure = fragmentFailure;
		if (failure != null && failure.getFragment() == sentFragment) {
			recoverFrom(failure);
			return;
		}

		audiblePage = sentPage;
		Fragment fragment = pendingFragments.poll();
		if (fragment == null) {
			if (!textToSpeech.isAudioQueuePlaying(MagicUsernames.BOOK)) finish();
			return;
		}

		sentPage = fragment.getPage();
		sentFragment = fragment;
		try {
			AudioFolder bookAudio = library.keepsBook(readingTitle) ? libraryAudio.folderFor(readingTitle) : null;
			textToSpeech.speakBook(voiceID, fragment.getText(), bookAudio, failureListenerFor(fragment));
		} catch (RuntimeException e) {
			log.debug("Stopped reading {}, its voice is no longer available", readingTitle, e);
			stop();
		}
	}

	private void recoverFrom(FragmentFailure failure) {
		if (!failure.isRetryable()) {
			if (!textToSpeech.isAudioQueuePlaying(MagicUsernames.BOOK)) stop();
			return;
		}

		fragmentFailure = null;
		sentFragment = null;
		retryAtMillis = failure.getRetryAtMillis();
		pendingFragments.addFirst(failure.getFragment());
	}

	private SpeechFailureListener failureListenerFor(Fragment fragment) {
		return new SpeechFailureListener() {
			@Override
			public void onTooManyRequests(long retryAtMillis) {
				fragmentFailure = new FragmentFailure(fragment, true, retryAtMillis);
			}

			@Override
			public void onFailed() {
				fragmentFailure = new FragmentFailure(fragment, false, 0);
			}
		};
	}

	private void finish() {
		finishedTitle = readingTitle;
		readingTitle = null;
		readingVoice = null;
		textToSpeech.setReadingBook(false);
		changed();
	}

	private void refreshOpenBook() {
		ReadableInterface readable = openReadable;
		if (readable == null) return;

		Map<Integer, String> pages = readPages(readable);
		if (pages.isEmpty()) return;

		String shownText = String.join("\n", pages.values());
		if (!shownText.equals(searchedText)) {
			searchedText = shownText;
			if (shownMatch == null) {
				shownMatch = findInCatalog(readable, shownText);
				if (isShownFromCatalog()) showCatalogBook(shownMatch);
			}
			if (isShownFromCatalog()) singlePageShown = readable.getPageComponents().isEmpty() && shownMatch.isWholeText(shownText);
		}
		if (isShownFromCatalog()) return;

		BookCatalog.CatalogMatch match = shownMatch;
		String title = shownTitle != null ? shownTitle : match != null ? match.getTitle() : titleOf(readable, pages);
		if (title.isEmpty()) return;

		if (readable.isSheet()) pages = numberSheetPage(title, pages.get(1));
		if (title.equals(shownTitle) && pages.equals(shownPages)) return;

		shownTitle = title;
		shownPages = pages;
		library.addPages(title, match == null ? null : match.getKind(), pages);
		singlePageShown = library.getPages(title).size() == 1;

		if (title.equals(readingTitle)) {
			queuePagesFrom(lastQueuedPage + 1);
		}
		else if (title.equals(finishedTitle) && !library.getPages(title).tailMap(lastQueuedPage + 1).isEmpty()) {
			play(title, lastQueuedPage + 1);
		}
		else if (!autoReadStarted && config.readBooksAloud()) {
			autoReadStarted = true;
			play(title, firstShownPage());
		}
	}

	private boolean isShownFromCatalog() {
		return shownMatch != null && !shownMatch.isDifferentPerPlayer();
	}

	@CheckForNull
	private BookCatalog.CatalogMatch findInCatalog(ReadableInterface readable, String shownText) {
		List<String> openedNames = openedNames(readable);
		BookCatalog.CatalogMatch match = catalog.find(shownText, openedNames);
		if (match != null && readable.isSheet() && !match.isNamedAnyOf(openedNames) && !match.isWholeText(shownText)) return null;

		Player player = client.getLocalPlayer();
		if (match == null || player == null || player.getName() == null) return match;

		return match.withPlayerName(player.getName().replace('\u00A0', ' '));
	}

	private void showCatalogBook(BookCatalog.CatalogMatch match) {
		String title = match.getTitle();
		boolean readingEarlierPages = shownTitle != null && shownTitle.equals(readingTitle);
		shownTitle = title;
		shownPages = new TreeMap<>(match.getPages().tailMap(match.getFirstPage()));
		library.setPages(title, match.getKind(), match.getPages());

		if (title.equals(readingTitle)) {
			queuePagesFrom(lastQueuedPage + 1);
		}
		else if (readingEarlierPages || (!autoReadStarted && config.readBooksAloud())) {
			autoReadStarted = true;
			play(title, match.getFirstPage());
		}
	}

	private Map<Integer, String> readPages(ReadableInterface readable) {
		Map<Integer, String> pages = new LinkedHashMap<>();
		if (readable.isSpread()) {
			readSpreadPage(pages, readable.getLeftNumber(), readable.getLeftText(), 1);
			readSpreadPage(pages, readable.getRightNumber(), readable.getRightText(), 2);
			return pages;
		}

		List<Integer> pageComponents = readable.getPageComponents();
		if (!pageComponents.isEmpty()) {
			for (int index = 0; index < pageComponents.size(); index++) {
				StringBuilder text = new StringBuilder();
				appendTree(text, client.getWidget(pageComponents.get(index)), true);
				if (text.length() > 0) pages.put(index + 1, text.toString());
			}
			return pages;
		}

		StringBuilder text = new StringBuilder();
		for (int index = 0; index < MAX_COMPONENTS; index++) {
			Widget component = client.getWidget(readable.getGroupId(), index);
			if (component == null) break;
			if (component.getId() == readable.getTitle() || component.isHidden()) continue;

			appendLine(text, component);
			appendLines(text, component.getDynamicChildren(), false);
		}
		if (text.length() > 0) pages.put(1, text.toString());
		return pages;
	}

	private void readSpreadPage(Map<Integer, String> pages, int numberComponent, int textComponent, int fallbackNumber) {
		StringBuilder text = new StringBuilder();
		appendTree(text, client.getWidget(textComponent), false);
		if (text.length() == 0) return;

		pages.put(pageNumber(numberComponent, fallbackNumber), text.toString());
	}

	private Map<Integer, String> numberSheetPage(String title, String text) {
		if (text.equals(sheetText)) return shownPages;

		sheetPage = sheetText == null ? 1 : nextSheetPage(title, text);
		sheetText = text;
		return Map.of(sheetPage, text);
	}

	private int nextSheetPage(String title, String text) {
		TreeMap<Integer, String> stored = library.getPages(title);
		for (Map.Entry<Integer, String> page : stored.entrySet()) {
			if (page.getValue().equals(text)) return page.getKey();
		}
		if (text.startsWith(sheetText)) return sheetPage;

		return stored.isEmpty() ? 1 : stored.lastKey() + 1;
	}

	private void appendTree(StringBuilder text, @CheckForNull Widget widget, boolean includeHidden) {
		if (widget == null || (!includeHidden && widget.isHidden())) return;

		appendLine(text, widget);
		Widget[] staticChildren = widget.getStaticChildren();
		if (staticChildren != null) {
			for (Widget child : staticChildren) appendTree(text, child, includeHidden);
		}
		appendLines(text, widget.getDynamicChildren(), includeHidden);
	}

	private void appendLines(StringBuilder text, @CheckForNull Widget[] widgets, boolean includeHidden) {
		if (widgets == null) return;

		for (Widget widget : widgets) {
			if (widget != null && (includeHidden || !widget.isHidden())) appendLine(text, widget);
		}
	}

	private void appendLine(StringBuilder text, Widget widget) {
		if (widget.getType() != WidgetType.TEXT || hasActions(widget) || widget.getText() == null) return;

		String line = cleanText(widget.getText());
		if (line.isEmpty()) return;

		if (text.length() > 0 && !endsWithWordBreak(text)) text.append(' ');
		text.append(line);
	}

	private static boolean endsWithWordBreak(StringBuilder text) {
		int length = text.length();
		return length >= 2 && text.charAt(length - 1) == '-' && Character.isLetter(text.charAt(length - 2));
	}

	private String titleOf(ReadableInterface readable, Map<Integer, String> pages) {
		List<String> names = openedNames(readable);
		return names.isEmpty() ? firstWords(pages.values().iterator().next()) : names.get(0);
	}

	private List<String> openedNames(ReadableInterface readable) {
		List<String> names = new ArrayList<>();
		Widget titleWidget = readable.getTitle() == NONE ? null : client.getWidget(readable.getTitle());
		if (titleWidget != null && titleWidget.getText() != null) names.add(cleanText(titleWidget.getText()));
		if (openClickedName != null) names.add(openClickedName);
		names.removeIf(String::isEmpty);
		return names;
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

	private void changed() {
		listeners.forEach(Runnable::run);
	}

	private static Rectangle visibleArea(Widget widget, int groupId) {
		Rectangle area = widget.getBounds();
		for (Widget parent = widget.getParent(); parent != null && WidgetUtil.componentToInterface(parent.getId()) == groupId; parent = parent.getParent()) {
			area = area.intersection(parent.getBounds());
		}
		return area;
	}

	private static boolean hasActions(Widget widget) {
		String[] actions = widget.getActions();
		if (actions == null) return false;

		for (String action : actions) {
			if (action != null && !action.isEmpty()) return true;
		}
		return false;
	}

	private static String firstWords(String text) {
		String[] words = text.split("\\s+");
		if (words.length <= TITLE_WORDS) return text;

		return String.join(" ", List.of(words).subList(0, TITLE_WORDS)) + "…";
	}

	private static String cleanText(String text) {
		return TextUtil.stripChatTags(text);
	}

	private static ReadableInterface spread(int groupId, int title, int leftNumber, int leftText, int rightNumber, int rightText) {
		return new ReadableInterface(groupId, title, leftNumber, leftText, rightNumber, rightText, List.of());
	}

	private static ReadableInterface pages(int groupId, Integer... pageComponents) {
		return new ReadableInterface(groupId, NONE, NONE, NONE, NONE, NONE, List.of(pageComponents));
	}

	private static ReadableInterface sheet(int groupId, int title) {
		return new ReadableInterface(groupId, title, NONE, NONE, NONE, NONE, List.of());
	}

	private static Map<Integer, ReadableInterface> readableInterfaces(ReadableInterface... readables) {
		Map<Integer, ReadableInterface> byGroup = new HashMap<>();
		for (ReadableInterface readable : readables) byGroup.put(readable.getGroupId(), readable);
		return Map.copyOf(byGroup);
	}

	@Value
	private static class Fragment {
		int page;
		String text;
	}

	@Value
	private static class FragmentFailure {
		Fragment fragment;
		boolean retryable;
		long retryAtMillis;
	}

	@Value
	private static class ReadableInterface {
		int groupId;
		int title;
		int leftNumber;
		int leftText;
		int rightNumber;
		int rightText;
		List<Integer> pageComponents;

		boolean isSpread() {
			return leftText != NONE;
		}

		boolean isSheet() {
			return !isSpread() && pageComponents.isEmpty();
		}
	}
}
