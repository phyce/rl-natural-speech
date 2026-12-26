package dev.phyce.naturalspeech.books;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.annotation.CheckForNull;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.util.Filepath;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

@Slf4j
@Singleton
public class BookCatalog {
	private static final HttpUrl CATALOG_URL =
		HttpUrl.get("https://raw.githubusercontent.com/phyce/rl-natural-speech-books/main/books.json");
	private static final String CATALOG_FILE = "book_catalog.json";
	private static final Duration REFRESH_AFTER = Duration.ofDays(1);
	private static final Pattern SENTENCE_END = Pattern.compile("[.!?\\n]+");
	private static final Pattern TITLE_SUFFIX = Pattern.compile("\\s*\\([^)]*\\)$");
	private static final int MINIMUM_PROBE_CHARACTERS = 24;
	private static final int MINIMUM_SENTENCE_CHARACTERS = 4;
	private static final int MAXIMUM_PROBES = 5;
	private static final int PROBE_CHARACTERS = 40;
	private static final double MINIMUM_REPLACED_SHARE = 0.4;
	private static final double WHOLE_TEXT_SHARE = 0.9;
	private static final String PLAYER_NAME = "[player name]";

	private final OkHttpClient httpClient;
	private final Gson gson;
	private final ScheduledExecutorService executor;
	private volatile List<CatalogBook> books = List.of();
	private volatile Map<Integer, CatalogBook> booksByItem = Map.of();

	@Inject
	public BookCatalog(OkHttpClient httpClient, Gson gson, ScheduledExecutorService executor) {
		this.httpClient = httpClient;
		this.gson = gson;
		this.executor = executor;
	}

	public void load(Filepath directory, Runnable onLoaded) {
		Filepath file = directory.joinSegment(CATALOG_FILE);
		executor.execute(() -> {
			if (file.exists()) {
				try (Reader reader = file.openReader()) {
					if (read(reader)) onLoaded.run();
				} catch (IOException | JsonParseException e) {
					log.error("Failed to read the book catalog from {}", file, e);
				}
			}
			if (isOutdated(file)) download(file, onLoaded);
		});
	}

	@CheckForNull
	public CatalogMatch find(String shownText, Collection<String> openedNames) {
		List<String> probes = sentencesOf(shownText, MINIMUM_PROBE_CHARACTERS);
		String shown = normalize(shownText);
		if (probes.isEmpty() && shown.length() >= MINIMUM_PROBE_CHARACTERS) probes.add(shown);
		if (probes.isEmpty()) return null;

		probes.sort(Comparator.comparingInt(String::length).reversed());
		probes = probes.stream().limit(MAXIMUM_PROBES).map(BookCatalog::startOf).collect(Collectors.toList());

		List<CatalogBook> candidates = new ArrayList<>();
		int bestCount = 1;
		for (CatalogBook book : books) {
			int count = book.countContained(probes);
			if (count < bestCount) continue;

			if (count > bestCount) candidates.clear();
			bestCount = count;
			candidates.add(book);
		}
		if (candidates.isEmpty() || bestCount * 2 < probes.size()) return null;

		List<String> sentences = sentencesOf(shownText, MINIMUM_SENTENCE_CHARACTERS);
		CatalogBook best = Collections.max(candidates, Comparator
			.comparingInt((CatalogBook book) -> book.countContained(sentences))
			.thenComparing(book -> book.isNamedAnyOf(openedNames))
			.thenComparingInt(book -> -book.getNormalizedText().length()));
		return CatalogMatch.of(best, shownText);
	}

	@CheckForNull
	public CatalogMatch findByItem(int itemId) {
		CatalogBook book = booksByItem.get(itemId);
		return book == null ? null : new CatalogMatch(book, 1);
	}

	public List<CatalogMatch> findReplacements(String savedTitle, Collection<String> savedPages) {
		String savedText = normalize(String.join("\n", savedPages));
		List<CatalogBook> currentBooks = books;
		if (currentBooks.stream().anyMatch(book -> book.getNormalizedText().equals(savedText))) return List.of();

		List<CatalogMatch> corrected = findCorrected(savedTitle, savedPages);
		if (!corrected.isEmpty()) return corrected;

		List<CatalogBook> containedBooks = currentBooks.stream()
			.filter(book -> !book.getNormalizedText().isEmpty() && savedText.contains(book.getNormalizedText()))
			.sorted(Comparator.comparingInt((CatalogBook book) -> book.getNormalizedText().length()).reversed())
			.collect(Collectors.toList());

		String remainingText = savedText;
		int replacedLength = 0;
		List<CatalogBook> replacements = new ArrayList<>();
		for (CatalogBook book : containedBooks) {
			String bookText = book.getNormalizedText();
			if (!remainingText.contains(bookText)) continue;

			remainingText = remainingText.replace(bookText, "\n");
			replacedLength += bookText.length();
			replacements.add(book);
		}
		if (replacedLength < savedText.length() * MINIMUM_REPLACED_SHARE) return List.of();

		return replacements.stream()
			.sorted(Comparator.comparingInt(book -> savedText.indexOf(book.getNormalizedText())))
			.map(book -> new CatalogMatch(book, 1))
			.collect(Collectors.toList());
	}

	private List<CatalogMatch> findCorrected(String savedTitle, Collection<String> savedPages) {
		CatalogMatch match = find(String.join("\n", savedPages), List.of(savedTitle));
		boolean corrected = match != null && match.getTitle().equals(savedTitle)
			&& !match.isDifferentPerPlayer() && !match.getBook().hasPlayerName();
		return corrected ? List.of(match) : List.of();
	}

	private static List<String> sentencesOf(String text, int minimumCharacters) {
		List<String> sentences = new ArrayList<>();
		for (String sentence : SENTENCE_END.split(text)) {
			String normalized = normalize(sentence);
			if (normalized.length() >= minimumCharacters) sentences.add(normalized);
		}
		return sentences;
	}

	private static String startOf(String normalized) {
		return normalized.substring(0, Math.min(PROBE_CHARACTERS, normalized.length()));
	}

	static String textAfterLetters(String text, int letterCount) {
		int index = 0;
		for (int passedLetters = 0; passedLetters < letterCount && index < text.length(); index++) {
			if (Character.isLetterOrDigit(text.charAt(index))) passedLetters++;
		}
		while (index > 0 && index < text.length() && !Character.isWhitespace(text.charAt(index - 1))) index++;
		return text.substring(index).trim();
	}

	private boolean isOutdated(Filepath file) {
		if (!file.exists()) return true;

		try {
			Instant modified = file.getLastModifiedTime().toInstant();
			return modified.plus(REFRESH_AFTER).isBefore(Instant.now());
		} catch (IOException e) {
			return true;
		}
	}

	private void download(Filepath file, Runnable onLoaded) {
		Request request = new Request.Builder().url(CATALOG_URL).build();
		httpClient.newCall(request).enqueue(new Callback() {
			@Override
			public void onFailure(Call call, IOException e) {
				log.debug("Failed to download the book catalog", e);
			}

			@Override
			public void onResponse(Call call, Response response) {
				try (ResponseBody body = response.body()) {
					if (!response.isSuccessful() || body == null) {
						log.debug("Book catalog download answered {}", response.code());
						return;
					}

					String json = body.string();
					if (!read(new StringReader(json))) return;

					onLoaded.run();
					file.write(json);
				} catch (IOException | JsonParseException e) {
					log.debug("Failed to update the book catalog", e);
				}
			}
		});
	}

	private boolean read(Reader reader) {
		StoredCatalog stored = gson.fromJson(reader, StoredCatalog.class);
		if (stored == null || stored.books == null) return false;

		List<CatalogBook> loaded = new ArrayList<>();
		Map<Integer, CatalogBook> loadedByItem = new HashMap<>();
		for (StoredBook book : stored.books) {
			if (book == null || book.title == null || book.pages == null || book.pages.isEmpty()) continue;

			ReadableKind kind = book.kind == null ? ReadableKind.OTHER : book.kind;
			CatalogBook catalogBook = CatalogBook.of(book.title, kind, book.differentPerPlayer, book.pages);
			loaded.add(catalogBook);
			if (book.items == null) continue;

			for (Integer item : book.items) {
				if (item != null) loadedByItem.putIfAbsent(item, catalogBook);
			}
		}
		if (loaded.isEmpty()) return false;

		books = List.copyOf(loaded);
		booksByItem = Map.copyOf(loadedByItem);
		log.debug("Book catalog has {} books", loaded.size());
		return true;
	}

	static String normalize(String text) {
		StringBuilder normalized = new StringBuilder(text.length());
		for (int index = 0; index < text.length(); index++) {
			char character = text.charAt(index);
			if (Character.isLetterOrDigit(character)) normalized.append(Character.toLowerCase(character));
		}
		return normalized.toString();
	}

	@Value
	public static class CatalogPosition {
		int page;
		int offset;
	}

	@Value
	public static class CatalogMatch {
		@Getter(AccessLevel.PRIVATE)
		CatalogBook book;
		int firstPage;

		private static CatalogMatch of(CatalogBook book, String shownText) {
			CatalogPosition position = book.positionOf(shownText);
			return new CatalogMatch(book, position == null ? 1 : position.getPage());
		}

		public String getTitle() {
			return book.getTitle();
		}

		public ReadableKind getKind() {
			return book.getKind();
		}

		public boolean isDifferentPerPlayer() {
			return book.isDifferentPerPlayer();
		}

		public boolean isNamedAnyOf(Collection<String> names) {
			return book.isNamedAnyOf(names);
		}

		public boolean isWholeText(String shownText) {
			return normalize(shownText).length() >= book.getNormalizedText().length() * WHOLE_TEXT_SHARE;
		}

		public TreeMap<Integer, String> getPages() {
			return book.numberedPages();
		}

		@CheckForNull
		public CatalogPosition positionOf(String shownText) {
			return book.positionOf(shownText);
		}

		public CatalogMatch withPlayerName(String playerName) {
			return new CatalogMatch(book.withPlayerName(playerName), firstPage);
		}
	}

	@Value
	private static class CatalogBook {
		String title;
		ReadableKind kind;
		boolean differentPerPlayer;
		List<String> pages;
		String normalizedText;

		static CatalogBook of(String title, ReadableKind kind, boolean differentPerPlayer, List<String> pages) {
			return new CatalogBook(title, kind, differentPerPlayer, List.copyOf(pages), normalize(String.join(" ", pages)));
		}

		CatalogBook withPlayerName(String playerName) {
			List<String> namedPages = pages.stream().map(page -> page.replace(PLAYER_NAME, playerName)).collect(Collectors.toList());
			return namedPages.equals(pages) ? this : of(title, kind, differentPerPlayer, namedPages);
		}

		boolean isNamedAnyOf(Collection<String> names) {
			String bookName = normalize(TITLE_SUFFIX.matcher(title).replaceFirst(""));
			return names.stream().map(BookCatalog::normalize).anyMatch(bookName::equals);
		}

		boolean hasPlayerName() {
			return pages.stream().anyMatch(page -> page.contains(PLAYER_NAME));
		}

		TreeMap<Integer, String> numberedPages() {
			TreeMap<Integer, String> numbered = new TreeMap<>();
			for (int index = 0; index < pages.size(); index++) numbered.put(index + 1, pages.get(index));
			return numbered;
		}

		int countContained(List<String> sentences) {
			int count = 0;
			for (String sentence : sentences) {
				if (normalizedText.contains(sentence)) count++;
			}
			return count;
		}

		@CheckForNull
		CatalogPosition positionOf(String shownText) {
			String shown = normalize(shownText);
			if (shown.isEmpty()) return null;
			if (normalizedText.endsWith(shown)) return positionAt(normalizedText.length() - shown.length());

			List<String> probes = sentencesOf(shownText, MINIMUM_PROBE_CHARACTERS);
			if (shown.length() >= MINIMUM_PROBE_CHARACTERS) probes.addAll(0, List.of(shown, startOf(shown)));

			for (String probe : probes) {
				int foundAt = normalizedText.indexOf(probe);
				if (foundAt >= 0) return positionAt(Math.max(0, foundAt - shown.indexOf(probe)));
			}
			return null;
		}

		private CatalogPosition positionAt(int offset) {
			for (int index = 0; index < pages.size() - 1; index++) {
				int pageLength = normalize(pages.get(index)).length();
				if (offset < pageLength) return new CatalogPosition(index + 1, offset);
				offset -= pageLength;
			}
			return new CatalogPosition(pages.size(), offset);
		}
	}

	private static class StoredCatalog {
		List<StoredBook> books;
	}

	private static class StoredBook {
		String title;
		ReadableKind kind;
		boolean differentPerPlayer;
		List<String> pages;
		List<Integer> items;
	}
}
